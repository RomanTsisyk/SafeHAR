package io.github.romantsisyk.safehar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/**
 * UI text in 8 languages. Text lives in resources/i18n/messages_<lang>.properties (UTF-8).
 * [lang] is Compose state: changing it redraws every text on screen.
 * Missing keys fall back to English, then to the key itself (so a gap is visible, never a crash).
 */
object I18n {
    /** Code to the language's own name, in menu order. */
    val languages = linkedMapOf(
        "en" to "English", "uk" to "Українська", "pl" to "Polski", "cs" to "Čeština",
        "de" to "Deutsch", "fr" to "Français", "it" to "Italiano", "es" to "Español",
    )

    var lang by mutableStateOf("en")
        private set

    /** Number format of the UI language (1.21 s in English, 1,21 s in German). */
    val locale: Locale get() = Locale.forLanguageTag(lang)

    private val tables = ConcurrentHashMap<String, Map<String, String>>()

    /** "system" or a language code from the settings. */
    fun apply(setting: String) { lang = resolve(setting) }

    fun resolve(setting: String): String =
        setting.takeIf { it in languages } ?: Locale.getDefault().language.takeIf { it in languages } ?: "en"

    fun table(code: String): Map<String, String> = tables.getOrPut(code) {
        val p = Properties()
        I18n::class.java.getResourceAsStream("/i18n/messages_$code.properties")?.reader(Charsets.UTF_8)?.use { p.load(it) }
        p.stringPropertyNames().associateWith { p.getProperty(it) }
    }

    fun text(key: String, vararg args: Any?): String = fill(table(lang)[key] ?: table("en")[key] ?: key, args)

    fun plural(key: String, n: Int, vararg args: Any?): String {
        val own = table(lang)
        val s = own["$key.${category(lang, n)}"] ?: own["$key.other"]
            ?: table("en")["$key.${category("en", n)}"] ?: table("en")["$key.other"] ?: key
        return fill(s, arrayOf(n, *args))
    }

    /** CLDR plural category for whole numbers, for the 8 languages. */
    fun category(code: String, n: Int): String {
        val m10 = n % 10
        val m100 = n % 100
        return when (code) {
            "uk" -> when {
                m10 == 1 && m100 != 11 -> "one"
                m10 in 2..4 && m100 !in 12..14 -> "few"
                else -> "many"
            }
            "pl" -> when {
                n == 1 -> "one"
                m10 in 2..4 && m100 !in 12..14 -> "few"
                else -> "many"
            }
            "cs" -> when (n) { 1 -> "one"; in 2..4 -> "few"; else -> "other" }
            "fr" -> if (n == 0 || n == 1) "one" else "other"
            else -> if (n == 1) "one" else "other"
        }
    }

    private val PLACEHOLDER = Regex("\\{(\\d+|mod)}")

    /** One pass, so an argument that itself contains "{1}" is never filled again. Null prints as empty. */
    private fun fill(s: String, args: Array<out Any?>): String = PLACEHOLDER.replace(s) { m ->
        val k = m.groupValues[1]
        if (k == "mod") Keys.mod else args.getOrNull(k.toInt())?.toString() ?: ""
    }
}

/** Short names used everywhere in the UI code. */
fun t(key: String, vararg args: Any?) = I18n.text(key, *args)
fun tn(key: String, n: Int, vararg args: Any?) = I18n.plural(key, n, *args)
