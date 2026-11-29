package io.github.romantsisyk.safehar

import java.nio.file.Path
import java.util.concurrent.TimeUnit

data class Device(val serial: String, val state: String, val model: String) {
    val ready get() = state == "device"
    val label get() = if (model.isNotBlank()) "$model ($serial)" else serial
}

class CommandResult(val code: Int, val out: String) {
    val ok get() = code == 0
}

/** Thin wrapper around the adb command line. All calls block; run them off the UI thread. */
class Adb(val exe: Path) {

    fun run(vararg args: String, timeoutSec: Long = 15): CommandResult {
        val p = ProcessBuilder(listOf(exe.toString()) + args).redirectErrorStream(true).start()
        p.outputStream.close()
        val reader = p.inputStream.bufferedReader()
        val out = StringBuilder()
        val t = Thread { reader.forEachLine { out.appendLine(it) } }.apply { isDaemon = true; start() }
        if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return CommandResult(-1, "adb timed out: ${args.joinToString(" ")}")
        }
        t.join(2000)
        return CommandResult(p.exitValue(), out.toString().trim())
    }

    fun devices(): List<Device> {
        val r = run("devices", "-l")
        if (!r.ok) return emptyList()
        return r.out.lines().drop(1).mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2 || line.startsWith("*")) return@mapNotNull null
            val model = parts.firstOrNull { it.startsWith("model:") }?.removePrefix("model:")?.replace('_', ' ') ?: ""
            Device(parts[0], parts[1], model)
        }
    }

    fun shell(serial: String, command: String, timeoutSec: Long = 15) = run("-s", serial, "shell", command, timeoutSec = timeoutSec)

    fun getProxy(serial: String): String? = shell(serial, "settings get global http_proxy").let { if (it.ok) it.out.trim() else null }

    fun setProxy(serial: String, value: String) = shell(serial, "settings put global http_proxy $value")

    fun reverse(serial: String, port: Int) = run("-s", serial, "reverse", "tcp:$port", "tcp:$port")

    fun removeReverse(serial: String, port: Int) = run("-s", serial, "reverse", "--remove", "tcp:$port")

    fun push(serial: String, local: Path, remote: String) = run("-s", serial, "push", local.toString(), remote, timeoutSec = 60)

    /**
     * A shell on the phone that turns our proxy off when the link to this computer goes away:
     * the app quits or crashes (its stdin closes), adb dies, or the cable is pulled (the shell gets HUP).
     * It only clears the proxy if it is still ours. No double quotes: Windows mangles them in arguments.
     */
    fun startWatchdog(serial: String, proxy: String): Process =
        ProcessBuilder(exe.toString(), "-s", serial, "shell", watchdogScript(proxy))
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .start()

    companion object {
        fun watchdogScript(proxy: String) =
            "w(){ case \$(settings get global http_proxy) in $proxy) settings put global http_proxy :0;; esac; }; " +
                "trap 'w; exit 0' HUP TERM INT PIPE; cat >/dev/null; w"

        /** Values Android uses for "no proxy". */
        fun isNoProxy(v: String?) = v == null || v.isBlank() || v == "null" || v == ":0"
    }
}
