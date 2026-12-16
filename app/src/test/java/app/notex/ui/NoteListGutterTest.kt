package app.notex.ui

import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteListGutterTest {
    private fun converted(): NoteDoc {
        val phrase = "Да, наконец-то все работает как надо"
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun(phrase)))))
        return NoteMarkup.cycleCheck(body, 0, 0).first
    }

    @Test
    fun checkConvert003NoGuttersWhenLayoutTextDiffersFromVisual() {
        val doc = converted()
        val visual = NoteMarkup.visual(doc)
        val stale = "Да, наконец-то все работает как надо"
        assertFalse(NoteListGutters.layoutReady(visual, stale))
        assertTrue(NoteListGutters.layoutReady(visual, visual))
        assertTrue(NoteListGutters.markerRange(doc, 0) != null)
    }

    @Test
    fun checkConvert005GuttersAlignWhenLayoutMatchesVisual() {
        val doc = converted()
        val visual = NoteMarkup.visual(doc)
        assertTrue(NoteListGutters.layoutReady(visual, visual))
        val marker = NoteListGutters.markerRange(doc, 0)!!
        val first = NoteListGutters.firstPlainIndex(doc, 0)!!
        assertTrue(marker.last < first)
        assertEquals('Д', visual[first])
        assertTrue(visual.substring(marker.first, marker.last + 1).all { NoteMarkup.isGutterChar(it) })
    }

    @Test
    fun listMark001CompositionAppendKeepsGutters() {
        listOf(NoteLineKind.Check, NoteLineKind.Bullet, NoteLineKind.Number).forEach { kind ->
            val doc = NoteDoc(
                listOf(
                    NoteLine(kind, runs = listOf(NoteRun("пункт альфа"))),
                    NoteLine(kind, runs = listOf(NoteRun("пункт бета"))),
                    NoteLine(kind, runs = listOf(NoteRun("пункт гамма"))),
                ),
            )
            val visual = NoteMarkup.visual(doc)
            val at = NoteMarkup.caretAtLineEnd(doc, 1)
            val layout = visual.substring(0, at) + "я" + visual.substring(at)
            assertTrue(NoteListGutters.layoutReady(visual, visual, doc))
            assertTrue(NoteListGutters.layoutReady(visual, layout, doc))
            val stale = "пункт бета"
            assertFalse(NoteListGutters.layoutReady(visual, stale))
            assertFalse(NoteListGutters.layoutReady(visual, stale, doc))
            val shift = NoteListGutters.align(visual, layout)
            doc.lines.indices.forEach { index ->
                val marker = NoteListGutters.markerRange(doc, index)!!
                val from = NoteListGutters.mapOffset(marker.first, shift, layout.length)!!
                val to = NoteListGutters.mapOffset(marker.last, shift, layout.length)!!
                assertTrue((from..to).all { NoteMarkup.isGutterChar(layout[it]) })
            }
        }
    }

    @Test
    fun listMark003KeepLastGuttersWhenCompositionMappingFails() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("пункт"))),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        val grown = visual + "я"
        assertFalse(NoteListGutters.keepLastGutters(visual, visual, doc))
        assertFalse(NoteListGutters.keepLastGutters(visual, grown, doc))
        val stale = "Да, наконец-то все работает как надо"
        assertFalse(NoteListGutters.layoutReady(visual, stale, doc))
    }

    @Test
    fun listMark002MiddleCompositionMapsNeighborMarkers() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("один"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("два длинных"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("три"))),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        val range = NoteMarkup.lineRange(doc, 1)
        val insertAt = range.start + NoteMarkup.prefixLength(doc, 1) + 3
        val layout = visual.substring(0, insertAt) + "жж" + visual.substring(insertAt)
        assertTrue(NoteListGutters.layoutReady(visual, layout, doc))
        val shift = NoteListGutters.align(visual, layout)
        listOf(0, 2).forEach { index ->
            val marker = NoteListGutters.markerRange(doc, index)!!
            val from = NoteListGutters.mapOffset(marker.first, shift, layout.length)!!
            val to = NoteListGutters.mapOffset(marker.last, shift, layout.length)!!
            assertTrue((from..to).all { NoteMarkup.isGutterChar(layout[it]) })
        }
    }
}
