package app.notex.ui

import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.plain

/**
 * Enter in the note title leaves the title.
 *
 * The field used to keep every character typed after the newline. Each following
 * keystroke prepended that growing tail into the body again, so one paragraph
 * turned into a stack of lines and the large title reflowed on every letter.
 * After the first newline, further title-buffer updates are ignored. Typing
 * continues in the body field.
 */
internal object NoteTitleTyping {
    data class State(
        val leaving: Boolean = false,
        val parkedTail: String = "",
    )

    data class Result(
        val state: State,
        val field: String,
        val title: String?,
        val insert: String?,
        val focusBody: Boolean,
    )

    fun reduce(state: State, committedTitle: String, next: String): Result {
        if (state.leaving) {
            return Result(state, committedTitle, null, null, true)
        }
        val split = next.indexOf('\n')
        if (split < 0) return Result(State(), next, next, null, false)
        val head = next.substring(0, split)
        val rest = next.substring(split + 1)
        return Result(
            State(leaving = true, parkedTail = rest),
            head,
            head,
            rest.ifEmpty { null },
            true,
        )
    }

    /** Line and in-line offset where typing continues after [NoteMarkup.prepend]. */
    fun caretAfterInsert(insert: String): Pair<Int, Int> {
        if (insert.isEmpty()) return 0 to 0
        val parts = insert.split('\n')
        return parts.lastIndex to parts.last().length
    }

    data class Applied(val doc: NoteDoc, val line: Int, val offset: Int)

    fun insertTail(doc: NoteDoc, text: String): Applied {
        val base = if (doc.lines.isEmpty()) NoteDoc(listOf(NoteLine())) else doc
        val first = base.lines.firstOrNull()
        val blank = base.lines.size == 1 &&
            first != null &&
            first.kind == NoteLineKind.Body &&
            first.plain().isEmpty()
        if (blank) return typeIntoBlank(base, text)
        val next = NoteMarkup.prepend(base, text)
        val (atLine, atOffset) = caretAfterInsert(text)
        val row = atLine.coerceIn(0, next.lines.lastIndex)
        return Applied(next, row, atOffset.coerceIn(0, next.lines[row].plain().length))
    }

    private fun typeIntoBlank(doc: NoteDoc, text: String): Applied {
        var current = doc
        var ln = 0
        var off = 0
        val parts = text.split('\n')
        parts.forEachIndexed { index, part ->
            val edited = NoteMarkup.editLineText(current, ln, part, null)
            current = edited.doc
            ln = edited.line.coerceIn(0, current.lines.lastIndex)
            off = edited.offset.coerceIn(0, current.lines[ln].plain().length)
            if (index < parts.lastIndex) {
                val split = NoteMarkup.splitLine(current, ln, off)
                current = split.doc
                ln = split.line.coerceIn(0, current.lines.lastIndex)
                off = split.offset.coerceIn(0, current.lines[ln].plain().length)
            }
        }
        return Applied(current, ln, off)
    }
}
