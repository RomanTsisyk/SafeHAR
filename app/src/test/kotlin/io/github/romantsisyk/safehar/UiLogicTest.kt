package io.github.romantsisyk.safehar

import androidx.compose.ui.text.AnnotatedString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Screen logic that has no Compose test library here: keyboard selection and JSON colours. */
class UiLogicTest {

    private fun row(id: Int) = Row(id, "GET", "https://h.test/$id", "h.test", "/$id", 200, "application/json", 1, 1.0, id.toDouble(), 0, "", 0, 0, 1)

    @Test
    fun arrowKeysMoveTheSelectionInsideTheList() {
        val ui = UiState()
        assertFalse(ui.moveSelection(1), "empty list: key not used")
        ui.visibleRows = (1..5).map(::row)
        assertTrue(ui.moveSelection(1))
        assertEquals(1, ui.selected?.id, "nothing selected: the first row")
        ui.moveSelection(1); ui.moveSelection(1)
        assertEquals(3, ui.selected?.id)
        ui.moveSelection(20)
        assertEquals(5, ui.selected?.id, "page down stops at the last row")
        ui.moveSelection(-20)
        assertEquals(1, ui.selected?.id, "page up stops at the first row")
    }

    @Test
    fun arrowKeysAreLeftToOpenDialogs() {
        val ui = UiState()
        ui.visibleRows = listOf(row(1))
        ui.showSettings = true
        assertFalse(ui.moveSelection(1))
        assertNull(ui.selected)
    }

    private fun colorsAt(s: AnnotatedString, text: String) =
        s.spanStyles.filter { it.start <= s.text.indexOf(text) && it.end > s.text.indexOf(text) }.map { it.item.color }

    @Test
    fun jsonSyntaxColoursKeysValuesAndMaskedValues() {
        val c = Semantic(
            success = androidx.compose.ui.graphics.Color.Green, warning = androidx.compose.ui.graphics.Color.Yellow,
            redirect = androidx.compose.ui.graphics.Color.Magenta, warningContainer = androidx.compose.ui.graphics.Color.White,
            onWarningContainer = androidx.compose.ui.graphics.Color.Black, record = androidx.compose.ui.graphics.Color.Red,
            get = androidx.compose.ui.graphics.Color.Blue, post = androidx.compose.ui.graphics.Color.Green,
            put = androidx.compose.ui.graphics.Color.Yellow, delete = androidx.compose.ui.graphics.Color.Red,
            jsonKey = androidx.compose.ui.graphics.Color(1), jsonString = androidx.compose.ui.graphics.Color(2),
            jsonNumber = androidx.compose.ui.graphics.Color(3), jsonLiteral = androidx.compose.ui.graphics.Color(4),
            masked = androidx.compose.ui.graphics.Color(5), maskedBg = androidx.compose.ui.graphics.Color(6), timing = emptyList(),
        )
        val s = syntax("{\n  \"odds\": 2.5,\n  \"live\": true,\n  \"name\": \"Final \\\"A\\\"\",\n  \"token\": \"[REDACTED]\"\n}", c)
        assertTrue(c.jsonKey in colorsAt(s, "\"odds\""))
        assertTrue(c.jsonNumber in colorsAt(s, "2.5"))
        assertTrue(c.jsonLiteral in colorsAt(s, "true"))
        assertTrue(c.jsonString in colorsAt(s, "\"Final"), "escaped quotes stay inside one string")
        assertTrue(c.masked in colorsAt(s, "[REDACTED]"))
        // Plain text is not coloured as JSON.
        assertTrue(syntax("hello 42 true", c).spanStyles.isEmpty())
    }
}
