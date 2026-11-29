package io.github.romantsisyk.safehar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Every language has every text, keeps the placeholders, and has all plural forms it needs. */
class I18nTest {
    private val en = I18n.table("en")
    private val pluralBases = en.keys.filter { it.endsWith(".other") }.map { it.removeSuffix(".other") }.toSet()
    private fun placeholders(s: String) = Regex("\\{(\\d|mod)}").findAll(s).map { it.value }.toSortedSet()

    /** Plural forms each language must have (CLDR categories for whole numbers). */
    private val forms = mapOf(
        "uk" to listOf("one", "few", "many"), "pl" to listOf("one", "few", "many"), "cs" to listOf("one", "few", "other"),
    ).withDefault { listOf("one", "other") }

    @Test
    fun everyLanguageHasEveryTextWithTheSamePlaceholders() {
        val problems = mutableListOf<String>()
        for (code in I18n.languages.keys) {
            val table = I18n.table(code)
            assertTrue(table.isNotEmpty(), "messages_$code.properties is missing")
            for ((key, value) in en) {
                val base = key.substringBeforeLast('.')
                if (base in pluralBases) continue
                val own = table[key]
                if (own == null) { problems += "$code: missing $key"; continue }
                if (placeholders(own) != placeholders(value)) problems += "$code: $key placeholders ${placeholders(own)} != ${placeholders(value)}"
                if (own.isBlank()) problems += "$code: $key is empty"
            }
            for (base in pluralBases) {
                val want = placeholders(en.getValue("$base.other"))
                for (f in forms.getValue(code)) {
                    val own = table["$base.$f"]
                    if (own == null) problems += "$code: missing $base.$f"
                    else if (placeholders(own) != want) problems += "$code: $base.$f placeholders ${placeholders(own)} != $want"
                }
            }
        }
        assertEquals(emptyList(), problems)
    }

    @Test
    fun pluralRules() {
        assertEquals(listOf("one", "few", "many", "many", "one", "few"), listOf(1, 3, 5, 11, 21, 22).map { I18n.category("uk", it) })
        assertEquals(listOf("one", "few", "many", "many", "many", "few"), listOf(1, 3, 5, 12, 21, 22).map { I18n.category("pl", it) })
        assertEquals(listOf("one", "few", "other"), listOf(1, 4, 5).map { I18n.category("cs", it) })
        assertEquals(listOf("one", "one", "other"), listOf(0, 1, 2).map { I18n.category("fr", it) })
        assertEquals(listOf("other", "one", "other"), listOf(0, 1, 2).map { I18n.category("de", it) })
    }
}
