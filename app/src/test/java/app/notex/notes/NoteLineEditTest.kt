package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteLineEditTest {
    @Test
    fun lineEdit001TypingKeepsCheckKind() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check)))
        val edited = NoteMarkup.editLineText(doc, 0, "задача один", null)
        assertEquals(NoteLineKind.Check, edited.doc.lines.single().kind)
        assertEquals("задача один", edited.doc.lines.single().plain())
        assertEquals(0, edited.line)
        assertEquals("задача один".length, edited.offset)
    }

    @Test
    fun lineEdit002SplitNonEmptyCheckContinuesList() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача")))))
        val split = NoteMarkup.splitLine(doc, 0, "задача".length)
        assertEquals(2, split.doc.lines.size)
        assertEquals(NoteLineKind.Check, split.doc.lines[0].kind)
        assertEquals("задача", split.doc.lines[0].plain())
        assertEquals(NoteLineKind.Check, split.doc.lines[1].kind)
        assertTrue(split.doc.lines[1].plain().isEmpty())
        assertFalse(split.doc.lines[1].checked)
        assertEquals(1, split.line)
        assertEquals(0, split.offset)
    }

    @Test
    fun lineEdit003EmptyCheckEnterBecomesBody() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check)))
        val split = NoteMarkup.splitLine(doc, 0, 0)
        assertEquals(1, split.doc.lines.size)
        assertEquals(NoteLineKind.Body, split.doc.lines.single().kind)
        assertEquals(0, split.line)
    }

    @Test
    fun lineEdit004BackspaceListBecomesBodyKeepsText() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("осталось")))))
        val next = NoteMarkup.backspaceAtLineStart(doc, 0)
        assertEquals(NoteLineKind.Body, next.doc.lines.single().kind)
        assertEquals("осталось", next.doc.lines.single().plain())
        assertEquals(0, next.offset)
    }

    @Test
    fun lineEdit005BackspaceMergesWithPrevious() {
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("раз"))),
                NoteLine(runs = listOf(NoteRun("два"))),
            ),
        )
        val next = NoteMarkup.backspaceAtLineStart(doc, 1)
        assertEquals(1, next.doc.lines.size)
        assertEquals("раздва", next.doc.lines.single().plain())
        assertEquals(0, next.line)
        assertEquals(3, next.offset)
    }

    @Test
    fun lineEdit007SplitMidCheckMovesTail() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("abcdef")))))
        val split = NoteMarkup.splitLine(doc, 0, 3)
        assertEquals(2, split.doc.lines.size)
        assertEquals("abc", split.doc.lines[0].plain())
        assertEquals("def", split.doc.lines[1].plain())
        assertEquals(NoteLineKind.Check, split.doc.lines[0].kind)
        assertEquals(NoteLineKind.Check, split.doc.lines[1].kind)
        assertEquals(1, split.line)
        assertEquals(0, split.offset)
    }

    @Test
    fun lineEdit008ComposingSuffixSurvivesCheckConvert() {
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("Hello format")))))
        val (check, _) = NoteMarkup.cycleCheck(body, 0, NoteMarkup.visual(body).length)
        assertEquals(NoteLineKind.Check, check.lines.single().kind)
        assertEquals("Hello format", check.lines.single().plain())
        val merged = NoteMarkup.editLineText(check, 0, "Hello format test", null)
        assertEquals(NoteLineKind.Check, merged.doc.lines.single().kind)
        assertEquals("Hello format test", merged.doc.lines.single().plain())
    }

    @Test
    fun lineEdit006VisualOffsetSkipsGutter() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("аб")))))
        val vis = NoteMarkup.visualOffset(doc, 0, 0)
        assertEquals(NoteMarkup.prefixLength(doc, 0), vis)
        assertEquals(0, NoteMarkup.lineIndexAt(doc, vis))
        assertEquals(0, NoteMarkup.localOffsetAt(doc, vis))
    }

    @Test
    fun lineEdit009MidListInsertKeepsCaret() {
        // LIST-CARET-001: typing in the middle of a list item must not jump the caret to the end.
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("abcdef"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("второй"))),
            ),
        )
        val edited = NoteMarkup.editLineText(doc, 0, "abcXdef", null)
        assertEquals(NoteLineKind.Bullet, edited.doc.lines[0].kind)
        assertEquals("abcXdef", edited.doc.lines[0].plain())
        assertEquals(0, edited.line)
        assertEquals(4, edited.offset)
    }

    @Test
    fun lineEdit010MidCheckDeleteKeepsCaret() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("молоко")))))
        val edited = NoteMarkup.editLineText(doc, 0, "млоко", null)
        assertEquals("млоко", edited.doc.lines.single().plain())
        assertEquals(1, edited.offset)
    }

    @Test
    fun lineEdit011DotAfterOneBecomesNumberedItem() {
        val doc = NoteDoc(listOf(NoteLine()))
        val edited = NoteMarkup.editLineText(doc, 0, "1.", null)
        assertEquals(NoteLineKind.Number, edited.doc.lines.single().kind)
        assertEquals("", edited.doc.lines.single().plain())
        assertEquals(0, edited.offset)
        assertEquals("1. ", NoteMarkup.serialize(edited.doc))
    }

    @Test
    fun lineEdit012NumberSpaceTextBecomesItem() {
        val doc = NoteDoc(listOf(NoteLine()))
        val edited = NoteMarkup.editLineText(doc, 0, "1. пункт", null)
        assertEquals(NoteLineKind.Number, edited.doc.lines.single().kind)
        assertEquals("пункт", edited.doc.lines.single().plain())
        assertEquals("пункт".length, edited.offset)
        assertEquals("1. пункт", NoteMarkup.serialize(edited.doc))
    }

    @Test
    fun lineEdit013DecimalDoesNotBecomeList() {
        val doc = NoteDoc(listOf(NoteLine()))
        val edited = NoteMarkup.editLineText(doc, 0, "1.5", null)
        assertEquals(NoteLineKind.Body, edited.doc.lines.single().kind)
        assertEquals("1.5", edited.doc.lines.single().plain())
    }

    @Test
    fun lineEdit014NumberInsideSentenceStaysBody() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("см")))))
        val edited = NoteMarkup.editLineText(doc, 0, "см 1. пункт", null)
        assertEquals(NoteLineKind.Body, edited.doc.lines.single().kind)
        assertEquals("см 1. пункт", edited.doc.lines.single().plain())
    }

    @Test
    fun lineEdit015ExistingBulletKeepsKind() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("был")))))
        val edited = NoteMarkup.editLineText(doc, 0, "1. новый", null)
        assertEquals(NoteLineKind.Bullet, edited.doc.lines.single().kind)
        assertEquals("1. новый", edited.doc.lines.single().plain())
    }

    @Test
    fun lineEdit017SpaceAfterMarkerIsNotItemText() {
        val promoted = NoteMarkup.editLineText(NoteDoc(listOf(NoteLine())), 0, "1.", null)
        val spaced = NoteMarkup.editLineText(promoted.doc, 0, " ", null)
        assertEquals(NoteLineKind.Number, spaced.doc.lines.single().kind)
        assertEquals("", spaced.doc.lines.single().plain())
        val word = NoteMarkup.editLineText(promoted.doc, 0, " First", null)
        assertEquals("First", word.doc.lines.single().plain())
        assertEquals("1. First", NoteMarkup.serialize(word.doc))
    }

    @Test
    fun lineEdit016SecondNumberContinuesList() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("первый"))),
                NoteLine(),
            ),
        )
        val edited = NoteMarkup.editLineText(doc, 1, "2. второй", null)
        assertEquals(NoteLineKind.Number, edited.doc.lines[1].kind)
        assertEquals("второй", edited.doc.lines[1].plain())
        assertEquals("1. первый\n2. второй", NoteMarkup.serialize(edited.doc))
    }
}
