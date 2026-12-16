package app.notex.ui

import androidx.compose.ui.text.TextRange
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteFieldFocusTest {
    private fun twoLines() = NoteDoc(
        listOf(
            NoteLine(runs = listOf(NoteRun("первая строка"))),
            NoteLine(runs = listOf(NoteRun("вторая строка"))),
        ),
    )

    @Test
    fun noteIme028FirstFocusSelection0DoesNotStealTappedLine() {
        val doc = twoLines()
        val visual = NoteMarkup.visual(doc)
        val midSecond = visual.lastIndexOf("строка")
        val tappedCaret = NoteMarkup.caretAtTappedLineEnd(doc, midSecond)
        val firstLineEnd = NoteMarkup.caretAtLineEnd(doc, 0)
        assertTrue(tappedCaret > firstLineEnd)
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 1), tappedCaret)
        assertEquals(firstLineEnd, NoteMarkup.caretAtTappedLineEnd(doc, 0))
        assertNotEquals(tappedCaret, firstLineEnd)

        val tap = NoteFocusIntent(NoteFocusKind.Tap, tappedCaret)
        val firstEcho = NoteFieldFocus.applyEcho(
            doc = doc,
            incomingStart = 0,
            incomingEnd = 0,
            intent = tap,
            composing = false,
        )
        assertEquals(TextRange(tappedCaret), firstEcho.first)
        assertEquals(NoteFocusKind.Tap, firstEcho.second.kind)

        val stolen = NoteFieldFocus.applyEcho(
            doc = doc,
            incomingStart = 0,
            incomingEnd = 0,
            intent = NoteFocusIntent(),
            composing = false,
        )
        assertNotEquals(tappedCaret, stolen.first.end)
        assertEquals(0, stolen.first.end)

        val secondEcho = NoteFieldFocus.applyEcho(
            doc = doc,
            incomingStart = 0,
            incomingEnd = 0,
            intent = firstEcho.second,
            composing = false,
        )
        assertEquals(TextRange(tappedCaret), secondEcho.first)
        assertEquals(NoteFocusKind.Tap, secondEcho.second.kind)

        val sameCaret = NoteFieldFocus.applyEcho(
            doc = doc,
            incomingStart = tappedCaret,
            incomingEnd = tappedCaret,
            intent = secondEcho.second,
            composing = false,
        )
        assertEquals(TextRange(tappedCaret), sameCaret.first)
        assertEquals(NoteFocusKind.Tap, sameCaret.second.kind)
    }

    @Test
    fun noteIme031RevealUsesSelectionEndNotStaleCursor() {
        val doc = twoLines()
        val placed = 180
        val (kept, intent) = NoteFieldFocus.applyEcho(
            doc = doc,
            incomingStart = 0,
            incomingEnd = 0,
            intent = NoteFocusIntent(NoteFocusKind.Tap, placed),
            composing = false,
        )
        assertEquals(placed, kept.end)
        assertTrue(kept.end > 0)
        assertEquals(NoteFocusKind.Tap, intent.kind)
        val again = NoteFieldFocus.applyEcho(
            doc = doc,
            incomingStart = 0,
            incomingEnd = 0,
            intent = intent,
            composing = false,
        )
        assertEquals(placed, again.first.end)
    }
}
