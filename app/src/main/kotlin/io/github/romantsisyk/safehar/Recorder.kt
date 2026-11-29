package io.github.romantsisyk.safehar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue

sealed interface RecState {
    data object Idle : RecState
    data object Starting : RecState
    data class Recording(val device: Device?, val port: Int, val startedAt: Long) : RecState
    data object Stopping : RecState
}

/** A notice above the list. [make] builds the text in the current UI language each time it is drawn. */
class Hint(val key: String, val warning: Boolean = true, private val make: () -> String) {
    val text: String get() = make()
}

/** Everything one recording needs to undo on the phone. Also saved to disk, so a crash can be undone at next start. */
private data class PhoneSetup(val adb: Adb, val serial: String, val port: Int, val previous: String?, val watchdog: Process?)

/**
 * [live] = false makes a recorder with no side effects (no adb, no disk, no shutdown hook), for screenshot tests.
 */
class Recorder(private val live: Boolean = true, initial: Settings? = null) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var settings by mutableStateOf(initial ?: Settings.load())
        private set
    var state by mutableStateOf<RecState>(RecState.Idle)
        private set
    var devices by mutableStateOf(listOf<Device>())
        private set
    var selectedSerial by mutableStateOf<String?>(null)
        private set
    var adbMissing by mutableStateOf(false)
        private set
    var lastSaved by mutableStateOf<Path?>(null)
        private set
    @Volatile
    var engineInfo = ""
        private set

    val rows = mutableStateListOf<Row>()
    val hints = mutableStateListOf<Hint>()

    /** entries.jsonl of the rows on screen (kept after Stop so details still open). */
    var entriesFile by mutableStateOf<Path?>(null)
        private set

    private val incoming = ConcurrentLinkedQueue<Row>()
    private var engine: Engine? = null
    private var phone: PhoneSetup? = null
    private var sessionDir: Path? = null
    private var sessionName = ""
    /** Masking of the recording in progress (the toggle shows this while recording). */
    var sessionMask by mutableStateOf(true)
        private set

    /** Masking shown on the toggle: the recording's own while one runs or stops, else the next recording's. */
    val maskForToggle: Boolean get() = if (state != RecState.Idle) sessionMask else settings.mask

    /** Masking of the requests on screen (status bar): rows of a recording keep its state after Stop. */
    val maskOnScreen: Boolean get() = if (state != RecState.Idle || rows.isNotEmpty()) sessionMask else settings.mask
    private val caLock = Any()
    @Volatile private var caProcess: Process? = null
    private val tlsHosts = mutableSetOf<String>()

    /** Work files of a recording live next to the recordings, so recorded data stays on the disk the user chose. */
    private val sessionsRoot: Path get() = settings.recordings.resolve(".sessions")

    init {
        I18n.apply(settings.language)
        if (live) {
            if (runCatching { Paths.looksSynced(settings.recordings) }.getOrDefault(false)) {
                hint(Hint("run:synced") { t("settings.dir.synced") + " " + settings.recordings })
            }
            Runtime.getRuntime().addShutdownHook(Thread { emergencyReset() })
            // Unpack the bundled engine now (first start after an install or update), not when Record is pressed.
            scope.launch(Dispatchers.IO) { runCatching { Paths.mitmdump(settings.mitmdumpPath) } }
            scope.launch {
                withContext(Dispatchers.IO) { undoLastCrash() }
                refreshDevices()
                while (isActive) { drain(); delay(200) }
            }
            scope.launch { while (isActive) { delay(3000); if (state == RecState.Idle) refreshDevices() } }
        }
    }

    /** Screenshot tests: show a given state without recording anything. */
    internal fun showForTest(
        state: RecState, devices: List<Device>, selected: String?, rows: List<Row>, entries: Path?, hints: List<Hint>, saved: Path? = null,
        mask: Boolean = true,
    ) {
        check(!live)
        sessionMask = mask
        this.state = state; this.devices = devices; selectedSerial = selected; entriesFile = entries; lastSaved = saved
        engineInfo = "mitmproxy 12.3.1"
        this.rows.clear(); this.rows.addAll(rows)
        this.hints.clear(); this.hints.addAll(hints)
    }

    fun updateSettings(s: Settings) {
        settings = s
        I18n.apply(s.language)
        if (live) runCatching { s.save() }
    }

    private fun adb(): Adb? = Paths.adb(settings.adbPath)?.let { Adb(it) }

    fun refreshDevices() {
        scope.launch {
            val a = adb()
            adbMissing = a == null
            val list = withContext(Dispatchers.IO) { a?.devices() ?: emptyList() }
            devices = list
            // "No phone" chosen by hand stays chosen; the 3 s refresh must not pick a phone over it.
            if (!manualChosen && (selectedSerial == null || list.none { it.serial == selectedSerial })) {
                // The phone chosen last time first; a different phone only when it is the only one.
                selectedSerial = list.firstOrNull { it.ready && it.serial == settings.lastSerial }?.serial
                    ?: list.singleOrNull { it.ready }?.serial
            }
        }
    }

    private var manualChosen = false

    fun selectDevice(serial: String?) {
        selectedSerial = serial
        manualChosen = serial == null
        if (serial != null) updateSettings(settings.copy(lastSerial = serial))
    }

    fun dismissHint(h: Hint) { hints.remove(h) }

    private fun hint(h: Hint) { if (hints.none { it.key == h.key }) hints.add(0, h) }

    // ---------- start / stop ----------

    fun start() {
        if (state != RecState.Idle) return
        state = RecState.Starting
        sessionMask = settings.mask
        hints.removeAll { it.key.startsWith("run:") || it.key.startsWith("tls:") }
        tlsHosts.clear()
        cleanupSession()
        rows.clear()
        incoming.clear()
        synchronized(allRows) { allRows.clear() }
        lastSaved = null
        entriesFile = null
        // A start normally takes 1-3 s. When it hangs, it is mostly macOS waiting for the user to allow
        // access to the recordings volume (a dialog that can sit behind other windows): say so.
        val slow = scope.launch {
            delay(8_000)
            if (state == RecState.Starting) hint(Hint("run:slowStart", warning = false) { t("hint.slowStart", settings.recordingsDir) })
        }
        scope.launch {
            val error = withContext(Dispatchers.IO) { runCatching { startBlocking() }.exceptionOrNull() }
            slow.cancel()
            hints.removeAll { it.key == "run:slowStart" }
            if (error != null) {
                // The engine may already run (adb or a timeout failed after it started): stop it, or it keeps the port.
                withContext(Dispatchers.IO) { runCatching { engine?.stop(timeoutSec = 2) }; teardown() }
                state = RecState.Idle
                hint(Hint("run:start") { t("hint.startFailed", error.message) })
            }
        }
    }

    private fun startBlocking() {
        val s = settings
        val mitmdump = Paths.mitmdump(s.mitmdumpPath) ?: error(t("err.mitmMissing"))
        // The CA must exist before the engine starts: two mitmdumps making it at once could mix two key pairs.
        ensureCa()
        val script = Paths.engineScript() ?: error(t("err.engineMissing"))
        val a = adb()
        val device = devices.firstOrNull { it.serial == selectedSerial && it.ready }

        val port = Engine.pickPort(s.port)
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"))
        val model = device?.model?.replace(Regex("[^A-Za-z0-9-]+"), "-")?.trim('-').orEmpty()
        sessionName = if (model.isNotEmpty()) "${stamp}_$model" else stamp
        val mask = s.mask
        sessionMask = mask
        // "Visible" is for one recording only, and saved as off nowhere: a crash or kill cannot leave it off.
        if (!mask) scope.launch { updateSettings(settings.copy(mask = true)) }
        val dir = sessionsRoot.resolve(sessionName)
        Paths.privateDir(sessionsRoot)
        Paths.privateDir(dir)
        Paths.privateDir(Paths.appData)
        Paths.privateDir(Paths.confDir)
        Files.writeString(dir.resolve("meta.json"), buildJsonObject { put("name", sessionName); put("mask", s.mask) }.toString())
        sessionDir = dir
        val entries = dir.resolve("entries.jsonl")

        val ready = java.util.concurrent.CompletableFuture<JsonObject>()
        val eng = Engine(
            EngineOptions(
                mitmdump = mitmdump, script = script, confDir = Paths.confDir, sessionDir = dir, port = port,
                mask = s.mask, clientCert = s.clientCert, upstreamCa = s.upstreamCa, passthrough = s.passthrough,
                maxBodyBytes = s.maxBodyMb.toLong() * 1024 * 1024,
            ),
            onEvent = { ev -> onEngineEvent(ev, ready) },
            onExit = { code, log -> ready.completeExceptionally(IllegalStateException(firstError(log, code))); onEngineExit(code, log) },
        )
        engine = eng
        eng.start()
        val info = runCatching { ready.get(90, java.util.concurrent.TimeUnit.SECONDS) }.getOrElse {
            throw IllegalStateException(it.cause?.message ?: t("err.timeout") + "\n" + eng.lastLog())
        }
        engineInfo = "mitmproxy " + (info["mitmproxy"]?.jsonPrimitive?.content ?: "")
        scope.launch { entriesFile = entries }

        if (device != null && a != null) {
            val previous = a.getProxy(device.serial)
            val proxy = "127.0.0.1:$port"
            val keep = previous?.takeUnless { Adb.isNoProxy(it) || it == proxy }
            if (!a.reverse(device.serial, port).ok) error(t("err.reverse", device.label))
            // Known before the proxy is set: a failed start, a window closed while starting, or a JVM exit
            // then undoes the reverse and a proxy that did get set (resetPhone only clears a proxy that is ours).
            phone = PhoneSetup(a, device.serial, port, keep, null)
            savePhoneState(device.serial, port, previous)
            if (!a.setProxy(device.serial, proxy).ok) error(t("err.proxy", device.label))
            val watchdog = runCatching { a.startWatchdog(device.serial, proxy) }.getOrNull()
            phone = PhoneSetup(a, device.serial, port, keep, watchdog)
            // The watchdog's adb shell ends when the cable is pulled (the phone then turns its proxy off itself).
            // Nothing more can be recorded, so stop and save instead of showing "Recording" for nothing.
            watchdog?.onExit()?.thenRun {
                scope.launch {
                    if (state is RecState.Recording && phone?.watchdog === watchdog) {
                        hint(Hint("run:phoneLost") { t("hint.phoneLost", device.label) })
                        stop()
                    }
                }
            }
        }
        scope.launch {
            state = RecState.Recording(device, port, System.currentTimeMillis())
            if (device == null) {
                hint(Hint("run:manual", warning = false) { t("hint.manual", port) })
            }
            if (!Files.exists(Paths.caCert.resolveSibling("installed-hint"))) {
                hint(Hint("run:cert", warning = false) { t("hint.cert") })
            }
        }
    }

    private fun firstError(log: String, code: Int): String {
        val line = log.lines().firstOrNull { it.contains("Error", true) || it.contains("address already in use", true) }
        return line?.trim()?.let { "the engine stopped ($code): $it" } ?: "the engine stopped with code $code.\n$log"
    }

    fun stop() {
        if (state !is RecState.Recording) return
        state = RecState.Stopping
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                engine?.stop()
                teardown()
                runCatching { saveHar() }
            }
            drain()
            saved.onSuccess { lastSaved = it }.onFailure { hint(Hint("run:save") { t("hint.saveFailed", it.message) }) }
            if (!sessionMask) hint(Hint("run:maskBack", warning = false) { t("hint.maskBack") })
            state = RecState.Idle
            refreshDevices()
        }
    }

    /** Called from any thread. Undoes the phone setup; safe to call twice. */
    private fun teardown() {
        val p = phone ?: run { engine = null; return }
        phone = null
        resetPhone(p)
        engine = null
    }

    private fun resetPhone(p: PhoneSetup) {
        val proxy = "127.0.0.1:${p.port}"
        runCatching { p.watchdog?.outputStream?.close() }
        runCatching { p.watchdog?.waitFor(3, java.util.concurrent.TimeUnit.SECONDS) }
        runCatching { p.watchdog?.destroy() }
        val now = p.adb.getProxy(p.serial)
        if (now == proxy) p.adb.setProxy(p.serial, p.previous ?: ":0")
        p.adb.removeReverse(p.serial, p.port)
        runCatching { Files.deleteIfExists(Paths.phoneStateFile) }
    }

    private fun saveHar(): Path? {
        val dir = sessionDir ?: return null
        val entries = dir.resolve("entries.jsonl")
        val all = synchronized(allRows) { allRows.toList() }
        if (!Files.exists(entries) || all.isEmpty()) {
            Files.writeString(dir.resolve("saved"), "empty")
            return null
        }
        // A file with private data must say so in its name, so nobody shares it by mistake.
        val ext = if (sessionMask) ".safe.har" else ".UNMASKED.har"
        val out = settings.recordings.resolve(sessionName + ext)
        val masked = all.sumOf { it.masked }
        val comment = if (sessionMask) "Recorded by SafeHAR. Private data hidden: $masked values masked."
        else "Recorded by SafeHAR. Private data NOT hidden."
        Har.write(entries, all, out, comment, engineInfo)
        Files.writeString(dir.resolve("saved"), out.toString())
        return out
    }

    // ---------- engine events ----------

    private val allRows = ArrayList<Row>()

    private fun onEngineEvent(ev: JsonObject, ready: java.util.concurrent.CompletableFuture<JsonObject>) {
        when (ev["t"]?.jsonPrimitive?.content) {
            "ready" -> ready.complete(ev)
            "entry" -> runCatching { Row.fromEvent(ev) }.onSuccess { r ->
                synchronized(allRows) { allRows.add(r) }
                incoming.add(r)
            }
            "tls" -> scope.launch { onTls(ev) }
        }
    }

    private fun onTls(ev: JsonObject) {
        val host = ev["host"]?.jsonPrimitive?.content ?: return
        val side = ev["side"]?.jsonPrimitive?.content
        if (!tlsHosts.add("$side:$host")) return
        if (side == "phone") {
            // One hint for all such hosts: Google and system services alone make dozens.
            val hosts = tlsHosts.filter { it.startsWith("phone:") }.map { it.removePrefix("phone:") }
            val h = Hint("tls:phone") {
                val shown = hosts.take(3).joinToString(", ") + if (hosts.size > 3) " " + t("hint.tlsPhone.andMore", hosts.size - 3) else ""
                tn("hint.tlsPhone", hosts.size, shown)
            }
            val i = hints.indexOfFirst { it.key == h.key }
            if (i >= 0) hints[i] = h else hints.add(0, h)
        } else {
            val reason = ev["reason"]?.jsonPrimitive?.content.orEmpty()
            val tip = when {
                reason.contains("certificate required", true) || reason.contains("handshake", true) -> "hint.tlsServer.mtls"
                reason.contains("verify", true) -> "hint.tlsServer.ca"
                else -> null
            }
            hint(Hint("tls:server:$host") { t("hint.tlsServer", host, reason) + (tip?.let { " " + t(it) } ?: "") })
        }
    }

    private fun onEngineExit(code: Int, log: String) {
        scope.launch {
            if (state is RecState.Recording) {
                // The engine died during a recording: undo the phone and keep what was recorded.
                val saved = withContext(Dispatchers.IO) { teardown(); runCatching { saveHar() } }
                drain()
                saved.getOrNull()?.let { lastSaved = it }
                state = RecState.Idle
                val tail = log.lines().takeLast(5).joinToString("\n")
                hint(Hint("run:crash") { t("hint.crash", code) + "\n" + tail })
            }
        }
    }

    private fun drain() {
        if (incoming.isEmpty()) return
        val batch = ArrayList<Row>()
        while (true) batch.add(incoming.poll() ?: break)
        rows.addAll(batch)
    }

    fun clearList() {
        if (state is RecState.Recording) return
        rows.clear()
    }

    // ---------- crash safety ----------

    private fun savePhoneState(serial: String, port: Int, previous: String?) {
        Files.createDirectories(Paths.phoneStateFile.parent)
        Files.writeString(Paths.phoneStateFile, buildJsonObject {
            put("serial", serial); put("port", port); put("previous", previous ?: "")
        }.toString())
    }

    /** At start: undo a phone proxy left by a crash and turn unsaved sessions into HAR files. */
    private fun undoLastCrash() {
        runCatching {
            val o = Json.parseToJsonElement(Files.readString(Paths.phoneStateFile)).jsonObject
            val serial = o["serial"]!!.jsonPrimitive.content
            val port = o["port"]!!.jsonPrimitive.intOrNull!!
            val prev = o["previous"]?.jsonPrimitive?.content
            adb()?.let { a ->
                if (a.devices().any { it.serial == serial && it.ready }) {
                    resetPhone(PhoneSetup(a, serial, port, prev?.takeUnless { Adb.isNoProxy(it) || it == "127.0.0.1:$port" }, null))
                    scope.launch { hint(Hint("run:undo", warning = false) { t("hint.undo", serial) }) }
                }
            }
        }
        if (!Files.isDirectory(sessionsRoot)) return
        Files.list(sessionsRoot).use { it.toList() }.forEach { dir ->
            runCatching {
                val entries = dir.resolve("entries.jsonl")
                if (!Files.exists(dir.resolve("saved")) && Files.exists(entries) && Files.size(entries) > 0) {
                    val meta = runCatching { Json.parseToJsonElement(Files.readString(dir.resolve("meta.json"))).jsonObject }.getOrNull()
                    // Unknown = assume private data is in it.
                    val mask = meta?.get("mask")?.jsonPrimitive?.booleanOrNull ?: false
                    val out = settings.recordings.resolve(dir.fileName.toString() + if (mask) ".recovered.safe.har" else ".recovered.UNMASKED.har")
                    Files.createDirectories(out.parent)
                    val n = Har.recover(entries, out, "Recovered by SafeHAR after an unexpected stop.")
                    scope.launch { hint(Hint("run:recovered:$out", warning = false) { tn("hint.recovered", n, out) }) }
                }
                dir.toFile().deleteRecursively()
            }
        }
    }

    /** JVM shutdown (window closed by the OS, Ctrl+C, logout): best effort, synchronous. */
    private fun stopProcessTree(p: Process) {
        p.descendants().forEach { it.destroy() }
        p.destroy()
        if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) { p.descendants().forEach { it.destroyForcibly() }; p.destroyForcibly() }
    }

    private fun emergencyReset() {
        caProcess?.let { runCatching { stopProcessTree(it) } }
        val p = phone ?: return
        phone = null
        runCatching { engine?.kill() }
        runCatching { resetPhone(p) }
    }

    /** Window close: stop cleanly first. */
    fun shutdown(then: () -> Unit) {
        caProcess?.let { runCatching { stopProcessTree(it) } }
        if (state is RecState.Recording) {
            stop()
            scope.launch { while (state != RecState.Idle) delay(100); cleanupSession(); then() }
        } else {
            cleanupSession(); then()
        }
    }

    private fun cleanupSession() {
        val dir = sessionDir ?: return
        if (Files.exists(dir.resolve("saved"))) runCatching { dir.toFile().deleteRecursively() }
    }

    fun markCertHintSeen() {
        runCatching { Files.createDirectories(Paths.confDir); Files.writeString(Paths.caCert.resolveSibling("installed-hint"), "1") }
        hints.removeAll { it.key == "run:cert" }
    }

    /**
     * mitmproxy makes its CA the first time it starts. Before the first recording there is none yet,
     * so start mitmdump once without a proxy server, wait for the file, and stop it.
     */
    private fun ensureCa(): Boolean = synchronized(caLock) {
        val done = Paths.confDir.resolve("mitmproxy-dhparam.pem") // mitmproxy writes this file last
        if (Files.exists(Paths.caCert) && Files.exists(done)) return true
        val mitmdump = Paths.mitmdump(settings.mitmdumpPath) ?: return false
        Paths.privateDir(Paths.appData)
        Paths.privateDir(Paths.confDir)
        val p = ProcessBuilder(mitmdump.toString(), "-q", "--set", "confdir=${Paths.confDir}", "--set", "server=false")
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        caProcess = p
        try {
            val end = System.currentTimeMillis() + 60_000
            while (!(Files.exists(Paths.caCert) && Files.exists(done)) && p.isAlive && System.currentTimeMillis() < end) Thread.sleep(200)
            Thread.sleep(300) // let the last file finish writing
        } finally {
            stopProcessTree(p)
            caProcess = null
        }
        return Files.exists(Paths.caCert)
    }

    /** Puts the proxy CA into the phone's Download folder. Returns a message for the user. */
    fun pushCertificate(onDone: (String) -> Unit) {
        scope.launch {
            val msg = withContext(Dispatchers.IO) {
                val a = adb() ?: return@withContext t("cert.err.adb")
                val serial = selectedSerial ?: return@withContext t("cert.err.noPhone")
                if (!ensureCa()) return@withContext t("cert.err.noCert")
                val r = a.push(serial, Paths.caCert, "/sdcard/Download/safehar-ca.crt")
                if (r.ok) "OK" else t("cert.err.copy", r.out)
            }
            if (msg == "OK") markCertHintSeen()
            onDone(msg)
        }
    }
}
