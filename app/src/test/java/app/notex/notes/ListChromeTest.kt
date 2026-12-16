package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-канон визуала списка. Картина:
 * зазор блока только на стыке абзац↔список, пункты 24sp без extraItemGap,
 * hang restLine = prefix, Enter на checked добавляет пустой unchecked ниже.
 */
class ListChromeTest {
    @Test
    fun listChrome001() {
        // LIST-CHROME-001: у check0/1/2 spec != null, extraItemGap == false,
        // lineHeightSp == 24 (LIST_LINE_HEIGHT_SP), firstLineEm == 0,
        // restLineEm == hangEm == prefixLength.
        val doc = chromeFixture()
        listOf(1, 2, 3).forEach { index ->
            val spec = NoteMarkup.listParagraphSpec(doc, index)
            assertNotNull("пункт $index должен иметь hang-spec", spec)
            val hang = NoteMarkup.listHangEm(doc, index)
            val prefix = NoteMarkup.prefixLength(doc, index)
            assertFalse(spec!!.extraItemGap)
            assertFalse(spec.ownLineHeight)
            assertEquals(24, spec.lineHeightSp)
            assertEquals(NoteMarkup.LIST_LINE_HEIGHT_SP, spec.lineHeightSp)
            assertEquals(0, spec.firstLineEm)
            assertEquals(hang, spec.hangEm)
            assertEquals(hang, spec.restLineEm)
            assertEquals(prefix, spec.restLineEm)
        }
    }

    @Test
    fun listChrome002() {
        // LIST-CHROME-002: extra list block gap ONLY at body↔list junction,
        // never between list items. body0.extraBelow, body1.extraAbove;
        // у пунктов paragraphPad.any == false.
        val doc = chromeFixture()
        val body0 = NoteMarkup.paragraphPad(doc, 0)
        val body1 = NoteMarkup.paragraphPad(doc, 4)
        assertTrue(body0.extraBelow)
        assertFalse(body0.extraAbove)
        assertTrue(body1.extraAbove)
        assertFalse(body1.extraBelow)
        listOf(1, 2, 3).forEach { index ->
            assertFalse(
                "пункт $index не должен нести зазор блока",
                NoteMarkup.paragraphPad(doc, index).any,
            )
        }
    }

    @Test
    fun listChrome003() {
        // LIST-CHROME-003: listParagraphSpec(body) == null.
        val doc = chromeFixture()
        assertNull(NoteMarkup.listParagraphSpec(doc, 0))
        assertNull(NoteMarkup.listParagraphSpec(doc, 4))
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("абзац")))))
        assertNull(NoteMarkup.listParagraphSpec(body, 0))
        assertEquals(0, NoteMarkup.listHangEm(body, 0))
    }

    @Test
    fun listChrome004() {
        // LIST-CHROME-004: вложенный bullet (indent=1) имеет restLineEm больше,
        // чем пункт с indent=0.
        val nested = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("вне")), indent = 0),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("внутри")), indent = 1),
            ),
        )
        val outer = NoteMarkup.listParagraphSpec(nested, 0)
        val inner = NoteMarkup.listParagraphSpec(nested, 1)
        assertNotNull(outer)
        assertNotNull(inner)
        assertTrue(inner!!.restLineEm > outer!!.restLineEm)
        assertEquals(NoteMarkup.prefixLength(nested, 1), inner.restLineEm)
        assertEquals(NoteMarkup.listHangEm(nested, 1), inner.hangEm)
    }

    @Test
    fun listChrome005ParagraphRangesAbutIncludingBreak() {
        // LIST-CHROME-005: стиль пункта включает '\n' до следующего, диапазоны
        // соседних пунктов смыкаются — иначе Compose рисует пустой абзац
        // и увеличенный интервал между элементами.
        val doc = chromeFixture()
        val text = NoteMarkup.visual(doc)
        val check0 = NoteMarkup.lineRange(doc, 1)
        val check1 = NoteMarkup.lineRange(doc, 2)
        val check2 = NoteMarkup.lineRange(doc, 3)
        assertEquals(check0.styleEnd, check1.start)
        assertEquals(check1.styleEnd, check2.start)
        assertEquals('\n', text[check0.contentEnd])
        assertEquals('\n', text[check1.contentEnd])
        assertEquals(check0.contentEnd + 1, check0.styleEnd)
        assertEquals(check1.contentEnd + 1, check1.styleEnd)
        assertFalse(NoteMarkup.listParagraphSpec(doc, 1)!!.ownLineHeight)
        assertFalse(NoteMarkup.listParagraphSpec(doc, 2)!!.ownLineHeight)
    }

    @Test
    fun listChrome006WrappingBodyJoinDoesNotStretchContent() {
        // LIST-CHROME-006: 32 стыка = 24 переносов тела + 8 на `\n`, не lineHeight 32
        // на всём соседнем абзаце. Hang пунктов между собой по-прежнему включает `\n`.
        val wrap = "Проверяем работу разных форматов стилей в заметке"
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun(wrap))),
                NoteLine(
                    NoteLineKind.Check,
                    runs = listOf(NoteRun("Воткнул чекбокс и в этот момент интервал")),
                ),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("короткий"))),
                NoteLine(runs = listOf(NoteRun("абзац после списка"))),
            ),
        )
        assertEquals(8, NoteMarkup.LIST_JUNCTION_GAP_SP)
        assertEquals(
            NoteMarkup.LIST_BLOCK_LINE_HEIGHT_SP,
            NoteMarkup.BODY_LINE_HEIGHT_SP + NoteMarkup.LIST_JUNCTION_GAP_SP,
        )
        val body0 = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(body0.extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(body0))
        assertTrue(NoteMarkup.needsParagraphChrome(doc, 0))
        assertNull(NoteMarkup.paragraphChromeRange(doc, 0))
        val join0 = NoteMarkup.junctionBreakRange(doc, 0)
        assertNotNull(join0)
        assertEquals(8, NoteMarkup.junctionGapSp(doc, 0))
        val visual = NoteMarkup.visual(doc)
        assertEquals('\n', visual[join0!!.first])
        val check0Chrome = NoteMarkup.paragraphChromeRange(doc, 1)
        assertNotNull(check0Chrome)
        val check0 = NoteMarkup.lineRange(doc, 1)
        assertEquals(check0.contentEnd, check0Chrome!!.last + 1)
        val itemBreak = NoteMarkup.listItemBreakRange(doc, 1)
        assertNotNull(itemBreak)
        assertEquals(check0.contentEnd, itemBreak!!.first)
        assertEquals(check0.styleEnd, itemBreak.last + 1)
        assertNull(NoteMarkup.junctionBreakRange(doc, 1))
        val check1Chrome = NoteMarkup.paragraphChromeRange(doc, 2)
        assertNotNull(check1Chrome)
        val check1 = NoteMarkup.lineRange(doc, 2)
        assertEquals(check1.contentEnd, check1Chrome!!.last + 1)
        val joinLast = NoteMarkup.junctionBreakRange(doc, 2)
        assertNotNull(joinLast)
        assertEquals('\n', visual[joinLast!!.first])
        assertEquals(8, NoteMarkup.junctionGapSp(doc, 2))
        assertNull(NoteMarkup.paragraphChromeRange(doc, 3))
        assertTrue(NoteMarkup.paragraphPad(doc, 3).extraAbove)
    }

    @Test
    fun listEnter001() {
        // LIST-ENTER-001: Enter в конце check2 (checked) → новая пустая Check-строка,
        // checked=false; визуал прежних строк не становится Body;
        // каретка не в 0 старой строки, а на новой после маркера.
        val doc = chromeFixture()
        val at = NoteMarkup.caretAtLineEnd(doc, 3)
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
        val next = edit.doc
        assertEquals(6, next.lines.size)
        assertEquals(NoteLineKind.Body, next.lines[0].kind)
        assertEquals(NoteLineKind.Check, next.lines[1].kind)
        assertEquals(NoteLineKind.Check, next.lines[2].kind)
        assertEquals(NoteLineKind.Check, next.lines[3].kind)
        assertTrue(next.lines[3].checked)
        assertEquals("готово", next.lines[3].plain())
        assertEquals(NoteLineKind.Check, next.lines[4].kind)
        assertFalse(next.lines[4].checked)
        assertTrue(next.lines[4].plain().isEmpty())
        assertEquals(NoteLineKind.Body, next.lines[5].kind)
        assertFalse(next.lines.any { it.kind == NoteLineKind.Body && it.plain() == "готово" })
        val beforeNew = NoteMarkup.visual(NoteDoc(next.lines.take(4)))
        val expected = beforeNew.length + 1 + NoteMarkup.prefixLength(next, 4)
        assertEquals(expected, edit.cursor)
        assertTrue(edit.cursor > at)
        assertTrue(edit.cursor != 0)
        val oldLineStart = NoteMarkup.visual(NoteDoc(next.lines.take(3))).length + 1
        assertTrue(edit.cursor != oldLineStart)
    }

    @Test
    fun listEnter002() {
        // LIST-ENTER-002: Enter в конце непустого unchecked → новая Check-строка,
        // не Body и не прыжок caret в 0 старой строки.
        val doc = chromeFixture()
        val at = NoteMarkup.caretAtLineEnd(doc, 1)
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
        val next = edit.doc
        assertEquals(6, next.lines.size)
        assertEquals(NoteLineKind.Check, next.lines[1].kind)
        assertEquals("короткий", next.lines[1].plain())
        assertFalse(next.lines[1].checked)
        assertEquals(NoteLineKind.Check, next.lines[2].kind)
        assertFalse(next.lines[2].checked)
        assertTrue(next.lines[2].plain().isEmpty())
        assertFalse(next.lines[2].kind == NoteLineKind.Body)
        val beforeNew = NoteMarkup.visual(NoteDoc(next.lines.take(2)))
        val expected = beforeNew.length + 1 + NoteMarkup.prefixLength(next, 2)
        assertEquals(expected, edit.cursor)
        assertTrue(edit.cursor != 0)
        val oldLineStart = NoteMarkup.visual(NoteDoc(next.lines.take(1))).length + 1
        assertTrue(edit.cursor != oldLineStart)
    }

    @Test
    fun listEnter003ParagraphSeparatorContinuesList() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача")))))
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, visual.length, visual.length, visual + "\u2029", null)
        assertEquals(2, edit.doc.lines.size)
        assertEquals(NoteLineKind.Check, edit.doc.lines[0].kind)
        assertEquals("задача", edit.doc.lines[0].plain())
        assertEquals(NoteLineKind.Check, edit.doc.lines[1].kind)
        assertFalse(edit.doc.lines[1].checked)
        assertTrue(edit.doc.lines[1].plain().isEmpty())
        assertFalse(edit.doc.lines.any { it.kind == NoteLineKind.Body })
        val lineSep = NoteMarkup.edit(doc, visual.length, visual.length, visual + "\u2028", null)
        assertEquals(NoteLineKind.Check, lineSep.doc.lines[1].kind)
        assertTrue(lineSep.doc.lines[1].plain().isEmpty())
        assertFalse(lineSep.doc.lines.any { it.kind == NoteLineKind.Body })
    }

    @Test
    fun listEnter004BulletEnterContinuesNotBody() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт")))))
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, visual.length, visual.length, visual + "\n", null)
        assertEquals(2, edit.doc.lines.size)
        assertEquals(NoteLineKind.Bullet, edit.doc.lines[0].kind)
        assertEquals("пункт", edit.doc.lines[0].plain())
        assertEquals(NoteLineKind.Bullet, edit.doc.lines[1].kind)
        assertTrue(edit.doc.lines[1].plain().isEmpty())
        assertFalse(edit.doc.lines.any { it.kind == NoteLineKind.Body })
    }

    private fun chromeFixture(): NoteDoc = NoteDoc(
        listOf(
            NoteLine(runs = listOf(NoteRun("абзац до списка"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("короткий"))),
            NoteLine(
                NoteLineKind.Check,
                runs = listOf(NoteRun("первая строка пункта продолжение того же пункта")),
            ),
            NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("готово"))),
            NoteLine(runs = listOf(NoteRun("абзац после списка"))),
        ),
    )
}
