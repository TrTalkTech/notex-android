package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import app.notex.notes.NoteBlock
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteAnnotatedSpacingTest {
    private val textSp = 17

    private fun numbers() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("строка альфа"))),
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("строка бета"))),
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("строка гамма"))),
        ),
    )

    private fun bullets() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("маркер один"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("маркер два"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("маркер три"))),
        ),
    )

    private fun checks() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача один"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача два"))),
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача три"))),
        ),
    )

    private fun junctionDoc() = NoteDoc(
        listOf(NoteLine(runs = listOf(NoteRun("абзац до списка")))) +
            numbers().lines +
            listOf(NoteLine(runs = listOf(NoteRun("абзац после списка")))),
    )

    private fun paragraphCovering(styled: AnnotatedString, offset: Int) =
        styled.paragraphStyles.firstOrNull { offset in it.start until it.end }

    private fun assertListItemChrome(doc: NoteDoc, styled: AnnotatedString, index: Int) {
        val spec = NoteMarkup.listParagraphSpec(doc, index)
        assertNotNull("пункт $index", spec)
        assertFalse(spec!!.ownLineHeight)
        val chrome = NoteMarkup.paragraphChromeRange(doc, index)
        assertNotNull(chrome)
        val range = paragraphCovering(styled, chrome!!.first)
        assertNotNull("style at $index", range)
        val style = range!!.item
        assertEquals(noteLineHeight(textSp, NoteMarkup.LIST_LINE_HEIGHT_SP), style.lineHeight)
        assertEquals(LineHeightStyle.Trim.Both, style.lineHeightStyle?.trim)
        assertEquals(spec.firstLineEm.em, style.textIndent?.firstLine)
        assertEquals(spec.restLineEm.em, style.textIndent?.restLine)
        assertTrue(style.lineHeight.value < noteLineHeight(textSp, 32).value)
    }

    @Test
    fun listChrome007ListItemsCarryLineHeight24TrimBoth() {
        val doc = numbers()
        val styled = noteAnnotated(doc, textSp)
        doc.lines.indices.forEach { index ->
            assertListItemChrome(doc, styled, index)
        }
    }

    @Test
    fun listChrome008NoJunctionBetweenAdjacentListItems() {
        val doc = numbers()
        val styled = noteAnnotated(doc, textSp)
        val gap = noteLineHeight(textSp, NoteMarkup.LIST_JUNCTION_GAP_SP)
        val collapsed = noteListItemBreakParagraphStyle().lineHeight
        listOf(0, 1).forEach { index ->
            assertNull(NoteMarkup.junctionBreakRange(doc, index))
            assertEquals(0, NoteMarkup.junctionGapSp(doc, index))
            val itemBreak = NoteMarkup.listItemBreakRange(doc, index)
            assertNotNull(itemBreak)
            val visual = NoteMarkup.visual(doc)
            assertEquals('\n', visual[itemBreak!!.first])
            val covering = paragraphCovering(styled, itemBreak.first)
            assertNotNull(covering)
            assertEquals(collapsed, covering!!.item.lineHeight)
            assertTrue(covering.item.lineHeight != gap)
            val chrome = NoteMarkup.paragraphChromeRange(doc, index)
            assertNotNull(chrome)
            assertEquals(itemBreak.first, chrome!!.last + 1)
        }
        assertTrue(styled.paragraphStyles.none { it.item.lineHeight == gap })
    }

    @Test
    fun listChrome009ParseTightNumberedListNoBodyBetween() {
        val page = NoteMarkup.parse("1. строка альфа\n2. строка бета\n3. строка гамма")
        val doc = (page.blocks.single() as NoteBlock.Text).doc
        assertEquals(3, doc.lines.size)
        doc.lines.forEach { line ->
            assertEquals(NoteLineKind.Number, line.kind)
        }
        val styled = noteAnnotated(doc, textSp)
        doc.lines.indices.forEach { index ->
            assertListItemChrome(doc, styled, index)
        }
    }

    @Test
    fun listChrome010BulletAndCheckSameListItemParagraphContract() {
        listOf(bullets(), checks()).forEach { doc ->
            val styled = noteAnnotated(doc, textSp)
            doc.lines.indices.forEach { index ->
                assertListItemChrome(doc, styled, index)
            }
            assertNull(NoteMarkup.junctionBreakRange(doc, 0))
            assertEquals(0, NoteMarkup.junctionGapSp(doc, 0))
            assertNull(NoteMarkup.junctionBreakRange(doc, 1))
            assertEquals(0, NoteMarkup.junctionGapSp(doc, 1))
        }
    }

    @Test
    fun listChrome011JunctionOnBodyEdgesListItemsStay24() {
        val doc = junctionDoc()
        val styled = noteAnnotated(doc, textSp)
        assertEquals(8, NoteMarkup.junctionGapSp(doc, 0))
        assertNotNull(NoteMarkup.junctionBreakRange(doc, 0))
        assertNull(NoteMarkup.paragraphChromeRange(doc, 0))
        assertEquals(8, NoteMarkup.junctionGapSp(doc, 3))
        assertNotNull(NoteMarkup.junctionBreakRange(doc, 3))
        assertTrue(NoteMarkup.paragraphPad(doc, 4).extraAbove)
        assertNull(NoteMarkup.paragraphChromeRange(doc, 4))
        listOf(1, 2, 3).forEach { index ->
            assertListItemChrome(doc, styled, index)
            if (index < 3) {
                assertNull(NoteMarkup.junctionBreakRange(doc, index))
                assertEquals(0, NoteMarkup.junctionGapSp(doc, index))
            }
        }
        val gap = noteLineHeight(textSp, NoteMarkup.LIST_JUNCTION_GAP_SP)
        val junctions = styled.paragraphStyles.filter { it.item.lineHeight == gap }
        assertEquals(2, junctions.size)
        junctions.forEach { range ->
            assertEquals(LineHeightStyle.Trim.None, range.item.lineHeightStyle?.trim)
        }
    }

    @Test
    fun listChrome012NoteParagraphStyleIncludesLineHeightAndTrim() {
        val indent = TextIndent(firstLine = 0.em, restLine = 3.em)
        val style = noteParagraphStyle(indent, textSp)
        assertEquals(noteLineHeight(textSp, NoteMarkup.LIST_LINE_HEIGHT_SP), style.lineHeight)
        assertEquals(LineHeightStyle.Trim.Both, style.lineHeightStyle?.trim)
        assertEquals(indent, style.textIndent)
        val br = noteListItemBreakParagraphStyle()
        assertEquals(0f, br.lineHeight.value)
        assertEquals(LineHeightStyle.Trim.Both, br.lineHeightStyle?.trim)
    }
}
