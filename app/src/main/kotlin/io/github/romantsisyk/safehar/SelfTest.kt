package io.github.romantsisyk.safehar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * `SafeHAR --self-test`: checks an installed app without a phone or a window.
 * Starts the bundled engine, sends one request through it, writes a HAR and checks the token in it is masked.
 * Uses a temporary mitmproxy folder, so the user's proxy certificate is not touched. Exit code 0 = OK.
 */
object SelfTest {
    private const val JWT = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzZWxmLXRlc3QifQ.c2lnbmF0dXJlLXNlbGYtdGVzdA"

    fun run(): Int {
        println("SafeHAR ${Har.VERSION} self-test (${System.getProperty("os.name")} ${System.getProperty("os.arch")})")
        val tmp = Files.createTempDirectory("safehar-selftest-")
        var engine: Engine? = null
        val web = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        try {
            val started = System.nanoTime()
            val mitmdump = Paths.mitmdump("") ?: return fail("mitmdump not found (bundled archive missing?)")
            println("mitmdump: $mitmdump (ready in ${(System.nanoTime() - started) / 1_000_000} ms)")
            val script = Paths.engineScript() ?: return fail("engine/addon.py not found")
            println("engine:   $script")
            Thread({ serveOnce(web) }, "selftest-web").apply { isDaemon = true; start() }

            val port = Engine.pickPort(18190)
            val ready = CompletableFuture<JsonObject>()
            val rows = CopyOnWriteArrayList<Row>()
            val log = StringBuilder()
            val eng = Engine(
                EngineOptions(mitmdump, script, tmp.resolve("conf"), tmp.resolve("session"), port, mask = true),
                onEvent = { ev ->
                    when (ev["t"]?.jsonPrimitive?.content) {
                        "ready" -> ready.complete(ev)
                        "entry" -> rows.add(Row.fromEvent(ev))
                    }
                },
                onExit = { code, out -> log.append(out); ready.completeExceptionally(IllegalStateException("engine exited with $code")) },
            )
            engine = eng
            eng.start()
            val info = runCatching { ready.get(90, TimeUnit.SECONDS) }.getOrElse { return fail("engine did not start: ${it.message}\n$log${eng.lastLog()}") }
            println("ready:    mitmproxy ${info["mitmproxy"]?.jsonPrimitive?.content} on 127.0.0.1:$port")

            val c = URI("http://127.0.0.1:${web.localPort}/self-test?access_token=selftest_secret_123")
                .toURL().openConnection(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port))) as HttpURLConnection
            val status = c.responseCode
            c.inputStream.use { it.readBytes() }
            c.disconnect()
            if (status != 200) return fail("request through the proxy returned $status")

            val deadline = System.currentTimeMillis() + 10_000
            while (rows.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(50)
            if (rows.isEmpty()) return fail("no entry was recorded")
            eng.stop()

            val har = tmp.resolve("self-test.safe.har")
            Har.write(tmp.resolve("session/entries.jsonl"), rows, har, "self-test", "mitmproxy")
            val text = Files.readString(har)
            val entries = Json.parseToJsonElement(text).jsonObject["log"]!!.jsonObject["entries"]!!.jsonArray
            if (entries.size != 1) return fail("HAR has ${entries.size} entries, expected 1")
            if (text.contains(JWT) || text.contains("selftest_secret_123")) return fail("a secret was not masked")
            println("recorded: 1 request, ${rows[0].masked} values masked, HAR valid")
            println("OK")
            return 0
        } catch (e: Exception) {
            return fail("${e.javaClass.simpleName}: ${e.message}")
        } finally {
            runCatching { engine?.kill() }
            runCatching { web.close() }
            tmp.toFile().deleteRecursively()
        }
    }

    private fun serveOnce(server: ServerSocket) {
        runCatching {
            server.accept().use { s ->
                val reader = s.getInputStream().bufferedReader()
                while (reader.readLine()?.isNotEmpty() == true) { /* skip the request head */ }
                val body = """{"token":"$JWT","ok":true}""".toByteArray()
                s.getOutputStream().apply {
                    write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    write(body)
                    flush()
                }
            }
        }
    }

    private fun fail(msg: String): Int {
        System.err.println("FAILED: $msg")
        return 1
    }
}
