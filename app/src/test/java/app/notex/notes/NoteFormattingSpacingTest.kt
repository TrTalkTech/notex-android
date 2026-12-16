package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM канон интервалов из tools/note-formatting-scenarios.md.
 * Имя метода = id сценария.
 */
class NoteFormattingSpacingTest {
    @Test
    fun noteFmt001BodyOnlyAll24NoJunction() {
        val doc = docBody()
        doc.lines.indices.forEach { index ->
            val pad = NoteMarkup.paragraphPad(doc, index)
            assertFalse(pad.any)
            assertEquals(NoteMarkup.LIST_LINE_HEIGHT_SP, NoteMarkup.paragraphPadHeightSp(pad))
            assertNull(NoteMarkup.listParagraphSpec(doc, index))
            assertEquals(0, NoteMarkup.listHangEm(doc, index))
            assertFalse(NoteMarkup.isListKind(doc.lines[index].kind))
        }
        assertEquals(NoteMarkup.BODY_LINE_HEIGHT_SP, NoteMarkup.LIST_LINE_HEIGHT_SP)
        assertEquals(24, NoteMarkup.BODY_LINE_HEIGHT_SP)
        assertEquals(32, NoteMarkup.LIST_BLOCK_LINE_HEIGHT_SP)
    }

    @Test
    fun noteFmt002ListAtStartHasNo32Above() {
        val doc = docStart()
        assertFalse(NoteMarkup.paragraphPad(doc, 0).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        assertEquals(24, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(doc, 0)))
        val body = NoteMarkup.paragraphPad(doc, 2)
        assertTrue(body.extraAbove)
        assertFalse(body.extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(body))
        assertTrue(NoteMarkup.listBlockEdge(doc, 0).first)
        assertFalse(NoteMarkup.listParagraphSpec(doc, 0)!!.ownLineHeight)
    }

    @Test
    fun noteFmt003ListAtEndHasNo32Below() {
        val doc = docEnd()
        val body = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(body.extraBelow)
        assertFalse(body.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(body))
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 2).any)
        assertTrue(NoteMarkup.listBlockEdge(doc, 2).last)
    }

    @Test
    fun noteFmt004BodyBetweenListsPadsBothSides() {
        val doc = docSplit()
        assertFalse(NoteMarkup.paragraphPad(doc, 0).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        val mid = NoteMarkup.paragraphPad(doc, 2)
        assertTrue(mid.extraAbove)
        assertTrue(mid.extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(mid))
        assertFalse(NoteMarkup.paragraphPad(doc, 3).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 4).any)
    }

    @Test
    fun noteFmt005MixedMarkersAreOneBlock() {
        val doc = docMixed()
        val before = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(before.extraBelow)
        assertFalse(before.extraAbove)
        listOf(1, 2, 3).forEach { index ->
            assertTrue(NoteMarkup.isListKind(doc.lines[index].kind))
            assertFalse(NoteMarkup.paragraphPad(doc, index).any)
            assertEquals(24, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(doc, index)))
        }
        val after = NoteMarkup.paragraphPad(doc, 4)
        assertTrue(after.extraAbove)
        assertFalse(after.extraBelow)
    }

    @Test
    fun noteFmt006Heading2Carries32Junction() {
        val doc = docH2()
        val h2 = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(h2.extraBelow)
        assertFalse(h2.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(h2))
        assertNull(NoteMarkup.listParagraphSpec(doc, 0))
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 2).any)
        val h3 = NoteMarkup.paragraphPad(doc, 3)
        assertTrue(h3.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(h3))
    }

    @Test
    fun noteFmt007Heading3Carries32Junction() {
        val doc = docH3()
        val h3 = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(h3.extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(h3))
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        val body = NoteMarkup.paragraphPad(doc, 2)
        assertTrue(body.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(body))
    }

    @Test
    fun noteFmt008MonoCarries32Junction() {
        val doc = docMono()
        val top = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(top.extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(top))
        assertNull(NoteMarkup.listParagraphSpec(doc, 0))
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 2).any)
        val bottom = NoteMarkup.paragraphPad(doc, 3)
        assertTrue(bottom.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(bottom))
    }

    @Test
    fun noteFmt009NumberEnterContinuesNotBody() {
        val doc = docEnterNumber()
        val at = NoteMarkup.caretAtLineEnd(doc, 0)
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
        assertEquals(2, edit.doc.lines.size)
        assertEquals(NoteLineKind.Number, edit.doc.lines[0].kind)
        assertEquals("раз", edit.doc.lines[0].plain())
        assertEquals(NoteLineKind.Number, edit.doc.lines[1].kind)
        assertTrue(edit.doc.lines[1].plain().isEmpty())
        assertFalse(edit.doc.lines.any { it.kind == NoteLineKind.Body })
        assertFalse(NoteMarkup.paragraphPad(edit.doc, 0).any)
        assertFalse(NoteMarkup.paragraphPad(edit.doc, 1).any)
        val prefix = NoteMarkup.prefixLength(edit.doc, 1)
        assertEquals(NoteMarkup.visual(NoteDoc(edit.doc.lines.take(1))).length + 1 + prefix, edit.cursor)
    }

    @Test
    fun noteFmt010EnterThenDeleteRemovesEmptyCheckNo32() {
        val start = docEnterCheck()
        val afterEnter = enterAtEnd(start)
        assertEquals(2, afterEnter.doc.lines.size)
        assertEquals(NoteLineKind.Check, afterEnter.doc.lines[0].kind)
        assertEquals("задача", afterEnter.doc.lines[0].plain())
        assertEquals(NoteLineKind.Check, afterEnter.doc.lines[1].kind)
        assertTrue(afterEnter.doc.lines[1].plain().isEmpty())
        assertFalse(NoteMarkup.paragraphPad(afterEnter.doc, 0).any)
        assertFalse(NoteMarkup.paragraphPad(afterEnter.doc, 1).any)
        val afterDelete = backspaceAtEnd(afterEnter.doc)
        assertNoLeftoverBody(afterDelete.doc, "задача", NoteLineKind.Check)
        assertEquals(NoteMarkup.caretAtLineEnd(afterDelete.doc, 0), afterDelete.cursor)
        imeDeletesOfEmptyItem(afterEnter.doc).forEach { incoming ->
            val edit = NoteMarkup.edit(
                afterEnter.doc,
                afterEnter.cursor,
                afterEnter.cursor,
                incoming,
                null,
            )
            assertNoLeftoverBody(edit.doc, "задача", NoteLineKind.Check)
        }
    }

    @Test
    fun noteFmt011EnterThenDeleteRemovesEmptyNumberNo32() {
        val afterEnter = enterAtEnd(docEnterNumber())
        assertEquals(NoteLineKind.Number, afterEnter.doc.lines[1].kind)
        val afterDelete = backspaceAtEnd(afterEnter.doc)
        assertNoLeftoverBody(afterDelete.doc, "раз", NoteLineKind.Number)
        imeDeletesOfEmptyItem(afterEnter.doc).forEach { incoming ->
            val edit = NoteMarkup.edit(afterEnter.doc, afterEnter.cursor, afterEnter.cursor, incoming, null)
            assertNoLeftoverBody(edit.doc, "раз", NoteLineKind.Number)
        }
    }

    @Test
    fun noteFmt012NonEmptyItemBackspaceDeletesLetter() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("хлеб")))))
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, visual.length, visual.length, visual.dropLast(1), null)
        assertEquals(1, edit.doc.lines.size)
        assertEquals(NoteLineKind.Check, edit.doc.lines.single().kind)
        assertTrue(edit.doc.lines.single().checked)
        assertEquals("хле", edit.doc.lines.single().plain())
        assertFalse(NoteMarkup.paragraphPad(edit.doc, 0).any)
        assertNotNull(NoteMarkup.listParagraphSpec(edit.doc, 0))
    }

    @Test
    fun noteFmt017WrappingBodyKeeps24WhenCheckJoins() {
        val wrap = "Проверяем работу разных форматов стилей в заметке"
        val start = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun(wrap))),
                NoteLine(runs = listOf(NoteRun("вторая строка станет чекбоксом"))),
            ),
        )
        start.lines.indices.forEach { index ->
            assertFalse(NoteMarkup.paragraphPad(start, index).any)
            assertNull(NoteMarkup.paragraphChromeRange(start, index))
            assertNull(NoteMarkup.junctionBreakRange(start, index))
        }
        val at = NoteMarkup.caretAtLineEnd(start, 1)
        val (converted, _) = NoteMarkup.cycleCheck(start, at, at)
        assertEquals(NoteLineKind.Body, converted.lines[0].kind)
        assertEquals(wrap, converted.lines[0].plain())
        assertEquals(NoteLineKind.Check, converted.lines[1].kind)
        assertTrue(NoteMarkup.paragraphPad(converted, 0).extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(converted, 0)))
        assertNull(NoteMarkup.paragraphChromeRange(converted, 0))
        assertEquals(8, NoteMarkup.junctionGapSp(converted, 0))
        val join = NoteMarkup.junctionBreakRange(converted, 0)
        assertNotNull(join)
        assertEquals('\n', NoteMarkup.visual(converted)[join!!.first])
        assertFalse(NoteMarkup.paragraphPad(converted, 1).any)
        assertNotNull(NoteMarkup.paragraphChromeRange(converted, 1))
        assertNull(NoteMarkup.junctionBreakRange(converted, 1))
    }

    @Test
    fun noteFmt016EnterDeleteThenTypeStaysOnPreviousItem() {
        // Enter → пустой пункт → Delete снимает его → печать идёт в предыдущий пункт.
        // Стык 32 только к Body ниже, между пунктами 32 не вспыхивает.
        val two = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("точно"))),
                NoteLine(runs = listOf(NoteRun("понятно"))),
            ),
        )
        val at = NoteMarkup.caretAtLineEnd(two, 0)
        val visual = NoteMarkup.visual(two)
        val entered = NoteMarkup.edit(two, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
        assertEquals(3, entered.doc.lines.size)
        assertEquals(NoteLineKind.Check, entered.doc.lines[0].kind)
        assertEquals(NoteLineKind.Check, entered.doc.lines[1].kind)
        assertTrue(entered.doc.lines[1].plain().isEmpty())
        assertEquals(NoteLineKind.Body, entered.doc.lines[2].kind)
        assertFalse(NoteMarkup.paragraphPad(entered.doc, 0).any)
        assertFalse(NoteMarkup.paragraphPad(entered.doc, 1).any)
        assertTrue(NoteMarkup.paragraphPad(entered.doc, 2).extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(entered.doc, 2)))
        val visEntered = NoteMarkup.visual(entered.doc)
        val beforeCaret = visEntered.substring(0, entered.cursor)
        val afterCaret = visEntered.substring(entered.cursor)
        val deleted = NoteMarkup.edit(
            entered.doc,
            entered.cursor,
            entered.cursor,
            beforeCaret.dropLast(1) + afterCaret,
            null,
        )
        assertEquals(2, deleted.doc.lines.size)
        assertEquals("точно", deleted.doc.lines[0].plain())
        assertEquals(NoteLineKind.Check, deleted.doc.lines[0].kind)
        assertEquals("понятно", deleted.doc.lines[1].plain())
        assertEquals(NoteLineKind.Body, deleted.doc.lines[1].kind)
        assertFalse(NoteMarkup.paragraphPad(deleted.doc, 0).any)
        assertTrue(NoteMarkup.paragraphPad(deleted.doc, 1).extraAbove)
        val vis = NoteMarkup.visual(deleted.doc)
        val typed = NoteMarkup.edit(
            deleted.doc,
            deleted.cursor,
            deleted.cursor,
            vis.substring(0, deleted.cursor) + "Ф" + vis.substring(deleted.cursor),
            null,
        )
        assertEquals("точноФ", typed.doc.lines[0].plain())
        assertEquals(NoteLineKind.Check, typed.doc.lines[0].kind)
        assertEquals("понятно", typed.doc.lines[1].plain())
        assertEquals(NoteLineKind.Body, typed.doc.lines[1].kind)
        assertFalse(NoteMarkup.paragraphPad(typed.doc, 0).any)
        assertTrue(NoteMarkup.paragraphPad(typed.doc, 1).extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(typed.doc, 1)))
        assertFalse(typed.doc.lines.any { it.kind == NoteLineKind.Body && it.plain() == "Ф" })
    }

    /**
     * Superseded in MindSpace on 2026-12-06 (list split fix): one blank markdown line
     * between blocks is kept as an empty Body so two lists separated by a blank line
     * survive serialize→parse. Spacing must still come from list junctions, not blanks.
     */
    @Test
    fun noteFmt023MarkdownBlankLinesKeepOneEmptyBodyWithoutExtraPad() {
        val md = "## Заголовок\n\nАбзац.\n\n- пункт\n- ещё\n\n1. номер\n\nХвост"
        val doc = (NoteMarkup.parse(md).blocks.single() as NoteBlock.Text).doc
        val content = doc.lines.withIndex().filter { !(it.value.kind == NoteLineKind.Body && it.value.plain().isEmpty()) }
        assertEquals(
            listOf(
                NoteLineKind.Heading2,
                NoteLineKind.Body,
                NoteLineKind.Bullet,
                NoteLineKind.Bullet,
                NoteLineKind.Number,
                NoteLineKind.Body,
            ),
            content.map { it.value.kind },
        )
        assertEquals(md, NoteMarkup.serialize(NoteMarkup.parse(md)).trim())
        content.filter { NoteMarkup.isListKind(it.value.kind) }.forEach {
            assertFalse(NoteMarkup.paragraphPad(doc, it.index).any)
        }
        val tail = NoteMarkup.paragraphPad(doc, content.last().index)
        assertTrue(tail.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(tail))
        val heading = NoteMarkup.paragraphPad(doc, 0)
        assertFalse(heading.any)
        assertEquals(24, NoteMarkup.paragraphPadHeightSp(heading))
    }

    @Test
    fun noteFmt024BlankBodyDoesNotEatListJunction() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача"))),
                NoteLine(),
                NoteLine(runs = listOf(NoteRun("после списка"))),
            ),
        )
        assertFalse(NoteMarkup.paragraphPad(doc, 0).any)
        assertFalse(NoteMarkup.paragraphPad(doc, 1).any)
        val body = NoteMarkup.paragraphPad(doc, 2)
        assertTrue(body.extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(body))
    }

    @Test
    fun noteFmt014EnterDeleteRestoresPadOfSingleItem() {
        val start = docEnterCheck()
        val pad0 = NoteMarkup.paragraphPad(start, 0)
        val after = backspaceAtEnd(enterAtEnd(start).doc)
        assertEquals(start.lines.size, after.doc.lines.size)
        assertEquals(start.lines[0].kind, after.doc.lines[0].kind)
        assertEquals(start.lines[0].plain(), after.doc.lines[0].plain())
        assertEquals(pad0, NoteMarkup.paragraphPad(after.doc, 0))
        assertFalse(after.doc.lines.any { it.kind == NoteLineKind.Body })
        val checked = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("готово")))))
        val afterChecked = backspaceAtEnd(enterAtEnd(checked).doc)
        assertEquals("готово", afterChecked.doc.lines.single().plain())
        assertTrue(afterChecked.doc.lines.single().checked)
        assertFalse(NoteMarkup.paragraphPad(afterChecked.doc, 0).any)
    }

    private fun assertNoLeftoverBody(doc: NoteDoc, text: String, kind: NoteLineKind) {
        assertEquals(1, doc.lines.size)
        assertEquals(kind, doc.lines.single().kind)
        assertEquals(text, doc.lines.single().plain())
        assertFalse(doc.lines.any { it.kind == NoteLineKind.Body })
        assertFalse(NoteMarkup.paragraphPad(doc, 0).any)
        assertEquals(24, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(doc, 0)))
    }

    /** Как IME может прислать Backspace по пустому пункту. */
    private fun imeDeletesOfEmptyItem(doc: NoteDoc): List<String> {
        val first = NoteMarkup.visual(NoteDoc(listOf(doc.lines[0])))
        val full = NoteMarkup.visual(doc)
        return listOf(
            full.dropLast(1),
            first,
            "$first\n",
            "$first\n\n",
            first + "\u2029",
            first + "\u2028",
            first + "\n ",
        )
    }

    private fun enterAtEnd(doc: NoteDoc): NoteEdit {
        val visual = NoteMarkup.visual(doc)
        return NoteMarkup.edit(doc, visual.length, visual.length, "$visual\n", null)
    }

    private fun backspaceAtEnd(doc: NoteDoc): NoteEdit {
        val visual = NoteMarkup.visual(doc)
        return NoteMarkup.edit(doc, visual.length, visual.length, visual.dropLast(1), null)
    }

    private fun docBody() = NoteDoc(
        listOf(
            NoteLine(runs = listOf(NoteRun("первая строка тела"))),
            NoteLine(runs = listOf(NoteRun("вторая строка тела"))),
            NoteLine(runs = listOf(NoteRun("третья строка тела"))),
        ),
    )

    private fun docStart() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("первый пункт"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("второй пункт"))),
            NoteLine(runs = listOf(NoteRun("абзац после"))),
        ),
    )

    private fun docEnd() = NoteDoc(
        listOf(
            NoteLine(runs = listOf(NoteRun("абзац до"))),
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("один"))),
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("два"))),
        ),
    )

    private fun docSplit() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("блок A"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("блок A"))),
            NoteLine(runs = listOf(NoteRun("разделитель"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("блок B"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("блок B"))),
        ),
    )

    private fun docMixed() = NoteDoc(
        listOf(
            NoteLine(runs = listOf(NoteRun("абзац"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("маркер"))),
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("номер"))),
            NoteLine(runs = listOf(NoteRun("абзац"))),
        ),
    )

    private fun docH2() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Heading2, runs = listOf(NoteRun("Заголовок раздела"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("пункт"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("пункт"))),
            NoteLine(NoteLineKind.Heading3, runs = listOf(NoteRun("Подзаголовок"))),
        ),
    )

    private fun docH3() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Heading3, runs = listOf(NoteRun("Подзаголовок"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("пункт"))),
            NoteLine(runs = listOf(NoteRun("после"))),
        ),
    )

    private fun docMono() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Mono, runs = listOf(NoteRun("const a = 1"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пояснение"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("ещё"))),
            NoteLine(NoteLineKind.Mono, runs = listOf(NoteRun("const b = 2"))),
        ),
    )

    private fun docEnterCheck() =
        NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача")))))

    private fun docEnterNumber() =
        NoteDoc(listOf(NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("раз")))))
}
