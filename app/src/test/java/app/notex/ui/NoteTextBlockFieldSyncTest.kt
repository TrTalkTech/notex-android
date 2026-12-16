package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.em
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTextBlockFieldSyncTest {
    @Test
    fun checkConvert004RewritesFieldWhenVisualDiffersDespiteComposition() {
        val phrase = "Да, наконец-то все работает как надо"
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun(phrase)))))
        val (check, caret) = NoteMarkup.cycleCheck(body, phrase.length, phrase.length)
        val visual = NoteMarkup.visual(check)
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, visual.length)
        }
        val field = TextFieldValue(
            text = phrase,
            selection = TextRange(phrase.length),
            composition = TextRange(0, phrase.length),
        )
        val synced = NoteFieldEcho.bindDocument(
            field,
            visual,
            styled,
            TextRange(caret),
            forceChrome = true,
        )
        assertEquals(visual, synced.text)
        assertEquals(null, synced.composition)
        assertEquals(styled.paragraphStyles, synced.annotatedString.paragraphStyles)
        assertTrue(synced.selection.end >= NoteMarkup.prefixLength(check, 0))

        val composingSame = TextFieldValue(
            annotatedString = styled,
            selection = TextRange(visual.length),
            composition = TextRange(visual.length - 4, visual.length),
        )
        val kept = NoteFieldEcho.bindDocument(composingSame, visual, styled, TextRange(visual.length))
        assertEquals(composingSame.composition, kept.composition)
        assertEquals(visual, kept.text)
    }

    @Test
    fun checkConvert006BodyAfterCheckBindKeepsComposition() {
        val check = NoteLine(kind = app.notex.notes.NoteLineKind.Check, runs = listOf(NoteRun("пункт")))
        val body = NoteLine(runs = listOf(NoteRun("после чекбокса")))
        val doc = NoteDoc(listOf(check, body))
        val visual = NoteMarkup.visual(doc)
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, visual.length)
        }
        val field = TextFieldValue(
            annotatedString = styled,
            selection = TextRange(visual.length),
            composition = TextRange(visual.length - 8, visual.length),
        )
        repeat(4) {
            val kept = NoteFieldEcho.bindDocument(
                field,
                visual,
                styled,
                TextRange(visual.length),
                forceChrome = false,
            )
            assertEquals(field.composition, kept.composition)
            assertEquals(visual, kept.text)
        }
        val (again, caret) = NoteMarkup.cycleCheck(doc, visual.length, visual.length)
        val nextVisual = NoteMarkup.visual(again)
        val nextStyled = buildAnnotatedString {
            append(nextVisual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, nextVisual.length)
        }
        val forced = NoteFieldEcho.bindDocument(
            field,
            nextVisual,
            nextStyled,
            TextRange(caret),
            forceChrome = true,
        )
        assertEquals(null, forced.composition)
        assertEquals(nextVisual, forced.text)
    }

    @Test
    fun typeFmt010CheckSameLineConvertThenComposition() {
        val phrase = "Новая заметка для тестирвоанч работы нашей системы исправления"
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun(phrase)))))
        val field = TextFieldValue(
            text = phrase,
            selection = TextRange(phrase.length),
            composition = TextRange(phrase.length - 8, phrase.length),
        )
        val (check, caret) = NoteMarkup.cycleCheck(body, phrase.length, phrase.length)
        assertEquals(app.notex.notes.NoteLineKind.Check, check.lines[0].kind)
        assertEquals(false, check.lines[0].checked)
        val visual = NoteMarkup.visual(check)
        val prefix = NoteMarkup.prefixLength(check, 0)
        assertTrue(prefix > 0)
        assertEquals(NoteMarkup.LIST_INSET.length + NoteMarkup.LIST_GUTTER.length, prefix)
        val styled = buildAnnotatedString {
            append(visual)
            addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = 3.em)), 0, visual.length)
        }
        val forced = NoteFieldEcho.bindDocument(field, visual, styled, TextRange(caret), forceChrome = true)
        assertEquals(null, forced.composition)
        assertEquals(visual, forced.text)
        var current = check
        var shown = visual
        repeat(12) { step ->
            val nextText = shown + 'а'
            val next = TextFieldValue(nextText, TextRange(nextText.length), TextRange(shown.length, nextText.length))
            val edited = NoteMarkup.edit(current, shown.length, shown.length, nextText, null)
            val rendered = NoteMarkup.visual(edited.doc)
            assertEquals("letter $step", nextText, rendered)
            val applied = NoteFieldEcho.afterEdit(next, rendered, AnnotatedString(rendered), edited.cursor)
            assertEquals(next.composition, applied.composition)
            val bound = NoteFieldEcho.bindDocument(
                applied,
                rendered,
                AnnotatedString(rendered),
                applied.selection,
                forceChrome = false,
            )
            assertEquals(applied.composition, bound.composition)
            assertEquals(app.notex.notes.NoteLineKind.Check, edited.doc.lines[0].kind)
            assertEquals(prefix, NoteMarkup.prefixLength(edited.doc, 0))
            current = edited.doc
            shown = rendered
        }
    }

    @Test
    fun typeFmt010CheckSameLineKeepsJunctionChromeOnComposition() {
        val body = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("Новая заметка для тестирвоанч работы нашей системы исправления"))),
                NoteLine(runs = listOf(NoteRun("Как только добавляется чекбокс, все сразу начинает скакать"))),
            ),
        )
        val at = NoteMarkup.visual(body).length
        val (check, _) = NoteMarkup.cycleCheck(body, at, at)
        assertEquals(app.notex.notes.NoteLineKind.Check, check.lines[1].kind)
        assertTrue(NoteMarkup.paragraphPad(check, 0).extraBelow)
        assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(check, 0)))
        assertFalse(NoteMarkup.paragraphPad(check, 1).any)
        var current = check
        var visual = NoteMarkup.visual(current)
        fun styledOf(doc: NoteDoc, shown: String): AnnotatedString {
            val spec = NoteMarkup.listParagraphSpec(doc, 1)
            return buildAnnotatedString {
                append(shown)
                val bodyEnd = NoteMarkup.visual(
                    NoteDoc(listOf(doc.lines[0])),
                ).length
                addStyle(ParagraphStyle(textIndent = TextIndent()), 0, (bodyEnd + 1).coerceAtMost(shown.length))
                if (spec != null && shown.length > bodyEnd + 1) {
                    addStyle(
                        ParagraphStyle(textIndent = TextIndent(firstLine = 0.em, restLine = spec.restLineEm.em)),
                        bodyEnd + 1,
                        shown.length,
                    )
                }
            }
        }
        repeat(12) { step ->
            val nextText = visual + 'а'
            val next = TextFieldValue(nextText, TextRange(nextText.length), TextRange(visual.length, nextText.length))
            val edited = NoteMarkup.edit(current, visual.length, visual.length, nextText, null)
            val rendered = NoteMarkup.visual(edited.doc)
            val styled = styledOf(edited.doc, rendered)
            assertTrue("letter $step styled", styled.paragraphStyles.isNotEmpty())
            val applied = NoteFieldEcho.afterEdit(next, rendered, styled, edited.cursor)
            assertEquals("letter $step composition", next.composition, applied.composition)
            assertEquals("letter $step chrome", styled.paragraphStyles, applied.annotatedString.paragraphStyles)
            val bound = NoteFieldEcho.bindDocument(
                TextFieldValue(rendered, applied.selection, applied.composition),
                rendered,
                styled,
                applied.selection,
                forceChrome = false,
            )
            assertEquals(applied.composition, bound.composition)
            assertEquals(styled.paragraphStyles, bound.annotatedString.paragraphStyles)
            assertTrue(NoteMarkup.paragraphPad(edited.doc, 0).extraBelow)
            assertEquals(32, NoteMarkup.paragraphPadHeightSp(NoteMarkup.paragraphPad(edited.doc, 0)))
            assertFalse(NoteMarkup.paragraphPad(edited.doc, 1).any)
            current = edited.doc
            visual = rendered
        }
    }

    @Test
    fun noteIme071SuggestionOnCheckLineAfterSync() {
        val check = NoteDoc(
            listOf(NoteLine(kind = app.notex.notes.NoteLineKind.Check, runs = listOf(NoteRun("пун")))),
        )
        val visual = NoteMarkup.visual(check)
        val prefix = NoteMarkup.prefixLength(check, 0)
        val prev = TextFieldValue(
            text = visual,
            selection = TextRange(visual.length),
            composition = TextRange(prefix, visual.length),
        )
        val suggested = visual.substring(0, prefix) + "пункт"
        val next = TextFieldValue(suggested, TextRange(suggested.length), composition = null)
        assertTrue(NoteFieldEcho.isImeSuggestionCommit(prev, next))
        val incoming = NoteMarkup.normalizeBreaks(NoteFieldEcho.imeIncomingText(prev, next))
        val range = NoteFieldEcho.imeEditSelection(prev, next, prev.selection)
        val edited = NoteMarkup.edit(check, range.start, range.end, incoming, null)
        val rendered = NoteMarkup.visual(edited.doc)
        assertEquals(app.notex.notes.NoteLineKind.Check, edited.doc.lines[0].kind)
        assertEquals("пункт", edited.doc.lines[0].runs.joinToString("") { it.text })
        assertEquals(prefix, NoteMarkup.prefixLength(edited.doc, 0))
        assertEquals(1, Regex(Regex.escape(NoteMarkup.LIST_GUTTER)).findAll(rendered).count())
        val applied = NoteFieldEcho.afterEdit(next, rendered, AnnotatedString(rendered), edited.cursor)
        assertEquals(rendered, applied.text)
    }
}
