package app.notex.ui

import androidx.compose.ui.unit.Density
import app.notex.notes.NoteMarkup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteListMarkerAlignTest {
    @Test
    fun listAlign001MarkerBoxMatchesFirstLineHeight() {
        val density = Density(density = 2.5f, fontScale = 1f)
        val textSp = NoteMarkup.NOTE_TEXT_SIZE_DEFAULT
        val marker = noteListMarkerHeightDp(textSp, density)
        val firstLine = with(density) {
            noteLineHeight(textSp, NoteMarkup.BODY_LINE_HEIGHT_SP).toDp()
        }
        assertEquals(firstLine, marker)
        // Marker must stay on the first line box, not grow with wrapped item height.
        val twoLineGuess = firstLine * 2
        assertTrue(marker < twoLineGuess)
        assertEquals(NoteMarkup.BODY_LINE_HEIGHT_SP, NoteMarkup.LIST_LINE_HEIGHT_SP)
    }
}
