package io.github.romantsisyk.safehar

import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EngineHarTest {

    @Test
    fun watchdogScriptHasNoDoubleQuotes() {
        // Windows breaks arguments with double quotes; the script must not need them.
        val s = Adb.watchdogScript("127.0.0.1:8090")
        assertFalse(s.contains('"'))
        assertTrue(s.contains("127.0.0.1:8090)"))
    }

    @Test
    fun rowsFromEvents() {
        val ev = Json.parseToJsonElement(
            """{"t":"entry","id":3,"method":"GET","url":"https://api.example.test/v1/odds?x=1","host":"api.example.test",
               "status":503,"mime":"application/json","size":12,"time":40.5,"ts":1.7E9,"ws":0,"error":"","masked":2,"off":10,"len":20}""",
        ).jsonObject
        val r = Row.fromEvent(ev)
        assertEquals("/v1/odds?x=1", r.path)
        assertEquals("5xx", r.statusClass)
        assertEquals(2, r.masked)
    }

    @Test
    fun curlKeepsMaskAndSkipsHost() {
        val e = Json.parseToJsonElement(
            """{"request":{"method":"POST","url":"https://a.test/login","headers":[{"name":"Host","value":"a.test"},
               {"name":"Authorization","value":"Bearer [REDACTED]"},{"name":"accept-encoding","value":"gzip"}],
               "postData":{"mimeType":"application/json","text":"{\"password\":\"[REDACTED]\"}"}}}""",
        ).jsonObject
        val c = Format.curl(e)
        assertTrue(c.contains("-X POST"))
        assertTrue(c.contains("Bearer [REDACTED]"))
        assertTrue(c.contains("--compressed"))
        assertFalse(c.contains("Host:"))
    }

    /** Real mitmdump from .venv: record through Engine, then write and parse the HAR. */
    @Test
    fun recordsAndWritesHar() {
        val mitmdump = Paths.mitmdump("") ?: return println("skipped: no mitmdump")
        val script = Paths.engineScript() ?: return println("skipped: no engine")
        val tmp = Files.createTempDirectory("tr-kt-")
        val web = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { x ->
                val body = """{"token":"eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0LXVzZXIifQ.c2lnbmF0dXJlLXRlc3Q","odds":2.5}""".toByteArray()
                x.responseHeaders.add("Content-Type", "application/json")
                x.sendResponseHeaders(if (x.requestURI.path == "/fail") 500 else 200, body.size.toLong())
                x.responseBody.use { it.write(body) }
            }
            start()
        }
        val port = Engine.pickPort(18090)
        val rows = CopyOnWriteArrayList<Row>()
        val ready = CompletableFuture<JsonObject>()
        val exited = CompletableFuture<Int>()
        val engine = Engine(
            EngineOptions(mitmdump, script, tmp.resolve("conf"), tmp.resolve("session"), port, mask = true),
            onEvent = { ev ->
                when (ev["t"]?.jsonPrimitive?.content) {
                    "ready" -> ready.complete(ev)
                    "entry" -> rows.add(Row.fromEvent(ev))
                }
            },
            onExit = { code, _ -> exited.complete(code) },
        )
        try {
            engine.start()
            ready.get(60, TimeUnit.SECONDS)
            val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", port))
            for (path in listOf("/b", "/a?access_token=qtok_123456", "/fail")) {
                val c = URI("http://127.0.0.1:${web.address.port}$path").toURL().openConnection(proxy) as java.net.HttpURLConnection
                runCatching { c.inputStream.readBytes() }
                c.disconnect()
            }
            val deadline = System.currentTimeMillis() + 10_000
            while (rows.size < 3 && System.currentTimeMillis() < deadline) Thread.sleep(50)
            assertEquals(3, rows.size)
            engine.stop()
            assertEquals(0, exited.get(20, TimeUnit.SECONDS))

            val out = tmp.resolve("out.safe.har")
            Har.write(tmp.resolve("session/entries.jsonl"), rows, out, "test", "mitmproxy")
            val text = Files.readString(out)
            assertFalse(text.contains("eyJhbGciOiJIUzI1NiJ9"), "JWT must be masked")
            assertFalse(text.contains("qtok_123456"), "query token must be masked")
            val har = Json.parseToJsonElement(text).jsonObject
            val entries = har["log"]!!.jsonObject["entries"]!!.jsonArray
            assertEquals(3, entries.size)
            val starts = entries.map { it.jsonObject["startedDateTime"]!!.jsonPrimitive.content }
            assertEquals(starts.sorted(), starts)
            assertTrue(text.contains("\\\"odds\\\":2.5"), "useful data stays (body text is escaped inside the HAR)")
        } finally {
            engine.kill()
            web.stop(0)
            tmp.toFile().deleteRecursively()
        }
    }
}
