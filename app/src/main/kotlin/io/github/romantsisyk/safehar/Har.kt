package io.github.romantsisyk.safehar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.RandomAccessFile
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** One request in the list. The full entry stays on disk at [off]..[off]+[len] of the session's entries.jsonl. */
data class Row(
    val id: Int,
    val method: String,
    val url: String,
    val host: String,
    val path: String,
    val status: Int,
    val mime: String,
    val size: Long,
    val time: Double,
    val ts: Double,
    val ws: Int,
    val error: String,
    val masked: Int,
    val off: Long,
    val len: Int,
) {
    val failed get() = status == 0
    val statusClass get() = when {
        status == 0 -> "failed"
        status < 200 -> "1xx"
        status < 300 -> "2xx"
        status < 400 -> "3xx"
        status < 500 -> "4xx"
        else -> "5xx"
    }

    companion object {
        fun fromEvent(ev: JsonObject): Row {
            fun s(k: String) = ev[k]?.jsonPrimitive?.content ?: ""
            val url = s("url")
            val path = runCatching { URI(url).let { (it.rawPath ?: "") + (it.rawQuery?.let { q -> "?$q" } ?: "") } }.getOrDefault(url)
            return Row(
                id = ev["id"]!!.jsonPrimitive.int,
                method = s("method"),
                url = url,
                host = s("host"),
                path = path.ifEmpty { "/" },
                status = ev["status"]?.jsonPrimitive?.intOrNull ?: 0,
                mime = s("mime"),
                size = ev["size"]?.jsonPrimitive?.long ?: 0,
                time = ev["time"]?.jsonPrimitive?.double ?: 0.0,
                ts = ev["ts"]?.jsonPrimitive?.double ?: 0.0,
                ws = ev["ws"]?.jsonPrimitive?.intOrNull ?: 0,
                error = s("error"),
                masked = ev["masked"]?.jsonPrimitive?.intOrNull ?: 0,
                off = ev["off"]!!.jsonPrimitive.long,
                len = ev["len"]!!.jsonPrimitive.int,
            )
        }
    }
}

object Har {
    const val VERSION = "0.2.2"

    fun readEntry(entries: Path, row: Row): JsonObject? = runCatching {
        RandomAccessFile(entries.toFile(), "r").use { f ->
            val buf = ByteArray(row.len)
            f.seek(row.off)
            f.readFully(buf)
            Json.parseToJsonElement(String(buf, Charsets.UTF_8)).jsonObject
        }
    }.getOrNull()

    private fun header(comment: String, engine: String): String {
        val creator = buildJsonObject {
            put("name", "SafeHAR"); put("version", VERSION); put("comment", engine)
        }
        return "{\"log\":{\"version\":\"1.2\",\"creator\":$creator,\"pages\":[],\"comment\":${JsonPrimitive(comment)},\"entries\":[\n"
    }

    /** Writes a HAR file from the entries file, in start-time order. Streams: memory does not grow with the file. */
    fun write(entries: Path, rows: List<Row>, out: Path, comment: String, engine: String) {
        Files.createDirectories(out.parent)
        val part = out.resolveSibling(out.fileName.toString() + ".part")
        try {
        Files.deleteIfExists(part)
        Files.createFile(part)
        Paths.ownerOnly(part) // recorded traffic: only this user may read it
        RandomAccessFile(entries.toFile(), "r").use { src ->
            Files.newOutputStream(part).buffered(1 shl 16).use { dst ->
                dst.write(header(comment, engine).toByteArray(Charsets.UTF_8))
                var first = true
                for (r in rows.sortedWith(compareBy({ it.ts }, { it.id }))) {
                    val buf = ByteArray(r.len)
                    src.seek(r.off)
                    src.readFully(buf)
                    if (!first) dst.write(",\n".toByteArray())
                    dst.write(buf, 0, trimNewline(buf))
                    first = false
                }
                dst.write("\n]}}\n".toByteArray())
            }
        }
        Files.move(part, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(part) // only left when writing failed
        }
    }

    /** Writes a HAR from every line of an entries file (used after a crash, when the list of rows is lost). */
    fun recover(entries: Path, out: Path, comment: String): Int {
        val part = out.resolveSibling(out.fileName.toString() + ".part")
        var n = 0
        try {
        Files.deleteIfExists(part)
        Files.createFile(part)
        Paths.ownerOnly(part)
        Files.newBufferedReader(entries, Charsets.UTF_8).use { src ->
            Files.newBufferedWriter(part, Charsets.UTF_8).use { dst ->
                dst.write(header(comment, "recovered"))
                src.lineSequence().filter { it.isNotBlank() && runCatching { Json.parseToJsonElement(it) }.isSuccess }.forEach {
                    if (n > 0) dst.write(",\n")
                    dst.write(it)
                    n++
                }
                dst.write("\n]}}\n")
            }
        }
        Files.move(part, out, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(part)
        }
        return n
    }

    private fun trimNewline(buf: ByteArray): Int {
        var n = buf.size
        while (n > 0 && (buf[n - 1] == '\n'.code.toByte() || buf[n - 1] == '\r'.code.toByte())) n--
        return n
    }
}
