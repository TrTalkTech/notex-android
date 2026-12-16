package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import app.notex.notes.plain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteAnnotatedTypingStabilityTest {
    private val textSp = 17
    private val collapsed = noteListItemBreakParagraphStyle().lineHeight
    private val junction = noteLineHeight(textSp, NoteMarkup.LIST_JUNCTION_GAP_SP)

    private fun line(kind: NoteLineKind, text: String, checked: Boolean = false) =
        NoteLine(kind, checked, if (text.isEmpty()) emptyList() else listOf(NoteRun(text)))

    private fun doc(vararg lines: NoteLine) = NoteDoc(lines.toList())

    private fun existing(kind: NoteLineKind) = doc(
        line(kind, "пункт альфа"),
        line(kind, "длинный средний пункт для переноса набора"),
        line(kind, "пункт гамма"),
    )

    private fun enterDoc(kind: NoteLineKind) = doc(line(kind, "альфа"))

    private fun emptyTail(kind: NoteLineKind) = doc(line(kind, "альфа"), line(kind, ""))

    private fun middleMixed() = doc(
        line(NoteLineKind.Number, "один"),
        line(NoteLineKind.Bullet, "длинный средний пункт для переноса набора"),
        line(NoteLineKind.Check, "три"),
    )

    private fun junctionDoc(kind: NoteLineKind) = doc(
        line(NoteLineKind.Body, "до"),
        line(kind, "пункт один"),
        line(kind, "пункт два"),
        line(kind, "пункт три"),
        line(NoteLineKind.Body, "после"),
    )

    private fun covering(styled: AnnotatedString, offset: Int) =
        styled.paragraphStyles.firstOrNull { offset in it.start until it.end }

    private fun assertItemChrome(doc: NoteDoc, styled: AnnotatedString, index: Int) {
        assertTrue(NoteMarkup.isListKind(doc.lines[index].kind))
        assertFalse(NoteMarkup.paragraphPad(doc, index).any)
        val spec = NoteMarkup.listParagraphSpec(doc, index)
        assertNotNull("spec $index", spec)
        val chrome = NoteMarkup.paragraphChromeRange(doc, index)
        assertNotNull("chrome $index", chrome)
        val itemBreak = NoteMarkup.listItemBreakRange(doc, index)
        if (itemBreak != null) {
            assertEquals(itemBreak.first, chrome!!.last + 1)
        }
        val range = covering(styled, chrome!!.first)
        assertNotNull("paragraph $index", range)
        val style = range!!.item
        assertEquals(noteLineHeight(textSp, NoteMarkup.LIST_LINE_HEIGHT_SP), style.lineHeight)
        assertEquals(LineHeightStyle.Trim.Both, style.lineHeightStyle?.trim)
        assertEquals(0, style.textIndent?.firstLine?.value?.toInt() ?: 0)
        assertEquals(spec!!.restLineEm.toFloat(), style.textIndent?.restLine?.value)
    }

    private fun assertItemBreak(doc: NoteDoc, styled: AnnotatedString, index: Int) {
        val itemBreak = NoteMarkup.listItemBreakRange(doc, index)
        assertNotNull("break $index", itemBreak)
        assertNull(NoteMarkup.junctionBreakRange(doc, index))
        assertEquals(0, NoteMarkup.junctionGapSp(doc, index))
        val visual = NoteMarkup.visual(doc)
        assertEquals('\n', visual[itemBreak!!.first])
        val range = covering(styled, itemBreak.first)
        assertNotNull("break style $index", range)
        assertEquals(collapsed, range!!.item.lineHeight)
        assertTrue(range.item.lineHeight != junction)
        assertTrue(
            styled.spanStyles.any { span ->
                itemBreak.first in span.start until span.end && span.item.fontSize == 0.sp
            },
        )
    }

    private fun appendLetter(doc: NoteDoc, index: Int, ch: Char): NoteDoc {
        val visual = NoteMarkup.visual(doc)
        val at = NoteMarkup.caretAtLineEnd(doc, index)
        val nextText = visual.substring(0, at) + ch + visual.substring(at)
        return NoteMarkup.edit(doc, at, at, nextText, null).doc
    }

    private fun composingPaint(doc: NoteDoc, nextText: String, insertAt: Int): TextFieldValue {
        val styled = noteAnnotated(doc, textSp)
        val next = TextFieldValue(
            nextText,
            TextRange(insertAt + 1),
            TextRange(insertAt, insertAt + 1),
        )
        return NoteFieldEcho.carryChrome(TextFieldValue(styled, TextRange(insertAt)), next)
    }

    private fun assertFrame(doc: NoteDoc, item: Int, breaks: IntRange) {
        val styled = noteAnnotated(doc, textSp)
        assertItemChrome(doc, styled, item)
        breaks.forEach { index -> assertItemBreak(doc, styled, index) }
    }

    @Test
    fun listJump001ExistingListItemsKeepParagraphChromePerGlyph() {
        listOf(NoteLineKind.Number, NoteLineKind.Bullet, NoteLineKind.Check).forEach { kind ->
            var current = existing(kind)
            val mid = 1
            repeat(12) { step ->
                val visual = NoteMarkup.visual(current)
                val at = NoteMarkup.caretAtLineEnd(current, mid)
                val grown = visual.substring(0, at) + 'а' + visual.substring(at)
                val painted = composingPaint(current, grown, at)
                assertEquals("letter $step composition", TextRange(at, at + 1), painted.composition)
                assertTrue("letter $step chrome", painted.annotatedString.paragraphStyles.isNotEmpty())
                val edited = NoteMarkup.edit(current, at, at, grown, null)
                current = edited.doc
                val styled = noteAnnotated(current, textSp)
                val applied = NoteFieldEcho.afterEdit(
                    TextFieldValue(grown, TextRange(grown.length), TextRange(at, grown.length)),
                    NoteMarkup.visual(current),
                    styled,
                    edited.cursor,
                )
                assertEquals(kind, current.lines[mid].kind)
                assertFalse(current.lines.any { it.kind == NoteLineKind.Body })
                assertFrame(current, mid, 0..1)
                assertTrue(applied.annotatedString.paragraphStyles.isNotEmpty())
                assertEquals(
                    NoteMarkup.prefixLength(existing(kind), mid),
                    NoteMarkup.prefixLength(current, mid),
                )
            }
        }
    }

    @Test
    fun listJump002EnterCreatesListBreakAndEmptyItemChromeAtomically() {
        listOf(NoteLineKind.Number, NoteLineKind.Bullet, NoteLineKind.Check).forEach { kind ->
            val start = enterDoc(kind)
            val visual = NoteMarkup.visual(start)
            val edited = NoteMarkup.edit(start, visual.length, visual.length, visual + "\n", null)
            val next = edited.doc
            val styled = noteAnnotated(next, textSp)
            assertEquals(2, next.lines.size)
            assertEquals(kind, next.lines[0].kind)
            assertEquals(kind, next.lines[1].kind)
            assertTrue(next.lines[1].plain().isEmpty())
            if (kind == NoteLineKind.Check) assertFalse(next.lines[1].checked)
            assertItemChrome(next, styled, 0)
            assertItemChrome(next, styled, 1)
            assertItemBreak(next, styled, 0)
            assertNull(NoteMarkup.junctionBreakRange(next, 0))
            assertFalse(next.lines.any { it.kind == NoteLineKind.Body })
        }
    }

    @Test
    fun listJump003FirstGlyphKeepsEmptyItemListChrome() {
        listOf(NoteLineKind.Number, NoteLineKind.Bullet, NoteLineKind.Check).forEach { kind ->
            var current = emptyTail(kind)
            val empty = 1
            val styled0 = noteAnnotated(current, textSp)
            assertItemChrome(current, styled0, empty)
            assertItemBreak(current, styled0, 0)
            repeat(6) { step ->
                current = appendLetter(current, empty, 'б')
                val styled = noteAnnotated(current, textSp)
                assertEquals("glyph $step", kind, current.lines[empty].kind)
                assertFalse(current.lines.any { it.kind == NoteLineKind.Body })
                assertItemChrome(current, styled, empty)
                assertItemBreak(current, styled, 0)
                if (kind == NoteLineKind.Check) assertFalse(current.lines[empty].checked)
            }
        }
    }

    @Test
    fun listJump004MiddleItemTypingDoesNotPulseNeighborJunctions() {
        var current = middleMixed()
        val mid = 1
        val visual0 = NoteMarkup.visual(current)
        val prefix = NoteMarkup.prefixLength(current, mid)
        val range = NoteMarkup.lineRange(current, mid)
        val at = range.start + prefix + 3
        repeat(10) {
            val visual = NoteMarkup.visual(current)
            val nextText = visual.substring(0, at) + 'ж' + visual.substring(at)
            current = NoteMarkup.edit(current, at, at, nextText, null).doc
            val styled = noteAnnotated(current, textSp)
            assertEquals(NoteLineKind.Number, current.lines[0].kind)
            assertEquals(NoteLineKind.Bullet, current.lines[1].kind)
            assertEquals(NoteLineKind.Check, current.lines[2].kind)
            assertItemBreak(current, styled, 0)
            assertItemBreak(current, styled, 1)
            assertItemChrome(current, styled, mid)
            assertFalse(NoteMarkup.paragraphPad(current, 0).any)
            assertFalse(NoteMarkup.paragraphPad(current, 2).any)
            assertTrue(styled.paragraphStyles.none { it.item.lineHeight == junction })
        }
        assertTrue(NoteMarkup.visual(current).length > visual0.length)
    }

    @Test
    fun listJump005TypingKeepsJunctionsOnBodyEdges() {
        listOf(NoteLineKind.Number, NoteLineKind.Bullet, NoteLineKind.Check).forEach { kind ->
            var current = junctionDoc(kind)
            val item = 2
            repeat(10) {
                current = appendLetter(current, item, 'к')
                val styled = noteAnnotated(current, textSp)
                assertEquals(8, NoteMarkup.junctionGapSp(current, 0))
                assertNotNull(NoteMarkup.junctionBreakRange(current, 0))
                assertEquals(8, NoteMarkup.junctionGapSp(current, 3))
                assertNotNull(NoteMarkup.junctionBreakRange(current, 3))
                assertTrue(NoteMarkup.paragraphPad(current, 0).extraBelow)
                assertTrue(NoteMarkup.paragraphPad(current, 4).extraAbove)
                assertItemBreak(current, styled, 1)
                assertItemBreak(current, styled, 2)
                assertItemChrome(current, styled, item)
                val gaps = styled.paragraphStyles.filter { it.item.lineHeight == junction }
                assertEquals(2, gaps.size)
            }
        }
    }

    @Test
    fun listJump006EnterEmptyFirstGlyphFrameSequenceStaysList() {
        listOf(NoteLineKind.Number, NoteLineKind.Bullet, NoteLineKind.Check).forEach { kind ->
            val start = enterDoc(kind)
            val visual = NoteMarkup.visual(start)
            val afterEnter = NoteMarkup.edit(start, visual.length, visual.length, visual + "\n", null).doc
            val enterStyled = noteAnnotated(afterEnter, textSp)
            assertEquals(kind, afterEnter.lines[1].kind)
            assertItemChrome(afterEnter, enterStyled, 1)
            assertItemBreak(afterEnter, enterStyled, 0)
            val painted = composingPaint(
                afterEnter,
                NoteMarkup.visual(afterEnter) + "я",
                NoteMarkup.caretAtLineEnd(afterEnter, 1),
            )
            assertTrue(painted.annotatedString.paragraphStyles.isNotEmpty())
            val afterGlyph = appendLetter(afterEnter, 1, 'я')
            val glyphStyled = noteAnnotated(afterGlyph, textSp)
            assertEquals(kind, afterGlyph.lines[1].kind)
            assertFalse(afterGlyph.lines.any { it.kind == NoteLineKind.Body })
            assertItemChrome(afterGlyph, glyphStyled, 1)
            assertItemBreak(afterGlyph, glyphStyled, 0)
            assertTrue(glyphStyled.paragraphStyles.none { it.item.lineHeight == junction })
        }
    }
}
