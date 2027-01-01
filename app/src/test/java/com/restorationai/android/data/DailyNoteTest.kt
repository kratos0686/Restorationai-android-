package com.restorationai.android.data

import com.restorationai.android.ui.breakerLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyNoteTest {
    @Test
    fun offlineNoteHasOnlyWhatWasLogged() {
        val note = DailyNote.offline("Unit 4", "1 Main St", "Supply line leak", "Air readings:\n- Kitchen: 74.0°F\n")
        assertTrue(note.contains("Supply line leak"))
        assertTrue(note.contains("- Kitchen: 74.0°F"))
        // The old offline report claimed these whether or not anyone did them.
        listOf("[x]", "HEPA", "ontainment", "negative", "Class 3", "Category", "85%", "dehumidifier").forEach {
            assertFalse("note must not claim: $it", note.contains(it, ignoreCase = true))
        }
    }

    @Test
    fun emptyJobSaysSo() {
        val note = DailyNote.offline("Unit 4", "", "", "")
        assertTrue(note.contains("Nothing logged yet."))
        assertTrue(note.contains("Address: not entered"))
    }

    @Test
    fun plainNoteHasNoMarkdown() {
        assertEquals("Daily note: Unit 4\n- Kitchen #2: wet", DailyNote.plain("### Daily note: Unit 4\n- **Kitchen #2**: wet"))
    }

    @Test
    fun breakerLoadAddsBothMachineTypes() {
        assertEquals(16.5, breakerLoad(4, 2.5, 1, 6.5), 0.0001)
        assertEquals(0.0, breakerLoad(-1, 2.5, 0, 6.5), 0.0001)
    }
}
