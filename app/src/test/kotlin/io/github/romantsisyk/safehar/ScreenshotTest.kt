package io.github.romantsisyk.safehar

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.jetbrains.skia.EncodedImageFormat
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Draws the app's screens off screen from fixed demo data (a made-up shop API on api.example.test) and writes PNGs.
 * No phone, adb, proxy or window is used. A screen that throws while drawing fails the test.
 *
 * - everyScreenInEveryLanguageAndTheme: 6 screens × 8 languages × 2 themes → app/build/screenshots/ (review of layout and text)
 * - siteScreens: every feature and dialog in English, light and dark → app/build/site-screens/ (product page and docs)
 */
class ScreenshotTest {
    private val root: Path = Path.of(System.getProperty("tr.root", "."))
    private val out: Path = root.resolve("app/build/screenshots").also { Files.createDirectories(it) }
    private val site: Path = root.resolve("app/build/site-screens").also { Files.createDirectories(it) }

    private data class Demo(val method: String, val path: String, val status: Int, val mime: String, val size: Long, val time: Double, val masked: Int)

    private val demo = listOf(
        Demo("GET", "/v1/me?access_token=[REDACTED]", 200, "application/json", 155, 38.0, 2),
        Demo("GET", "/v1/products?category=shoes&page=1", 200, "application/json", 2480, 357.0, 0),
        Demo("GET", "/v1/products/1029", 200, "application/json", 640, 1210.0, 0),
        Demo("POST", "/v1/login", 200, "application/json", 96, 212.0, 3),
        Demo("GET", "/config/app.json", 301, "text/plain", 0, 22.0, 0),
        Demo("POST", "/v1/cart/items", 401, "application/json", 32, 41.0, 1),
        Demo("GET", "/v1/recommendations", 500, "application/json", 36, 88.0, 0),
        Demo("GET", "/help/returns", 404, "text/html", 35, 19.0, 0),
        Demo("GET", "/images/products/1029-front.webp", 200, "image/webp", 48210, 143.0, 0),
        Demo("DELETE", "/v1/session", 204, "", 0, 31.0, 1),
        Demo("GET", "/v1/stock/stream", 101, "", 0, 4200.0, 0),
        Demo("POST", "/v1/analytics/events", 0, "", 0, 1.0, 0),
    )

    /** False while building the "masking off" demo: made-up values instead of [REDACTED]. */
    private var maskedDemo = true
    private fun m(fake: String) = if (maskedDemo) "[REDACTED]" else fake

    private fun requestBody(d: Demo) = when (d.path) {
        "/v1/login" -> """{"email":"${m("jane.doe@example.test")}","password":"${m("Summer-2026!")}","remember":true}"""
        else -> """{"productId":1029,"size":"42","quantity":2}"""
    }

    private fun responseBody(d: Demo) = when {
        d.path.startsWith("/v1/products/") -> """{"id":1029,"name":"Trail Runner 2","price":{"amount":89.9,"currency":"EUR"},"sizes":["40","41","42","43"],"inStock":true,"rating":4.6}"""
        d.path.startsWith("/v1/products") -> """{"items":[{"id":1029,"name":"Trail Runner 2","price":89.9},{"id":1030,"name":"City Walk","price":64.5}],"page":1,"total":48}"""
        d.path == "/v1/login" -> """{"user":{"id":42,"email":"${m("jane.doe@example.test")}","name":"Jane","verified":true},"token":"${m("eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI0MiJ9.demo")}","expiresIn":3600}"""
        d.status == 401 -> """{"error":"session_expired"}"""
        d.status == 500 -> """{"error":"upstream timeout"}"""
        else -> """{"user":{"id":42,"email":"${m("jane.doe@example.test")}","name":"Jane","verified":true},"cartItems":3,"currency":"EUR"}"""
    }

    private fun url(d: Demo) = d.path.replace("[REDACTED]", m("demo-7f3a91"))

    private fun entry(d: Demo): JsonObject = buildJsonObject {
        put("startedDateTime", "2026-11-23T07:37:34.357Z")
        put("time", d.time)
        put("serverIPAddress", "203.0.113.24")
        putJsonObject("request") {
            put("method", d.method); put("url", "https://api.example.test${url(d)}"); put("httpVersion", "HTTP/2.0")
            putJsonArray("headers") {
                addJsonObject { put("name", "user-agent"); put("value", "okhttp/4.12.0") }
                addJsonObject { put("name", "authorization"); put("value", m("Bearer eyJhbGciOiJIUzI1NiJ9.demo")) }
                addJsonObject { put("name", "x-device-id"); put("value", m("3f6c2a90-demo")) }
                addJsonObject { put("name", "accept"); put("value", "application/json") }
                addJsonObject { put("name", "accept-language"); put("value", "en-GB") }
            }
            putJsonArray("queryString") {}
            if (d.method == "POST") putJsonObject("postData") { put("mimeType", "application/json"); put("text", requestBody(d)) }
        }
        putJsonObject("response") {
            put("status", d.status); put("statusText", if (d.status == 200) "OK" else ""); put("httpVersion", "HTTP/2.0")
            putJsonArray("headers") {
                addJsonObject { put("name", "content-type"); put("value", d.mime) }
                addJsonObject { put("name", "cache-control"); put("value", "no-store") }
                if (d.path == "/v1/login") addJsonObject { put("name", "set-cookie"); put("value", m("session=demo-5f2c; HttpOnly")) }
            }
            putJsonObject("content") {
                put("mimeType", d.mime.ifEmpty { "x-unknown" }); put("size", d.size)
                if (d.mime == "application/json") put("text", responseBody(d))
            }
            if (d.status == 0) put("_error", "Client disconnected.")
        }
        putJsonObject("timings") { put("blocked", -1); put("dns", 4.1); put("connect", 12.4); put("ssl", 18.9); put("send", 0.2); put("wait", d.time * 0.8); put("receive", d.time * 0.1) }
        if (d.status == 101) putJsonArray("_webSocketMessages") {
            addJsonObject { put("type", "send"); put("opcode", 1); put("time", 1.7639e9); put("data", """{"subscribe":"stock","productIds":[1029,1030]}""") }
            addJsonObject { put("type", "receive"); put("opcode", 1); put("time", 1.7639e9 + 0.4); put("data", """{"productId":1029,"size":"42","inStock":12}""") }
            addJsonObject { put("type", "receive"); put("opcode", 1); put("time", 1.7639e9 + 2.1); put("data", """{"productId":1030,"size":"41","inStock":3}""") }
            addJsonObject { put("type", "send"); put("opcode", 1); put("time", 1.7639e9 + 3.0); put("data", """{"ping":1}""") }
            addJsonObject { put("type", "receive"); put("opcode", 1); put("time", 1.7639e9 + 3.1); put("data", """{"pong":1}""") }
        }
    }

    /** entries.jsonl + rows that point into it, like a real recording. */
    private fun recording(dir: Path, masked: Boolean = true): Pair<Path, List<Row>> {
        maskedDemo = masked
        val file = dir.resolve(if (masked) "entries.jsonl" else "entries-unmasked.jsonl")
        val rows = mutableListOf<Row>()
        Files.newOutputStream(file).use { os ->
            var off = 0L
            demo.forEachIndexed { i, d ->
                val bytes = (Json.encodeToString(JsonObject.serializer(), entry(d)) + "\n").toByteArray()
                os.write(bytes)
                rows += Row(
                    i + 1, d.method, "https://api.example.test${url(d)}", "api.example.test", url(d), d.status, d.mime, d.size, d.time,
                    1.7639e9 + i, if (d.status == 101) 5 else 0, if (d.status == 0) "Client disconnected." else "", if (masked) d.masked else 0, off, bytes.size - 1,
                )
                off += bytes.size
            }
        }
        maskedDemo = true
        return file to rows
    }

    private fun shot(
        name: String, theme: String, dir: Path = out, settings: (Settings) -> Settings = { it }, prepare: (Recorder, UiState) -> Unit,
    ) {
        val base = Settings(recordingsDir = "/Users/me/SafeHAR Recordings", theme = theme, language = I18n.lang)
        val rec = Recorder(live = false, initial = settings(base))
        val ui = UiState()
        prepare(rec, ui)
        // The scene's effects must run on the thread that renders. The default context (Unconfined) let an effect that
        // came back from Dispatchers.IO lay out and draw on the IO thread: on CI that broke Compose ("multithreaded
        // access to SnapshotStateObserver", "LayoutNode not found in RectList"). runBlocking keeps everything on this
        // thread, and delay() gives the effects their turn between frames.
        runBlocking {
            val scene = ImageComposeScene(1280 * 2, 820 * 2, Density(2f), coroutineContext) {
                AppTheme(theme, rec.settings.textScale) { AppScreen(rec, ui) }
            }
            try {
                var t = 0L
                // A few frames: details load from disk on Dispatchers.IO, dialogs fade in.
                repeat(25) { scene.render(t); t += 50_000_000; delay(15) }
                val png = scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes
                Files.write(dir.resolve("$name.png"), png)
            } finally {
                closeScene(scene)
            }
        }
    }

    /*
     * Compose's tear-down can fail on a node that was composed but never placed: "LayoutNode N not found in RectList"
     * from RectManager.remove() inside ImageComposeScene.close(). It happens on one thread too (seen once on the
     * macOS Intel CI runner after the one-thread fix), always after the PNG is written, so the screenshot is good.
     * Ignore only that error; any other failure in close() still fails the test.
     */
    private fun closeScene(scene: ImageComposeScene) {
        try {
            scene.close()
        } catch (e: IllegalArgumentException) {
            if (e.message?.contains("not found in RectList") != true) throw e
            System.err.println("ScreenshotTest: ignored Compose tear-down error: ${e.message}")
        }
    }

    private val phone = Device("FAKE0001", "device", "Pixel 8")
    private fun recordingSince(sec: Long) = RecState.Recording(phone, 8090, System.currentTimeMillis() - sec * 1000)

    @Test
    fun everyScreenInEveryLanguageAndTheme() {
        val dir = Files.createTempDirectory("tr-shots")
        val (entries, rows) = recording(dir)
        val hint = Hint("run:cert", warning = false) { t("hint.cert") }
        val tls = Hint("tls:phone") { tn("hint.tlsPhone", 3, "android.googleapis.com, play.googleapis.com, firebaseinstallations.googleapis.com") }
        for (lang in I18n.languages.keys) for (theme in listOf("light", "dark")) {
            I18n.apply(lang)
            val p = "$lang-$theme"
            shot("$p-1-welcome", theme) { rec, _ -> rec.showForTest(RecState.Idle, listOf(phone), phone.serial, emptyList(), null, emptyList()) }
            shot("$p-2-recording", theme) { rec, ui ->
                rec.showForTest(recordingSince(83), listOf(phone), phone.serial, rows, entries, listOf(hint, tls))
                ui.selected = rows[0]; ui.tab = Tab.Response
            }
            shot("$p-3-request", theme) { rec, ui ->
                rec.showForTest(RecState.Idle, listOf(phone), phone.serial, rows, entries, emptyList(), saved = dir.resolve("2026-11-23_073725_Pixel-8.safe.har"))
                ui.selected = rows[3]; ui.tab = Tab.Request; ui.status = "all"
            }
            shot("$p-4-timing", theme) { rec, ui ->
                rec.showForTest(RecState.Idle, listOf(phone), phone.serial, rows, entries, emptyList())
                ui.selected = rows[2]; ui.tab = Tab.Timing
            }
            shot("$p-5-settings", theme) { rec, ui -> rec.showForTest(RecState.Idle, listOf(phone), phone.serial, rows, entries, emptyList()); ui.showSettings = true }
            shot("$p-6-certificate", theme) { rec, ui -> rec.showForTest(RecState.Idle, listOf(phone), phone.serial, emptyList(), null, emptyList()); ui.showCert = true }
        }
        I18n.apply("en")
        val files = Files.list(out).use { s -> s.filter { it.toString().endsWith(".png") }.count() }
        assertTrue(files >= I18n.languages.size * 2 * 6, "expected all screenshots in $out, found $files")
    }

    /** Every feature and dialog, in English, for the product page. Values that would be private show as [REDACTED]. */
    @Test
    fun siteScreens() {
        I18n.apply("en")
        val dir = Files.createTempDirectory("tr-site")
        val (entries, rows) = recording(dir)
        val (plainEntries, plainRows) = recording(dir, masked = false)
        val saved = dir.resolve("2026-11-23_073725_Pixel-8.safe.har")
        val certHint = Hint("run:cert", warning = false) { t("hint.cert") }
        val tlsPhone = Hint("tls:phone") { tn("hint.tlsPhone", 3, "android.googleapis.com, play.googleapis.com, firebaseinstallations.googleapis.com") }
        val tlsServer = Hint("tls:server") { t("hint.tlsServer", "pay.example.test", "certificate verify failed") + " " + t("hint.tlsServer.mtls") }
        val recovered = Hint("run:recovered", warning = false) { tn("hint.recovered", 30, "/Users/me/SafeHAR Recordings/2026-11-23_101502_Pixel-8.recovered.safe.har") }
        val undo = Hint("run:undo", warning = false) { t("hint.undo", phone.serial) }
        val maskBack = Hint("run:maskBack", warning = false) { t("hint.maskBack") }
        val all = listOf(phone)
        for (theme in listOf("light", "dark")) {
            fun s(name: String, settings: (Settings) -> Settings = { it }, prepare: (Recorder, UiState) -> Unit) =
                shot("$name-$theme", theme, site, settings, prepare)

            s("01-welcome") { r, _ -> r.showForTest(RecState.Idle, all, phone.serial, emptyList(), null, emptyList()) }
            s("02-starting") { r, _ -> r.showForTest(RecState.Starting, all, phone.serial, emptyList(), null, emptyList()) }
            s("03-recording-response") { r, ui ->
                r.showForTest(recordingSince(83), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[1]; ui.tab = Tab.Response
            }
            s("04-masked-login-request") { r, ui ->
                r.showForTest(recordingSince(95), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[3]; ui.tab = Tab.Request
            }
            s("05-masked-login-response") { r, ui ->
                r.showForTest(recordingSince(97), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[3]; ui.tab = Tab.Response
            }
            s("06-overview") { r, ui ->
                r.showForTest(recordingSince(99), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[0]; ui.tab = Tab.Summary
            }
            s("07-websocket") { r, ui ->
                r.showForTest(recordingSince(120), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[10]; ui.tab = Tab.Messages
            }
            s("08-timing") { r, ui ->
                r.showForTest(recordingSince(130), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[2]; ui.tab = Tab.Timing
            }
            s("09-filter-errors") { r, ui ->
                r.showForTest(recordingSince(140), all, phone.serial, rows, entries, emptyList()); ui.status = "failed"; ui.selected = rows[11]
            }
            s("10-search") { r, ui ->
                r.showForTest(recordingSince(150), all, phone.serial, rows, entries, emptyList()); ui.query = "products"; ui.selected = rows[2]
            }
            s("11-no-match") { r, ui -> r.showForTest(recordingSince(155), all, phone.serial, rows, entries, emptyList()); ui.query = "checkout" }
            s("12-notices") { r, ui ->
                r.showForTest(recordingSince(60), all, phone.serial, rows, entries, listOf(certHint, tlsPhone, tlsServer)); ui.selected = rows[0]
            }
            s("13-unmasked-recording", { it.copy(mask = false) }) { r, ui ->
                r.showForTest(recordingSince(40), all, phone.serial, plainRows, plainEntries, emptyList(), mask = false); ui.selected = plainRows[3]; ui.tab = Tab.Request
            }
            s("14-saved") { r, ui ->
                r.showForTest(RecState.Idle, all, phone.serial, rows, entries, listOf(maskBack), saved = saved); ui.selected = rows[1]; ui.notify(t("toast.saved", saved.fileName))
            }
            s("15-copied-curl") { r, ui ->
                r.showForTest(RecState.Idle, all, phone.serial, rows, entries, emptyList(), saved = saved); ui.selected = rows[3]; ui.notify(t("toast.curlCopied"))
            }
            s("16-after-crash") { r, _ -> r.showForTest(RecState.Idle, all, phone.serial, emptyList(), null, listOf(recovered, undo)) }
            s("17-settings") { r, ui -> r.showForTest(RecState.Idle, all, phone.serial, rows, entries, emptyList()); ui.showSettings = true }
            s("18-certificate") { r, ui -> r.showForTest(RecState.Idle, all, phone.serial, emptyList(), null, emptyList()); ui.showCert = true }
            s("19-no-phone") { r, _ -> r.showForTest(RecState.Idle, emptyList(), null, emptyList(), null, emptyList()) }
            s("20-large-text", { it.copy(textScale = 1.15f) }) { r, ui ->
                r.showForTest(recordingSince(70), all, phone.serial, rows, entries, emptyList()); ui.selected = rows[2]; ui.tab = Tab.Response
            }
        }
        val files = Files.list(site).use { st -> st.filter { it.toString().endsWith(".png") }.count() }
        assertTrue(files >= 40, "expected 40 site screenshots in $site, found $files")
    }
}
