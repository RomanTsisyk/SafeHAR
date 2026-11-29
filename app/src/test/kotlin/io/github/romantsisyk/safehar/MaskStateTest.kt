package io.github.romantsisyk.safehar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Masking state shown to the user, and engine options that depend on settings. */
class MaskStateTest {

    private fun row(id: Int) = Row(id, "GET", "https://h.test/$id", "h.test", "/$id", 200, "application/json", 1, 1.0, id.toDouble(), 0, "", 0, 0, 1)

    @Test
    fun maskOffIsNeverWrittenToTheSettingsFile() {
        assertFalse("mask" in Settings(mask = false).toJson())
        assertFalse("mask" in Settings(mask = true).toJson())
    }

    @Test
    fun statusShowsTheRecordingsMaskingWhileItsRowsAreOnScreen() {
        val rec = Recorder(live = false, initial = Settings(mask = true))
        // An unmasked recording runs: settings already flipped back to "hidden" for the next one.
        rec.showForTest(RecState.Recording(null, 8090, 0), emptyList(), null, listOf(row(1)), null, emptyList(), mask = false)
        assertFalse(rec.maskOnScreen)
        assertFalse(rec.maskForToggle)
        // After Stop, the unmasked rows are still on screen; the toggle shows the next recording.
        rec.showForTest(RecState.Idle, emptyList(), null, listOf(row(1)), null, emptyList(), mask = false)
        assertFalse(rec.maskOnScreen)
        assertTrue(rec.maskForToggle)
        // List cleared: nothing unmasked on screen any more.
        rec.showForTest(RecState.Idle, emptyList(), null, emptyList(), null, emptyList(), mask = false)
        assertTrue(rec.maskOnScreen)
    }

    @Test
    fun largeBodyStreamingStaysAboveTheBodyLimit() {
        val mb = 1024L * 1024
        assertEquals(4 * mb, Engine.streamLimit(0))
        assertEquals(4 * mb, Engine.streamLimit(2 * mb))
        assertEquals(64 * mb + 1, Engine.streamLimit(64 * mb))
    }
}
