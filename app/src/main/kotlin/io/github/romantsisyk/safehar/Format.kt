package io.github.romantsisyk.safehar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object Format {
    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    fun size(b: Long): String = when {
        b <= 0 -> "–"
        b < 1024 -> "$b B"
        b < 1024 * 1024 -> "%.1f KB".format(I18n.locale, b / 1024.0)
        else -> "%.1f MB".format(I18n.locale, b / 1024.0 / 1024.0)
    }

    fun ms(t: Double): String = when {
        t <= 0 -> "–"
        t < 1000 -> "${t.toInt()} ms"
        else -> "%.2f s".format(I18n.locale, t / 1000)
    }

    fun type(mime: String, ws: Int): String = when {
        ws > 0 -> "ws"
        mime.contains("json") || mime.contains("graphql") -> "json"
        mime.contains("html") -> "html"
        mime.contains("javascript") -> "js"
        mime.contains("css") -> "css"
        mime.startsWith("image/") -> "img"
        mime.startsWith("font/") || mime.contains("woff") -> "font"
        mime.startsWith("video/") || mime.startsWith("audio/") || mime.contains("mpegurl") -> "media"
        mime.contains("xml") -> "xml"
        mime.startsWith("text/") -> "text"
        mime.isBlank() -> ""
        else -> mime.substringAfter('/').take(10)
    }

    /** Pretty JSON when the text is JSON, else the text as is. Long texts are cut to [limit] characters. */
    fun body(text: String, limit: Int = 200_000): Pair<String, Boolean> {
        val t = text.trim()
        val shown = if ((t.startsWith("{") || t.startsWith("[")) && t.length <= 2_000_000) {
            runCatching { pretty.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(t)) }.getOrDefault(text)
        } else text
        return if (shown.length > limit) shown.take(limit) to true else shown to false
    }

    fun headers(o: JsonObject?, key: String): List<Pair<String, String>> =
        (o?.get(key) as? JsonArray)?.mapNotNull {
            val h = it as? JsonObject ?: return@mapNotNull null
            (h["name"]?.jsonPrimitive?.content ?: "") to (h["value"]?.jsonPrimitive?.content ?: "")
        } ?: emptyList()

    fun str(o: JsonObject?, vararg path: String): String {
        var cur: JsonElement? = o
        for (p in path) cur = (cur as? JsonObject)?.get(p)
        return runCatching { cur?.jsonPrimitive?.content }.getOrNull() ?: ""
    }

    fun obj(o: JsonObject?, key: String): JsonObject? = o?.get(key) as? JsonObject

    fun arr(o: JsonObject?, key: String): JsonArray? = runCatching { o?.get(key)?.jsonArray }.getOrNull()

    fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** cURL command for the request (masked values stay masked). */
    fun curl(entry: JsonObject): String {
        val req = obj(entry, "request")
        val method = str(req, "method")
        val parts = mutableListOf("curl")
        if (method != "GET") parts += "-X $method"
        parts += shellQuote(str(req, "url"))
        var compressed = false
        for ((n, v) in headers(req, "headers")) {
            val ln = n.lowercase()
            if (ln.startsWith(":") || ln in setOf("content-length", "host", "connection")) continue
            if (ln == "accept-encoding") { compressed = true; continue }
            parts += "-H " + shellQuote("$n: $v")
        }
        val pd = obj(req, "postData")
        val text = str(pd, "text")
        if (text.isNotEmpty() && str(pd, "_encoding") != "base64") parts += "--data-raw " + shellQuote(text)
        if (compressed) parts += "--compressed"
        return parts.joinToString(" \\\n  ")
    }

    fun entryObj(e: JsonElement?): JsonObject? = runCatching { e?.jsonObject }.getOrNull()
}
