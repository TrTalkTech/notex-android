package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMark
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import app.notex.notes.NoteStyle
import app.notex.notes.plain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteFormatTypingTest {
    private fun line(
        kind: NoteLineKind,
        text: String,
        indent: Int = 0,
        checked: Boolean = false,
        bold: Boolean = false,
    ) = NoteLine(kind, checked, listOf(NoteRun(text, NoteStyle(bold = bold))), indent)

    private fun doc(vararg lines: NoteLine) = NoteDoc(lines.toList())

    private fun open(height: Int): NoteImeState {
        var state = NoteImeState()
        state = NoteImeSession.reduce(state, height, height, visible = true)
        state = NoteImeSession.reduce(state, height, height, visible = true)
        return state
    }

    private fun compose(visual: String): TextFieldValue {
        val start = (visual.length - 4).coerceAtLeast(0)
        return TextFieldValue(visual, TextRange(visual.length), TextRange(start, visual.length))
    }

    private fun typeLetters(start: NoteDoc, count: Int = 12): NoteDoc {
        var current = start
        var visual = NoteMarkup.visual(current)
        var field = compose(visual)
        val opened = open(1189)
        repeat(count) { step ->
            val nextText = visual + 'а'
            val next = TextFieldValue(
                nextText,
                TextRange(nextText.length),
                TextRange(visual.length, nextText.length),
            )
            val edited = NoteMarkup.edit(current, visual.length, visual.length, nextText, null)
            val rendered = NoteMarkup.visual(edited.doc)
            assertEquals("letter $step rendered matches IME", nextText, rendered)
            val applied = NoteFieldEcho.afterEdit(next, rendered, AnnotatedString(rendered), edited.cursor)
            assertEquals("letter $step composition", next.composition, applied.composition)
            val bound = NoteFieldEcho.bindDocument(
                applied,
                rendered,
                AnnotatedString(rendered),
                applied.selection,
                forceChrome = false,
            )
            assertEquals("letter $step bind composition", applied.composition, bound.composition)
            assertEquals(rendered, bound.text)
            assertEquals(1189, NoteImeSession.reduce(opened, 0, 0, visible = true).reservePx)
            assertEquals(0, NoteImeSession.scrollDelta(560, 584, 230, 630, 16))
            current = edited.doc
            visual = rendered
            field = bound
        }
        assertTrue(field.composition != null)
        return current
    }

    private fun convertThenType(
        body: NoteDoc,
        convert: (NoteDoc, Int) -> Pair<NoteDoc, Int>,
        expectKind: NoteLineKind,
        expectPrefix: Boolean,
        indent: Int? = null,
    ): NoteDoc {
        val visual0 = NoteMarkup.visual(body)
        val field = compose(visual0)
        val (converted, caret) = convert(body, visual0.length)
        val visual = NoteMarkup.visual(converted)
        val forced = NoteFieldEcho.bindDocument(
            field,
            visual,
            AnnotatedString(visual),
            TextRange(caret),
            forceChrome = true,
        )
        if (visual != visual0) {
            assertEquals(null, forced.composition)
            assertEquals(visual, forced.text)
        }
        assertEquals(expectKind, converted.lines[0].kind)
        if (indent != null) assertEquals(indent, converted.lines[0].indent)
        if (expectPrefix) {
            assertTrue(NoteMarkup.prefixLength(converted, 0) > 0)
            assertTrue(visual.startsWith(NoteMarkup.LIST_INSET))
        } else {
            assertEquals(0, NoteMarkup.prefixLength(converted, 0))
        }
        val typed = typeLetters(converted)
        assertEquals(expectKind, typed.lines[0].kind)
        return typed
    }

    private fun enterThenType(start: NoteDoc, newKind: NoteLineKind): NoteDoc {
        val visual = NoteMarkup.visual(start)
        val edited = NoteMarkup.edit(start, visual.length, visual.length, visual + "\n", null)
        assertEquals(2, edited.doc.lines.size)
        assertEquals(start.lines[0].kind, edited.doc.lines[0].kind)
        assertEquals(newKind, edited.doc.lines[1].kind)
        val typed = typeLetters(edited.doc)
        assertEquals(newKind, typed.lines[1].kind)
        return typed
    }

    @Test
    fun typeFmt001BulletTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Bullet, "пункт списка"))
        assertNotNull(NoteMarkup.listParagraphSpec(start, 0))
        assertFalse(NoteMarkup.paragraphPad(start, 0).any)
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Bullet, typed.lines[0].kind)
        assertEquals(NoteMarkup.prefixLength(start, 0), NoteMarkup.prefixLength(typed, 0))
    }

    @Test
    fun typeFmt002NumberTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Number, "раз"))
        assertEquals("1.", NoteMarkup.listLabel(start, 0))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Number, typed.lines[0].kind)
        assertEquals("1.", NoteMarkup.listLabel(typed, 0))
        assertFalse(typed.lines[0].plain().startsWith("1."))
    }

    @Test
    fun typeFmt003QuoteTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Quote, "цитата строки"))
        assertEquals(0, NoteMarkup.prefixLength(start, 0))
        assertTrue(NoteMarkup.needsParagraphChrome(start, 0))
        assertEquals(0, NoteMarkup.listHangEm(start, 0))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Quote, typed.lines[0].kind)
        assertFalse(NoteMarkup.paragraphPad(typed, 0).any)
    }

    @Test
    fun typeFmt004Heading2TypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Heading2, "Заголовок набора"))
        assertFalse(NoteMarkup.needsParagraphChrome(start, 0))
        assertNull(NoteMarkup.paragraphChromeRange(start, 0))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Heading2, typed.lines[0].kind)
    }

    @Test
    fun typeFmt005Heading3TypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Heading3, "Подзаголовок набора"))
        assertFalse(NoteMarkup.needsParagraphChrome(start, 0))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Heading3, typed.lines[0].kind)
    }

    @Test
    fun typeFmt006MonoTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Mono, "const x = 1"))
        assertEquals(0, NoteMarkup.listHangEm(start, 0))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Mono, typed.lines[0].kind)
    }

    @Test
    fun typeFmt007IndentedBodyTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Body, "абзац с отступом", indent = 1))
        assertEquals(0, NoteMarkup.prefixLength(start, 0))
        assertTrue(NoteMarkup.needsParagraphChrome(start, 0))
        assertNull(NoteMarkup.listParagraphSpec(start, 0))
        val typed = typeLetters(start)
        assertEquals(1, typed.lines[0].indent)
        assertEquals(NoteLineKind.Body, typed.lines[0].kind)
    }

    @Test
    fun typeFmt008BoldTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Body, "жирный фрагмент", bold = true))
        assertFalse(NoteMarkup.needsParagraphChrome(start, 0))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Body, typed.lines[0].kind)
        assertTrue(typed.lines[0].runs.any { it.style.bold })
    }

    @Test
    fun typeFmt011BulletSameLineConvertThenComposition() {
        convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.toggleList(d, at, at, NoteLineKind.Bullet) },
            NoteLineKind.Bullet,
            expectPrefix = true,
        )
    }

    @Test
    fun typeFmt012NumberSameLineConvertThenComposition() {
        convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.toggleList(d, at, at, NoteLineKind.Number) },
            NoteLineKind.Number,
            expectPrefix = true,
        )
    }

    @Test
    fun typeFmt013QuoteSameLineConvertThenComposition() {
        convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.setParagraphKind(d, at, at, NoteLineKind.Quote) },
            NoteLineKind.Quote,
            expectPrefix = false,
        )
    }

    @Test
    fun typeFmt014Heading2SameLineConvertThenComposition() {
        val typed = convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.setParagraphKind(d, at, at, NoteLineKind.Heading2) },
            NoteLineKind.Heading2,
            expectPrefix = false,
        )
        assertNull(NoteMarkup.paragraphChromeRange(typed, 0))
    }

    @Test
    fun typeFmt015Heading3SameLineConvertThenComposition() {
        convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.setParagraphKind(d, at, at, NoteLineKind.Heading3) },
            NoteLineKind.Heading3,
            expectPrefix = false,
        )
    }

    @Test
    fun typeFmt016MonoSameLineConvertThenComposition() {
        convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.toggleMono(d, at, at) },
            NoteLineKind.Mono,
            expectPrefix = false,
        )
    }

    @Test
    fun typeFmt017IndentSameLineConvertThenComposition() {
        convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.changeIndent(d, at, at, 1) },
            NoteLineKind.Body,
            expectPrefix = false,
            indent = 1,
        )
    }

    @Test
    fun typeFmt018BoldSameLineConvertThenComposition() {
        val body = doc(line(NoteLineKind.Body, "абзац для набора"))
        val visual = NoteMarkup.visual(body)
        val marked = NoteMarkup.toggleMark(body, 0, visual.length, NoteMark.Bold)
        assertTrue(marked.lines[0].runs.any { it.style.bold })
        val field = compose(visual)
        val forced = NoteFieldEcho.bindDocument(
            field,
            visual,
            AnnotatedString(visual),
            TextRange(visual.length),
            forceChrome = true,
        )
        assertEquals(visual, forced.text)
        val typed = typeLetters(marked)
        assertEquals(NoteLineKind.Body, typed.lines[0].kind)
        assertFalse(NoteMarkup.needsParagraphChrome(typed, 0))
        val typingBold = typeLetters(body)
        assertEquals(NoteLineKind.Body, typingBold.lines[0].kind)
    }

    @Test
    fun typeFmt020CheckEnterThenTypingKeepsComposition() {
        val typed = enterThenType(doc(line(NoteLineKind.Check, "пункт чеклиста")), NoteLineKind.Check)
        assertFalse(NoteMarkup.paragraphPad(typed, 0).any)
        assertFalse(NoteMarkup.paragraphPad(typed, 1).any)
        assertEquals(24, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(typed, 1)))
    }

    @Test
    fun typeFmt021BulletEnterThenTypingKeepsComposition() {
        enterThenType(doc(line(NoteLineKind.Bullet, "пункт списка")), NoteLineKind.Bullet)
    }

    @Test
    fun typeFmt022NumberEnterThenTypingKeepsComposition() {
        val typed = enterThenType(doc(line(NoteLineKind.Number, "раз")), NoteLineKind.Number)
        assertEquals("2.", NoteMarkup.listLabel(typed, 1))
    }

    @Test
    fun typeFmt023QuoteEnterThenTypingKeepsComposition() {
        val typed = enterThenType(doc(line(NoteLineKind.Quote, "цитата строки")), NoteLineKind.Quote)
        assertEquals(0, NoteMarkup.prefixLength(typed, 1))
        assertTrue(NoteMarkup.needsParagraphChrome(typed, 1))
        assertFalse(NoteMarkup.isListKind(typed.lines[1].kind))
    }

    @Test
    fun typeFmt024Heading2EnterTypesOnBody() {
        enterThenType(doc(line(NoteLineKind.Heading2, "Заголовок набора")), NoteLineKind.Body)
    }

    @Test
    fun typeFmt025Heading3EnterTypesOnBody() {
        enterThenType(doc(line(NoteLineKind.Heading3, "Подзаголовок набора")), NoteLineKind.Body)
    }

    @Test
    fun typeFmt026MonoEnterTypesOnBody() {
        enterThenType(doc(line(NoteLineKind.Mono, "const x = 1")), NoteLineKind.Body)
    }

    @Test
    fun typeFmt027IndentedBodyEnterThenTyping() {
        val typed = enterThenType(doc(line(NoteLineKind.Body, "абзац с отступом", indent = 1)), NoteLineKind.Body)
        assertEquals(1, typed.lines[0].indent)
        assertEquals(1, typed.lines[1].indent)
    }

    @Test
    fun typeFmt028BoldEnterThenTyping() {
        val typed = enterThenType(doc(line(NoteLineKind.Body, "жирный фрагмент", bold = true)), NoteLineKind.Body)
        assertFalse(NoteMarkup.isListKind(typed.lines[1].kind))
        assertFalse(NoteMarkup.paragraphPad(typed, 1).any)
    }

    @Test
    fun typeFmt031BulletThenBodyTypingKeepsComposition() {
        val start = doc(
            line(NoteLineKind.Bullet, "пункт"),
            line(NoteLineKind.Body, "после"),
        )
        assertTrue(NoteMarkup.paragraphPad(start, 1).extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(start, 1)))
        val typed = typeLetters(start)
        assertEquals(NoteLineKind.Bullet, typed.lines[0].kind)
        assertEquals(NoteLineKind.Body, typed.lines[1].kind)
        assertTrue(NoteMarkup.paragraphPad(typed, 1).extraAbove)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(typed, 1)))
    }

    @Test
    fun typeFmt032NumberThenBodyTypingKeepsComposition() {
        val start = doc(
            line(NoteLineKind.Number, "раз"),
            line(NoteLineKind.Body, "после"),
        )
        val typed = typeLetters(start)
        assertEquals("1.", NoteMarkup.listLabel(typed, 0))
        assertEquals(NoteLineKind.Body, typed.lines[1].kind)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(typed, 1)))
    }

    @Test
    fun typeFmt033QuoteThenBodyTypingKeepsComposition() {
        val quote = convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.setParagraphKind(d, at, at, NoteLineKind.Quote) },
            NoteLineKind.Quote,
            expectPrefix = false,
        ).lines[0].let { doc(it.copy(runs = listOf(NoteRun("цитата")))) }
        val visual = NoteMarkup.visual(quote)
        val afterEnter = NoteMarkup.edit(quote, visual.length, visual.length, visual + "\n", null)
        assertEquals(NoteLineKind.Quote, afterEnter.doc.lines[1].kind)
        val emptyAt = NoteMarkup.visual(afterEnter.doc).length
        val toBody = NoteMarkup.edit(afterEnter.doc, emptyAt, emptyAt, NoteMarkup.visual(afterEnter.doc) + "\n", null)
        val last = toBody.doc.lines.last()
        assertEquals(NoteLineKind.Body, last.kind)
        assertFalse(NoteMarkup.isListKind(toBody.doc.lines[0].kind))
        assertFalse(NoteMarkup.paragraphPad(toBody.doc, toBody.doc.lines.lastIndex).any)
        val typed = typeLetters(toBody.doc)
        assertEquals(NoteLineKind.Quote, typed.lines[0].kind)
        assertEquals(NoteLineKind.Body, typed.lines.last().kind)
    }

    @Test
    fun typeFmt034IndentThenBodyTypingKeepsComposition() {
        val indented = convertThenType(
            doc(line(NoteLineKind.Body, "абзац для набора")),
            { d, at -> NoteMarkup.changeIndent(d, at, at, 1) },
            NoteLineKind.Body,
            expectPrefix = false,
            indent = 1,
        ).lines[0].let { doc(it.copy(runs = listOf(NoteRun("абзац")))) }
        val visual = NoteMarkup.visual(indented)
        val row = NoteMarkup.edit(indented, visual.length, visual.length, visual + "\n", null)
        assertEquals(1, row.doc.lines[1].indent)
        val emptyVis = NoteMarkup.visual(row.doc)
        val outdent = NoteMarkup.edit(row.doc, emptyVis.length, emptyVis.length, emptyVis + "\n", null)
        val last = outdent.doc.lines.last()
        assertEquals(NoteLineKind.Body, last.kind)
        val typed = typeLetters(outdent.doc)
        assertEquals(NoteLineKind.Body, typed.lines.last().kind)
    }

    @Test
    fun typeFmt035BoldThenBodyTypingKeepsComposition() {
        val start = doc(line(NoteLineKind.Body, "жирный фрагмент", bold = true))
        val visual = NoteMarkup.visual(start)
        val after = NoteMarkup.edit(start, visual.length, visual.length, visual + "\n", null)
        val typed = typeLetters(after.doc)
        assertEquals(NoteLineKind.Body, typed.lines.last().kind)
        assertFalse(NoteMarkup.isListKind(typed.lines.last().kind))
        assertFalse(NoteMarkup.paragraphPad(typed, typed.lines.lastIndex).any)
    }
}
