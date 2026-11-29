package io.github.romantsisyk.safehar

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path

data class Settings(
    /** In memory only: never saved, so every launch starts with masking on (off lasts one recording at most). */
    val mask: Boolean = true,
    val port: Int = 8090,
    val recordingsDir: String = Paths.defaultRecordings.toString(),
    val clientCert: String = "",
    val upstreamCa: String = "",
    val passthrough: String = "",
    val maxBodyMb: Int = 2,
    val adbPath: String = "",
    val mitmdumpPath: String = "",
    val lastSerial: String = "",
    /** "system", "light" or "dark". */
    val theme: String = "system",
    /** "system" or a code from [I18n.languages]. */
    val language: String = "system",
    /** Text size: 0.9 small, 1.0 normal, 1.15 large. */
    val textScale: Float = 1.0f,
) {
    val recordings: Path get() = Path.of(recordingsDir)

    fun toJson(): JsonObject = buildJsonObject {
        put("port", port); put("recordingsDir", recordingsDir)
        put("clientCert", clientCert); put("upstreamCa", upstreamCa); put("passthrough", passthrough)
        put("maxBodyMb", maxBodyMb); put("adbPath", adbPath); put("mitmdumpPath", mitmdumpPath); put("lastSerial", lastSerial); put("theme", theme); put("language", language); put("textScale", textScale)
    }

    fun save() {
        Files.createDirectories(Paths.settingsFile.parent)
        Files.writeString(Paths.settingsFile, Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), toJson()))
    }

    companion object {
        fun load(): Settings {
            val o = runCatching { Json.parseToJsonElement(Files.readString(Paths.settingsFile)).jsonObject }.getOrNull() ?: return Settings()
            val d = Settings()
            fun s(k: String, def: String) = o[k]?.jsonPrimitive?.content ?: def
            return Settings(
                // "mask" in a settings file from an older version is ignored on purpose.
                port = o["port"]?.jsonPrimitive?.intOrNull?.takeIf { it in 1024..65535 } ?: d.port,
                recordingsDir = s("recordingsDir", d.recordingsDir),
                clientCert = s("clientCert", ""),
                upstreamCa = s("upstreamCa", ""),
                passthrough = s("passthrough", ""),
                maxBodyMb = o["maxBodyMb"]?.jsonPrimitive?.intOrNull?.coerceIn(0, 64) ?: d.maxBodyMb,
                adbPath = s("adbPath", ""),
                mitmdumpPath = s("mitmdumpPath", ""),
                lastSerial = s("lastSerial", ""),
                theme = s("theme", "system").takeIf { it in setOf("system", "light", "dark") } ?: "system",
                language = s("language", "system").takeIf { it == "system" || it in I18n.languages } ?: "system",
                textScale = o["textScale"]?.jsonPrimitive?.floatOrNull?.coerceIn(0.8f, 1.3f) ?: 1.0f,
            )
        }
    }
}
