package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteImeCompositionGateTest {
    private data class GateSim(
        var doc: NoteDoc,
        var field: TextFieldValue,
        var visual: String,
        var editCount: Int = 0,
        var onDocCount: Int = 0,
        var afterEditCount: Int = 0,
    ) {
        fun apply(next: TextFieldValue) {
            val composingNow = next.composition?.takeIf { it.length > 0 } != null
            if (next.text == visual) {
                field = if (composingNow) {
                    field.copy(selection = next.selection, composition = next.composition)
                } else {
                    NoteFieldEcho.keepChrome(next, visual, AnnotatedString(visual))
                }
                return
            }
            if (NoteFieldEcho.shouldDeferDocCommit(composingNow) &&
                !NoteFieldEcho.isImeSuggestionCommit(field, next)
            ) {
                field = NoteFieldEcho.carryChrome(field, next)
                return
            }
            editCount += 1
            onDocCount += 1
            afterEditCount += 1
            val incoming = NoteMarkup.normalizeBreaks(NoteFieldEcho.imeIncomingText(field, next))
            val range = NoteFieldEcho.imeEditSelection(field, next, field.selection)
            val edited = NoteMarkup.edit(doc, range.start, range.end, incoming, null)
            val rendered = NoteMarkup.visual(edited.doc)
            field = NoteFieldEcho.afterEdit(next, rendered, AnnotatedString(rendered), edited.cursor)
            doc = edited.doc
            visual = rendered
        }
    }

    private fun emptySim() = GateSim(
        doc = NoteDoc(listOf(NoteLine())),
        field = TextFieldValue(""),
        visual = "",
    )

    @Test
    fun noteIme059ShouldDeferDocCommitWhileComposing() {
        assertTrue(NoteFieldEcho.shouldDeferDocCommit(composingNow = true))
        assertFalse(NoteFieldEcho.shouldDeferDocCommit(composingNow = false))
    }

    @Test
    fun noteIme060TwelveCompositionFramesNoDocCommit() {
        val sim = emptySim()
        val letters = "аааааааааааа"
        letters.forEachIndexed { index, ch ->
            val text = letters.take(index + 1)
            sim.apply(
                TextFieldValue(
                    text = text,
                    selection = TextRange(text.length),
                    composition = TextRange(0, text.length),
                ),
            )
        }
        assertEquals(0, sim.editCount)
        assertEquals(0, sim.onDocCount)
        assertEquals(letters, sim.field.text)
        assertNotNull(sim.field.composition)
        assertEquals("", sim.visual)
    }

    @Test
    fun noteIme061SingleDocCommitWhenCompositionEnds() {
        val sim = emptySim()
        val typed = "прив"
        typed.forEachIndexed { index, _ ->
            val text = typed.take(index + 1)
            sim.apply(
                TextFieldValue(
                    text = text,
                    selection = TextRange(text.length),
                    composition = TextRange(0, text.length),
                ),
            )
        }
        assertEquals(0, sim.editCount)
        sim.apply(TextFieldValue(typed, TextRange(typed.length), composition = null))
        assertEquals(1, sim.editCount)
        assertEquals(1, sim.onDocCount)
        assertEquals(typed, NoteMarkup.visual(sim.doc))
        assertNull(sim.field.composition)
    }

    @Test
    fun noteIme062NoAfterEditWhileDeferring() {
        val body = "абзац для набора"
        val sim = GateSim(
            doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun(body))))),
            field = TextFieldValue(body, TextRange(body.length)),
            visual = body,
        )
        val next = TextFieldValue(
            text = "$body сл",
            selection = TextRange("$body сл".length),
            composition = TextRange(body.length + 1, "$body сл".length),
        )
        sim.apply(next)
        assertEquals(0, sim.afterEditCount)
        assertEquals(0, sim.editCount)
        val bound = NoteFieldEcho.bindDocument(
            sim.field,
            sim.visual,
            AnnotatedString(sim.visual),
            sim.field.selection,
            forceChrome = false,
        )
        assertEquals(next.text, bound.text)
        assertEquals(next.composition, bound.composition)
    }

    @Test
    fun noteIme064LegacyPathDropsCompositionEachFrame() {
        var doc = NoteDoc(listOf(NoteLine()))
        var visual = ""
        val frames = listOf("пр", "при", "прив", "приве")
        var dropped = false
        var lagged = false
        for (text in frames) {
            val next = TextFieldValue(
                text = text,
                selection = TextRange(text.length),
                composition = TextRange(0, text.length),
            )
            val rendered = visual
            val applied = NoteFieldEcho.afterEdit(next, rendered, AnnotatedString(rendered), rendered.length)
            if (next.composition != null && applied.composition == null) dropped = true
            if (applied.text != next.text) lagged = true
            val edited = NoteMarkup.edit(doc, 0, visual.length, text, null)
            doc = edited.doc
            visual = NoteMarkup.visual(doc)
        }
        assertTrue(dropped || lagged)
    }

    @Test
    fun noteIme066DetectsImeSuggestionCommit() {
        val prev = TextFieldValue("при", TextRange(3), TextRange(0, 3))
        val suggested = TextFieldValue("привет", TextRange(6), composition = null)
        assertTrue(NoteFieldEcho.isImeSuggestionCommit(prev, suggested))
        assertFalse(NoteFieldEcho.shouldDeferDocCommit(composingNow = false))
        assertFalse(
            NoteFieldEcho.isImeSuggestionCommit(
                prev,
                TextFieldValue("при", TextRange(3), composition = null),
            ),
        )
        assertFalse(
            NoteFieldEcho.isImeSuggestionCommit(
                prev,
                TextFieldValue("прир", TextRange(4), TextRange(0, 4)),
            ),
        )
    }

    @Test
    fun noteIme067ImeEditSelectionWordStart() {
        val sim = emptySim()
        sim.apply(TextFieldValue("при", TextRange(3), TextRange(0, 3)))
        val next = TextFieldValue("привет", TextRange(6), composition = null)
        val range = NoteFieldEcho.imeEditSelection(sim.field, next, sim.field.selection)
        assertEquals(0, range.start)
        assertTrue(range.end >= 3)
        sim.apply(next)
        assertEquals("привет", NoteMarkup.visual(sim.doc))
        assertFalse(NoteMarkup.visual(sim.doc).contains("припривет"))
        assertFalse(NoteMarkup.visual(sim.doc).contains("при привет"))
    }

    @Test
    fun noteIme069SuggestionMidSentence() {
        val stem = "далеко уш"
        val sim = GateSim(
            doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("далеко "))))),
            field = TextFieldValue(stem, TextRange(stem.length), TextRange(7, stem.length)),
            visual = "далеко ",
        )
        sim.apply(TextFieldValue("далеко ушел", TextRange("далеко ушел".length), composition = null))
        assertEquals("далеко ушел", NoteMarkup.visual(sim.doc))
        assertFalse(NoteMarkup.visual(sim.doc).contains("ушушел"))
        assertEquals(1, sim.editCount)
    }

    @Test
    fun noteIme070SuggestionStripsSpuriousSpace() {
        val prev = TextFieldValue("при", TextRange(3), TextRange(0, 3))
        val spaced = TextFieldValue("при привет", TextRange(10), composition = null)
        assertTrue(NoteFieldEcho.isImeSuggestionCommit(prev, spaced))
        assertEquals("привет", NoteFieldEcho.imeIncomingText(prev, spaced))
        val sim = emptySim()
        sim.field = prev
        sim.apply(spaced)
        assertEquals("привет", NoteMarkup.visual(sim.doc).trim())
        assertFalse(NoteMarkup.visual(sim.doc).contains("при привет"))
    }

    @Test
    fun noteIme072CompositionFramesDoNotCallEdit() {
        val sim = emptySim()
        val letters = "аааааааааааа"
        letters.forEachIndexed { index, _ ->
            val text = letters.take(index + 1)
            sim.apply(
                TextFieldValue(
                    text = text,
                    selection = TextRange(text.length),
                    composition = TextRange(0, text.length),
                ),
            )
            assertEquals(0, sim.editCount)
            assertEquals(text, sim.field.text)
            assertNotNull(sim.field.composition)
        }
        assertEquals(0, sim.onDocCount)
        assertEquals("", sim.visual)
    }
}
