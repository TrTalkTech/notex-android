package app.notex.notes

sealed interface ChecklistSortResult {
    /** [caret] is the visual offset of the same item and offset the caret was on before the sort. */
    data class Sorted(val doc: NoteDoc, val caret: Int, val range: IntRange, val moved: Int) : ChecklistSortResult
    data class AlreadySorted(val range: IntRange) : ChecklistSortResult
    data class NoChecklist(val range: IntRange) : ChecklistSortResult
    data object NotInList : ChecklistSortResult
}

/**
 * «Сортировать» in a checklist note: only the list under the caret is touched.
 * A list is a run of adjacent list lines (bullet, number, check) — the same run
 * [NoteMarkup.listBlockEdge] draws as one block. Inside it, unchecked items go
 * up and checked items go down, each group keeping its order. A nested item
 * travels with the item above it, and nested levels are sorted the same way.
 */
object NoteChecklistSort {
    fun hasChecklist(page: NotePage): Boolean = page.blocks.any { block ->
        block is NoteBlock.Text && block.doc.lines.any { it.kind == NoteLineKind.Check }
    }

    fun listRange(doc: NoteDoc, line: Int): IntRange? {
        val at = doc.lines.getOrNull(line) ?: return null
        if (!NoteMarkup.isListKind(at.kind)) return null
        var start = line
        while (start > 0 && NoteMarkup.isListKind(doc.lines[start - 1].kind)) start -= 1
        var end = line
        while (end < doc.lines.lastIndex && NoteMarkup.isListKind(doc.lines[end + 1].kind)) end += 1
        return start..end
    }

    fun sort(doc: NoteDoc, caretVisual: Int): ChecklistSortResult {
        if (doc.lines.isEmpty()) return ChecklistSortResult.NotInList
        val caretLine = NoteMarkup.lineIndexAt(doc, caretVisual)
        val caretOffset = NoteMarkup.localOffsetAt(doc, caretVisual)
        val range = listRange(doc, caretLine) ?: return ChecklistSortResult.NotInList
        val indexed = range.map { it to doc.lines[it] }
        if (indexed.none { it.second.kind == NoteLineKind.Check }) return ChecklistSortResult.NoChecklist(range)
        val order = sortLevel(indexed)
        if (order.map { it.first } == range.toList()) return ChecklistSortResult.AlreadySorted(range)
        val lines = doc.lines.toMutableList()
        order.forEachIndexed { slot, (_, line) -> lines[range.first + slot] = line }
        val next = NoteDoc(lines)
        val newCaretLine = range.first + order.indexOfFirst { it.first == caretLine }
        val moved = order.withIndex().count { (slot, item) -> item.first != range.first + slot }
        return ChecklistSortResult.Sorted(
            doc = next,
            caret = NoteMarkup.visualOffset(next, newCaretLine, caretOffset),
            range = range,
            moved = moved,
        )
    }

    private fun sortLevel(items: List<Pair<Int, NoteLine>>): List<Pair<Int, NoteLine>> {
        if (items.isEmpty()) return items
        val base = items.minOf { it.second.indent }
        val groups = mutableListOf<MutableList<Pair<Int, NoteLine>>>()
        items.forEach { item ->
            if (item.second.indent <= base || groups.isEmpty()) groups += mutableListOf(item)
            else groups.last() += item
        }
        val sortedGroups = groups.map { group -> listOf(group.first()) + sortLevel(group.drop(1)) }
        val (done, open) = sortedGroups.partition { it.first().second.isDone() }
        return (open + done).flatten()
    }

    private fun NoteLine.isDone(): Boolean = kind == NoteLineKind.Check && checked
}
