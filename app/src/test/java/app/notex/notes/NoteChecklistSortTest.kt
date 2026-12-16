package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scenario ids NX-SORT-001…012 in docs/notex/notex-test-registry.md. */
class NoteChecklistSortTest {
    private fun doc(md: String): NoteDoc = (NoteMarkup.parse(md).blocks.first() as NoteBlock.Text).doc

    private fun md(doc: NoteDoc): String = NoteMarkup.serialize(doc).trim()

    private fun caretOn(doc: NoteDoc, text: String, offset: Int = 0): Int {
        val line = doc.lines.indexOfFirst { it.plain() == text }
        require(line >= 0) { "нет строки $text" }
        return NoteMarkup.visualOffset(doc, line, offset)
    }

    private fun sorted(result: ChecklistSortResult): ChecklistSortResult.Sorted {
        assertTrue("ожидали Sorted, а не $result", result is ChecklistSortResult.Sorted)
        return result as ChecklistSortResult.Sorted
    }

    @Test
    fun nxSort001OpenItemsUpDoneItemsDownKeepingOrder() {
        val source = doc("- [x] молоко\n- [ ] хлеб\n- [x] сыр\n- [ ] яйца\n- [ ] чай")
        val result = sorted(NoteChecklistSort.sort(source, caretOn(source, "хлеб")))
        assertEquals("- [ ] хлеб\n- [ ] яйца\n- [ ] чай\n- [x] молоко\n- [x] сыр", md(result.doc))
        assertEquals(5, result.moved)
    }

    @Test
    fun nxSort002CaretOutsideListIsRefused() {
        val source = doc("Покупки\n\n- [x] молоко\n- [ ] хлеб")
        assertEquals(ChecklistSortResult.NotInList, NoteChecklistSort.sort(source, caretOn(source, "Покупки", 3)))
    }

    @Test
    fun nxSort003OnlyTheListUnderCaretChanges() {
        val source = doc("Утро\n\n- [x] зарядка\n- [ ] душ\n\nВечер\n\n- [x] ужин\n- [ ] чтение")
        val result = sorted(NoteChecklistSort.sort(source, caretOn(source, "чтение")))
        val out = md(result.doc)
        assertTrue(out, out.contains("- [x] зарядка\n- [ ] душ"))
        assertTrue(out, out.contains("- [ ] чтение\n- [x] ужин"))
    }

    @Test
    fun nxSort004CaretFollowsItsItem() {
        val source = doc("- [x] молоко\n- [ ] хлеб")
        val caret = caretOn(source, "молоко", 3)
        val result = sorted(NoteChecklistSort.sort(source, caret))
        val line = NoteMarkup.lineIndexAt(result.doc, result.caret)
        assertEquals("молоко", result.doc.lines[line].plain())
        assertEquals(3, NoteMarkup.localOffsetAt(result.doc, result.caret))
    }

    @Test
    fun nxSort005AlreadySortedIsReported() {
        val source = doc("- [ ] хлеб\n- [x] молоко")
        assertTrue(NoteChecklistSort.sort(source, caretOn(source, "хлеб")) is ChecklistSortResult.AlreadySorted)
    }

    @Test
    fun nxSort006BulletListWithoutChecksIsReported() {
        val source = doc("- один\n- два")
        assertTrue(NoteChecklistSort.sort(source, caretOn(source, "два")) is ChecklistSortResult.NoChecklist)
    }

    @Test
    fun nxSort007NestedItemsTravelWithParentAndSortInside() {
        val source = doc("- [x] поездка\n  - [ ] билеты\n- [ ] ремонт\n  - [x] краска\n  - [ ] кисти")
        assertEquals(listOf(0, 1, 0, 1, 1), source.lines.map { it.indent })
        val result = sorted(NoteChecklistSort.sort(source, caretOn(source, "ремонт")))
        assertEquals(
            listOf("ремонт" to 0, "кисти" to 1, "краска" to 1, "поездка" to 0, "билеты" to 1),
            result.doc.lines.map { it.plain() to it.indent },
        )
    }

    @Test
    fun nxSort008MixedBulletsStayWithOpenGroup() {
        val source = doc("- [x] готово\n- заметка\n- [ ] открыто")
        val result = sorted(NoteChecklistSort.sort(source, caretOn(source, "заметка")))
        assertEquals("- заметка\n- [ ] открыто\n- [x] готово", md(result.doc))
    }

    @Test
    fun nxSort009AllDoneOrAllOpenIsAlreadySorted() {
        val done = doc("- [x] а\n- [x] б")
        assertTrue(NoteChecklistSort.sort(done, caretOn(done, "а")) is ChecklistSortResult.AlreadySorted)
        val open = doc("- [ ] а\n- [ ] б")
        assertTrue(NoteChecklistSort.sort(open, caretOn(open, "б")) is ChecklistSortResult.AlreadySorted)
    }

    @Test
    fun nxSort010TextAroundListIsUntouched() {
        val source = doc("До\n\n- [x] а\n- [ ] б\n\nПосле")
        val result = sorted(NoteChecklistSort.sort(source, caretOn(source, "а")))
        val out = md(result.doc)
        assertTrue(out, out.startsWith("До"))
        assertTrue(out, out.endsWith("После"))
        assertTrue(out, out.contains("- [ ] б\n- [x] а"))
    }

    @Test
    fun nxSort011SortedNoteRoundTripsThroughMarkdown() {
        val source = doc("- [x] а\n- [ ] б\n- [ ] в")
        val result = sorted(NoteChecklistSort.sort(source, caretOn(source, "в")))
        val again = doc(md(result.doc))
        assertEquals(result.doc.lines.map { it.plain() to it.checked }, again.lines.map { it.plain() to it.checked })
    }

    @Test
    fun nxSort012HasChecklistDrivesTopButton() {
        assertTrue(NoteChecklistSort.hasChecklist(NoteMarkup.parse("- [ ] а")))
        assertFalse(NoteChecklistSort.hasChecklist(NoteMarkup.parse("- а\n1. б\nтекст")))
    }
}
