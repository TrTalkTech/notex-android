package app.notex.ui

import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.plain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTitleTypingTest {
    @Test
    fun laterTitleBuffersDoNotCopyTheParagraphAgain() {
        val first = NoteTitleTyping.reduce(NoteTitleTyping.State(), "Заметка", "Заметка\n")
        assertTrue(first.focusBody)
        assertEquals("Заметка", first.field)
        assertNull(first.insert)
        var body = NoteDoc(listOf(NoteLine()))
        var state = first.state
        listOf(
            "Заметка\nАбзац",
            "Заметка\nАбзац который",
            "Заметка\nАбзац который растёт по ширине",
        ).forEach { buffer ->
            val step = NoteTitleTyping.reduce(state, "Заметка", buffer)
            assertNull(step.insert)
            assertEquals("Заметка", step.field)
            state = step.state
        }
        assertEquals(1, body.lines.size)
        assertEquals("", body.lines.single().plain())
    }

    @Test
    fun oneNewlineInsertsTheTailOnce() {
        val step = NoteTitleTyping.reduce(NoteTitleTyping.State(), "", "\nАбзац который растёт по ширине")
        val placed = NoteTitleTyping.insertTail(NoteDoc(listOf(NoteLine())), step.insert!!)
        val again = NoteTitleTyping.reduce(step.state, "", "\nАбзац который растёт по ширине и ещё")
        assertNull(again.insert)
        assertEquals(1, placed.doc.lines.size)
        assertEquals("Абзац который растёт по ширине", placed.doc.lines.single().plain())
    }

    @Test
    fun typedNumberInTheMovedTailBecomesAList() {
        val step = NoteTitleTyping.reduce(NoteTitleTyping.State(), "", "\n1. First")
        val placed = NoteTitleTyping.insertTail(NoteDoc(listOf(NoteLine())), step.insert!!)
        assertEquals(NoteLineKind.Number, placed.doc.lines.single().kind)
        assertEquals("First", placed.doc.lines.single().plain())
        assertEquals("1. First", NoteMarkup.serialize(placed.doc))
    }
}
