package io.github.romantsisyk.safehar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class EngineOptions(
    val mitmdump: Path,
    val script: Path,
    val confDir: Path,
    val sessionDir: Path,
    val port: Int,
    val mask: Boolean,
    val clientCert: String = "",
    val upstreamCa: String = "",
    val passthrough: String = "",
    val maxBodyBytes: Long = 2L * 1024 * 1024,
    val listenAll: Boolean = false,
)

/**
 * Runs mitmdump with the SafeHAR addon and receives its events (JSON lines) on a local socket.
 * The engine stops by itself if this socket closes, so a crashed app never leaves the proxy running.
 */
class Engine(private val opts: EngineOptions, private val onEvent: (JsonObject) -> Unit, private val onExit: (Int, String) -> Unit) {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private var process: Process? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private val log = ArrayDeque<String>()

    fun start() {
        val cmd = buildList {
            add(opts.mitmdump.toString()); add("-q")
            add("--listen-host"); add(if (opts.listenAll) "0.0.0.0" else "127.0.0.1")
            add("-p"); add(opts.port.toString())
            add("--set"); add("confdir=${opts.confDir}")
            // Bodies above this size are streamed by mitmproxy and never reach the addon: keep it above the body limit.
            add("--set"); add("stream_large_bodies=${streamLimit(opts.maxBodyBytes)}")
            add("-s"); add(opts.script.toString())
            add("--set"); add("tr_session=${opts.sessionDir}")
            add("--set"); add("tr_events=${server.localPort}")
            add("--set"); add("tr_mask=${opts.mask}")
            add("--set"); add("tr_max_body=${opts.maxBodyBytes}")
            if (opts.passthrough.isNotBlank()) { add("--set"); add("tr_passthrough=${opts.passthrough}") }
            if (opts.clientCert.isNotBlank()) { add("--set"); add("client_certs=${opts.clientCert}") }
            if (opts.upstreamCa.isNotBlank()) {
                // The user's CA plus the public roots: mitmproxy would otherwise trust ONLY the user's CA.
                val trust = UpstreamTrust.bundle(Path.of(opts.upstreamCa), opts.confDir.resolve("upstream-trust.pem"))
                add("--set"); add("ssl_verify_upstream_trusted_ca=$trust")
            }
        }
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment()["TR_TOKEN"] = token
        val p = pb.start()
        process = p
        p.outputStream.close()
        Thread({
            p.inputStream.bufferedReader().forEachLine { line -> synchronized(log) { log.addLast(line); if (log.size > 60) log.removeFirst() } }
        }, "tr-engine-log").apply { isDaemon = true; start() }
        Thread({ accept() }, "tr-engine-events").apply { isDaemon = true; start() }
        Thread({
            val code = p.waitFor()
            runCatching { server.close() }
            onExit(code, lastLog())
        }, "tr-engine-exit").apply { isDaemon = true; start() }
    }

    fun lastLog(): String = synchronized(log) { log.joinToString("\n") }

    private fun accept() {
        try {
            // No accept timeout: a first start can be slow (unpacking, antivirus scans). The engine's exit
            // and Recorder's own start timeout close the server socket, which ends this wait.
            val s = server.accept()
            socket = s
            writer = s.getOutputStream().bufferedWriter(Charsets.UTF_8)
            val reader = s.getInputStream().bufferedReader(Charsets.UTF_8)
            val hello = reader.readLine()?.let { Json.parseToJsonElement(it).jsonObject }
            if (hello?.get("token")?.jsonPrimitive?.content != token) {
                s.close(); return
            }
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val ev = runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull() ?: continue
                onEvent(ev)
            }
        } catch (_: Exception) {
            // socket closed or the engine never connected; onExit reports the reason
        }
    }

    /** Asks the engine to stop, then kills it if it does not exit in time. */
    fun stop(timeoutSec: Long = 10) {
        val p = process ?: run { runCatching { server.close() }; return }
        runCatching { writer?.apply { write("{\"cmd\":\"stop\"}\n"); flush() } }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroy()
            if (!p.waitFor(5, TimeUnit.SECONDS)) p.destroyForcibly()
        }
        runCatching { socket?.close() }
        runCatching { server.close() }
    }

    fun kill() {
        process?.destroyForcibly()
        runCatching { server.close() }
    }

    companion object {
        /** mitmproxy's stream_large_bodies in bytes: at least 4 MB, and always more than the largest body kept. */
        fun streamLimit(maxBodyBytes: Long): Long = maxOf(4L * 1024 * 1024, maxBodyBytes + 1)

        fun portIsFree(port: Int): Boolean = runCatching {
            ServerSocket(port, 1, InetAddress.getLoopbackAddress()).use { true }
        }.getOrDefault(false)

        fun pickPort(preferred: Int): Int = (preferred until preferred + 20).firstOrNull { portIsFree(it) } ?: preferred
    }
}
