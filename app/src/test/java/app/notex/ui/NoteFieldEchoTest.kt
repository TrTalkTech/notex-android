package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * View and edit use the same chrome: keepChrome restores styled AnnotatedString
 * when IME echoes the same text.
 */
class NoteFieldEchoTest {
    @Test
    fun listEcho001() {
        // LIST-ECHO-001: тот же text, «пустой» annotated → возвращает styled;
        // paragraph/hang не теряются. Постановка курсора в список не должна
        // схлопывать интервалы и снимать висячий отступ переноса.
        val text = "☐  первая строка пункта продолжение того же пункта"
        val plain = AnnotatedString(text)
        val styled = buildAnnotatedString {
            append(text)
            addStyle(
                ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)),
                0,
                text.length,
            )
        }
        val next = TextFieldValue(annotatedString = plain, selection = TextRange(text.length))
        val kept = NoteFieldEcho.keepChrome(next, text, styled)
        assertEquals(text, kept.text)
        assertEquals(styled, kept.annotatedString)
        assertEquals(styled.paragraphStyles, kept.annotatedString.paragraphStyles)
        assertTrue(kept.annotatedString.paragraphStyles.isNotEmpty())
        val indent = kept.annotatedString.paragraphStyles.single().item.textIndent
        assertEquals(0.em, indent!!.firstLine)
        assertEquals(3.em, indent.restLine)
        assertNotEquals(plain, kept.annotatedString)
    }

    @Test
    fun listEcho002() {
        // LIST-ECHO-002: если next.text != visual, echo не подменяет текст.
        val visual = "☐  пункт"
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(restLine = 3.em)), 0, visual.length)
        }
        val typed = "другой текст"
        val next = TextFieldValue(text = typed, selection = TextRange(typed.length))
        val result = NoteFieldEcho.keepChrome(next, visual, styled)
        assertEquals(typed, result.text)
        assertNotEquals(visual, result.text)
        assertEquals(next.text, result.text)
        assertTrue(result.annotatedString.paragraphStyles.isEmpty())
    }

    @Test
    fun ime001AfterEditKeepsCompositionWhenVisualMatches() {
        val text = "букв"
        val next = TextFieldValue(
            text = text,
            selection = TextRange(text.length),
            composition = TextRange(0, text.length),
        )
        val kept = NoteFieldEcho.afterEdit(
            next,
            text,
            AnnotatedString(text),
            text.length,
        )
        assertEquals(next.composition, kept.composition)
        assertEquals(text, kept.text)
        assertEquals(next.selection, kept.selection)
    }

    @Test
    fun ime001AfterEditKeepsParagraphStylesWhileComposing() {
        val text = "абзац\n   пункт"
        val styled = buildAnnotatedString {
            append(text)
            addStyle(ParagraphStyle(textIndent = TextIndent(restLine = 0.em)), 0, 6)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 6, text.length)
        }
        val next = TextFieldValue(
            text = text,
            selection = TextRange(text.length),
            composition = TextRange(text.length - 4, text.length),
        )
        assertTrue(next.annotatedString.paragraphStyles.isEmpty())
        val kept = NoteFieldEcho.afterEdit(next, text, styled, text.length)
        assertEquals(next.composition, kept.composition)
        assertEquals(text, kept.text)
        assertEquals(styled.paragraphStyles, kept.annotatedString.paragraphStyles)
        val bound = NoteFieldEcho.bindDocument(
            kept.copy(annotatedString = AnnotatedString(text), composition = kept.composition),
            text,
            styled,
            TextRange(text.length),
            forceChrome = false,
        )
        assertEquals(kept.composition, bound.composition)
        assertEquals(text, bound.text)
        assertEquals(styled.paragraphStyles, bound.annotatedString.paragraphStyles)
    }

    @Test
    fun ime002AfterEditDropsCompositionWhenChromeRewrites() {
        val next = TextFieldValue(
            text = "пункт",
            selection = TextRange(5),
            composition = TextRange(0, 5),
        )
        val rendered = "☐  пункт"
        val styled = AnnotatedString(rendered)
        val rewritten = NoteFieldEcho.afterEdit(next, rendered, styled, rendered.length)
        assertEquals(null, rewritten.composition)
        assertEquals(rendered, rewritten.text)
        assertEquals(rendered.length, rewritten.selection.end)
    }

    @Test
    fun ime003AfterEditAppliesModelCursorWhenVisualMatches() {
        val text = "просто текст\n"
        val next = TextFieldValue(
            text = text,
            selection = TextRange(0),
            composition = null,
        )
        val kept = NoteFieldEcho.afterEdit(next, text, AnnotatedString(text), text.length)
        assertEquals(text.length, kept.selection.end)
        assertEquals(null, kept.composition)
    }

    @Test
    fun noteIme037EmptyBodyEnterEchoNoTransient32Pad() {
        val md = """
            Пробуем сделать заметку чтобы посмотреть как работает обычный редактор в заметках.
            Он пупупу
        """.trimIndent()
        val doc = (app.notex.notes.NoteMarkup.parse(md).blocks.first() as app.notex.notes.NoteBlock.Text).doc
        val visual = app.notex.notes.NoteMarkup.visual(doc)
        val at = visual.length
        val paragraph = visual + "\u2029"
        assertEquals(false, NoteFieldEcho.commitRawIme(composing = false))
        assertEquals(true, NoteFieldEcho.commitRawIme(composing = true))
        val edited = app.notex.notes.NoteMarkup.edit(doc, at, at, visual + "\n", null)
        edited.doc.lines.indices.forEach { index ->
            val pad = app.notex.notes.NoteMarkup.paragraphPad(edited.doc, index)
            assertEquals(false, pad.any)
            assertEquals(24, app.notex.notes.NoteMarkup.paragraphPadHeightSp(pad))
        }
        val rendered = app.notex.notes.NoteMarkup.visual(edited.doc)
        val styled = AnnotatedString(rendered)
        val next = TextFieldValue(text = paragraph, selection = TextRange(paragraph.length))
        val kept = NoteFieldEcho.keepChrome(next, visual, styled)
        assertEquals(paragraph, kept.text)
        val applied = NoteFieldEcho.afterEdit(next, rendered, styled, edited.cursor)
        assertEquals(rendered, applied.text)
        assertEquals('\n', rendered.last())
        assertTrue('\u2029' !in applied.text)
        edited.doc.lines.indices.forEach { index ->
            val pad = app.notex.notes.NoteMarkup.paragraphPad(edited.doc, index)
            assertEquals(false, pad.any)
        }
    }

    @Test
    fun noteIme040AfterEditEnterKeepsParagraphStyles() {
        val visual = "Пробуем сделать заметку.\nОн пупупу"
        val rendered = visual + "\n"
        val styled = buildAnnotatedString {
            append(rendered)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 0.em)), 0, "Пробуем сделать заметку.".length + 1)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 0.em)), "Пробуем сделать заметку.".length + 1, rendered.length)
        }
        assertTrue(styled.paragraphStyles.isNotEmpty())
        val next = TextFieldValue(text = rendered, selection = TextRange(rendered.length), composition = null)
        val applied = NoteFieldEcho.afterEdit(next, rendered, styled, rendered.length)
        assertEquals(rendered, applied.text)
        assertEquals(rendered.length, applied.selection.end)
        assertEquals(styled.paragraphStyles, applied.annotatedString.paragraphStyles)
        assertEquals(null, applied.composition)

        val composing = TextFieldValue(
            text = rendered,
            selection = TextRange(rendered.length),
            composition = TextRange(rendered.length - 3, rendered.length),
        )
        val kept = NoteFieldEcho.afterEdit(composing, rendered, styled, rendered.length)
        assertEquals(composing.composition, kept.composition)
        assertEquals(rendered, kept.text)
    }

    @Test
    fun noteIme041BodyEnterEcho2029ReturnsStyledNewline() {
        val visual = "Пробуем сделать заметку.\nОн пупупу"
        val rendered = visual + "\n"
        val styled = buildAnnotatedString {
            append(rendered)
            addStyle(ParagraphStyle(), 0, rendered.length)
        }
        val paragraph = visual + "\u2029"
        assertEquals(false, NoteFieldEcho.commitRawIme(composing = false))
        val next = TextFieldValue(text = paragraph, selection = TextRange(paragraph.length))
        val applied = NoteFieldEcho.afterEdit(next, rendered, styled, rendered.length)
        assertEquals(rendered, applied.text)
        assertTrue('\u2029' !in applied.text)
        assertEquals('\n', applied.text.last())
        assertEquals(styled.paragraphStyles, applied.annotatedString.paragraphStyles)
    }

    @Test
    fun checkConvert002AfterEditDropsCompositionWhenVisualGainsPrefix() {
        val body = "пункт"
        val doc = app.notex.notes.NoteDoc(
            listOf(app.notex.notes.NoteLine(runs = listOf(app.notex.notes.NoteRun(body)))),
        )
        val (check, cursor) = app.notex.notes.NoteMarkup.cycleCheck(doc, body.length, body.length)
        val rendered = app.notex.notes.NoteMarkup.visual(check)
        val styled = buildAnnotatedString {
            append(rendered)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, rendered.length)
        }
        val next = TextFieldValue(
            text = body,
            selection = TextRange(body.length),
            composition = TextRange(0, body.length),
        )
        val rewritten = NoteFieldEcho.afterEdit(next, rendered, styled, cursor)
        assertEquals(null, rewritten.composition)
        assertEquals(rendered, rewritten.text)
        assertEquals(styled.paragraphStyles, rewritten.annotatedString.paragraphStyles)
        val kept = NoteFieldEcho.keepChrome(next, rendered, styled)
        assertEquals(body, kept.text)
        assertTrue(kept.annotatedString.paragraphStyles.isEmpty())
    }

    @Test
    fun noteIme049BodyAfterCheckKeepsCompositionOnBind() {
        val check = app.notex.notes.NoteLine(
            kind = app.notex.notes.NoteLineKind.Check,
            runs = listOf(app.notex.notes.NoteRun("пункт")),
        )
        val body = app.notex.notes.NoteLine(
            runs = listOf(app.notex.notes.NoteRun("после чекбокса")),
        )
        val doc = app.notex.notes.NoteDoc(listOf(check, body))
        val visual = app.notex.notes.NoteMarkup.visual(doc)
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, visual.length)
        }
        val composing = TextFieldValue(
            annotatedString = styled,
            selection = TextRange(visual.length),
            composition = TextRange(visual.length - 4, visual.length),
        )
        val kept = NoteFieldEcho.bindDocument(
            composing,
            visual,
            styled,
            TextRange(visual.length),
            forceChrome = false,
        )
        assertEquals(composing.composition, kept.composition)
        assertEquals(visual, kept.text)

        val stale = TextFieldValue(
            text = "пункт\nпосле чекбокса",
            selection = TextRange(6),
            composition = TextRange(0, 5),
        )
        val ignored = NoteFieldEcho.bindDocument(
            stale,
            visual,
            styled,
            TextRange(visual.length),
            forceChrome = false,
        )
        assertEquals(stale.composition, ignored.composition)
        assertEquals(stale.text, ignored.text)

        val forced = NoteFieldEcho.bindDocument(
            stale,
            visual,
            styled,
            TextRange(visual.length),
            forceChrome = true,
        )
        assertEquals(null, forced.composition)
        assertEquals(visual, forced.text)
        assertEquals(styled.paragraphStyles, forced.annotatedString.paragraphStyles)
    }

    @Test
    fun noteFmt017BindRestoresJunctionWhenImeDropsBreakStyle() {
        val wrap = "Проверяем работу разных форматов стилей в заметке"
        val visual = "$wrap\n${app.notex.notes.NoteMarkup.LIST_INSET}${app.notex.notes.NoteMarkup.LIST_GUTTER}чек"
        val breakAt = wrap.length
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(), breakAt, breakAt + 1)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), breakAt + 1, visual.length)
        }
        val ime = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), breakAt + 1, visual.length)
        }
        val field = TextFieldValue(
            annotatedString = ime,
            selection = TextRange(wrap.length),
            composition = TextRange(wrap.length - 4, wrap.length),
        )
        val bound = NoteFieldEcho.bindDocument(
            field,
            visual,
            styled,
            TextRange(wrap.length),
            forceChrome = false,
        )
        assertEquals(field.composition, bound.composition)
        assertEquals(visual, bound.text)
        assertEquals(1, bound.annotatedString.paragraphStyles.size)
        val painted = NoteFieldEcho.paintChrome(styled, visual, bound.text)
        assertEquals(styled.paragraphStyles, painted!!.paragraphStyles)
        assertEquals(2, painted.paragraphStyles.size)
    }

    @Test
    fun noteIme063BindDocumentKeepsBufferAheadOfVisualWhileComposing() {
        val visual = "текст"
        val field = TextFieldValue(
            text = "текста",
            selection = TextRange(6),
            composition = TextRange(5, 6),
        )
        val styled = AnnotatedString(visual)
        repeat(4) {
            val bound = NoteFieldEcho.bindDocument(
                field,
                visual,
                styled,
                TextRange(visual.length),
                forceChrome = false,
            )
            assertEquals("текста", bound.text)
            assertEquals(field.composition, bound.composition)
        }
    }

    @Test
    fun noteIme065BindDoesNotRewriteAnnotatedStringWhileComposing() {
        val text = "абзац\n   пункт"
        val styled = buildAnnotatedString {
            append(text)
            addStyle(ParagraphStyle(textIndent = TextIndent(restLine = 0.em)), 0, 6)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 6, text.length)
        }
        val field = TextFieldValue(
            text = text,
            selection = TextRange(text.length),
            composition = TextRange(text.length - 4, text.length),
        )
        assertTrue(field.annotatedString.paragraphStyles.isEmpty())
        val bound = NoteFieldEcho.bindDocument(
            field,
            text,
            styled,
            TextRange(text.length),
            forceChrome = false,
        )
        assertEquals(field.composition, bound.composition)
        assertEquals(text, bound.text)
        assertEquals(styled.paragraphStyles, bound.annotatedString.paragraphStyles)
        val again = NoteFieldEcho.bindDocument(
            bound,
            text,
            styled,
            TextRange(text.length),
            forceChrome = false,
        )
        assertEquals(bound.composition, again.composition)
        assertEquals(text, again.text)
        assertEquals(styled.paragraphStyles, again.annotatedString.paragraphStyles)
    }

    @Test
    fun noteIme073CarryChromeKeepsImeBufferAndHang() {
        val visual = "пункт"
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, visual.length)
        }
        val prev = TextFieldValue(styled, TextRange(visual.length))
        val grown = visual + "а"
        val next = TextFieldValue(
            grown,
            TextRange(grown.length),
            TextRange(visual.length, grown.length),
        )
        val carried = NoteFieldEcho.carryChrome(prev, next)
        assertEquals(next.text, carried.text)
        assertEquals(next.composition, carried.composition)
        assertEquals(next.selection, carried.selection)
        assertTrue(carried.annotatedString.paragraphStyles.isNotEmpty())
        val indent = carried.annotatedString.paragraphStyles.first().item.textIndent
        assertEquals(0.em, indent!!.firstLine)
        assertEquals(3.em, indent.restLine)
        val dropped = TextFieldValue(
            grown,
            TextRange(grown.length),
            TextRange(visual.length, grown.length),
        )
        val restored = NoteFieldEcho.carryChrome(styled, visual, dropped)
        assertEquals(dropped.text, restored.text)
        assertEquals(dropped.composition, restored.composition)
        assertTrue(restored.annotatedString.paragraphStyles.isNotEmpty())
        assertEquals(3.em, restored.annotatedString.paragraphStyles.first().item.textIndent!!.restLine)
    }
}
