package app.notex.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

object NoteFieldEcho {
    fun commitRawIme(composing: Boolean): Boolean = composing

    /** Mid-word Yandex composition must not rebuild the document (NOTE-IME-059). */
    fun shouldDeferDocCommit(composingNow: Boolean): Boolean = composingNow

    /**
     * Suggestion tap or syllable commit: composition vanished and the
     * buffer text changed (NOTE-IME-066).
     */
    fun isImeSuggestionCommit(prev: TextFieldValue, next: TextFieldValue): Boolean {
        val wasComposing = prev.composition?.takeIf { it.length > 0 } != null
        val nowComposing = next.composition?.takeIf { it.length > 0 } != null
        return wasComposing && !nowComposing && prev.text != next.text
    }

    /**
     * Range for [app.notex.notes.NoteMarkup.edit] after composition ends.
     * Suggestion commits expand to the word start so the prefix is replaced,
     * not left beside the suggestion (NOTE-IME-067).
     */
    fun imeEditSelection(
        prev: TextFieldValue,
        next: TextFieldValue,
        fallback: TextRange,
    ): TextRange {
        if (isImeSuggestionCommit(prev, next)) return wordRange(prev)
        val composing = next.composition?.takeIf { it.length > 0 }
            ?: prev.composition?.takeIf { it.length > 0 }
        return composing ?: fallback
    }

    /**
     * Collapse a duplicated composing prefix when IME appends the suggestion
     * beside the stem: «припривет» / «при привет» → «привет» (NOTE-IME-070).
     */
    fun imeIncomingText(prev: TextFieldValue, next: TextFieldValue): String {
        val incoming = next.text
        if (!isImeSuggestionCommit(prev, next)) return incoming
        val range = wordRange(prev)
        if (range.length < 2) return incoming
        val prefix = prev.text.substring(range.start, range.end)
        val before = prev.text.substring(0, range.start)
        val after = prev.text.substring(range.end)
        if (incoming.length < before.length + after.length) return incoming
        if (!incoming.startsWith(before) || !incoming.endsWith(after)) return incoming
        var mid = incoming.substring(before.length, incoming.length - after.length)
        if (mid.startsWith(prefix) && mid.length > prefix.length) {
            val rest = mid.substring(prefix.length).trimStart()
            if (rest.startsWith(prefix) || prefix.commonPrefixWith(rest).length >= 2) {
                mid = rest
            }
        }
        return before + mid + after
    }

    private fun wordRange(field: TextFieldValue): TextRange {
        val end = (field.composition?.end ?: field.selection.end).coerceIn(0, field.text.length)
        var start = field.composition?.start?.coerceIn(0, end) ?: end
        while (start > 0 && field.text[start - 1].isLetter()) start -= 1
        return TextRange(start, end)
    }

    /**
     * Sync the field with the document chrome.
     *
     * [forceChrome] is the only path that may drop composition when the visual
     * prefix changed (styleEpoch / cycleCheck / Enter chrome). Composition
     * must not rewrite [TextFieldValue] while composing — hang stays on
     * the field via [carryChrome] / [keepChrome] (NOTE-IME-049 / CHECK-CONVERT-006).
     */
    fun bindDocument(
        field: TextFieldValue,
        visual: String,
        styled: AnnotatedString,
        selection: TextRange,
        forceChrome: Boolean = false,
    ): TextFieldValue {
        val coerced = TextRange(
            selection.start.coerceIn(0, styled.length),
            selection.end.coerceIn(0, styled.length),
        )
        val composing = field.composition?.takeIf {
            it.length > 0 && it.start in 0..field.text.length && it.end in 0..field.text.length
        }
        if (field.text != visual) {
            if (forceChrome || composing == null) {
                return TextFieldValue(
                    annotatedString = styled,
                    selection = coerced,
                    composition = null,
                )
            }
            return field
        }
        if (composing != null) {
            if (field.annotatedString.paragraphStyles.isEmpty()) {
                val painted = paintChrome(styled, visual, field.text) ?: return field
                return TextFieldValue(
                    annotatedString = painted,
                    selection = field.selection,
                    composition = composing,
                )
            }
            return field
        }
        if (field.selection != selection) {
            return TextFieldValue(styled, selection, composition = null)
        }
        if (field.annotatedString !== styled) return field.copy(annotatedString = styled)
        return field
    }

    fun keepChrome(next: TextFieldValue, visual: String, styled: AnnotatedString): TextFieldValue {
        if (next.text != visual) return next
        return TextFieldValue(
            annotatedString = styled,
            selection = TextRange(
                next.selection.start.coerceIn(0, styled.length),
                next.selection.end.coerceIn(0, styled.length),
            ),
            composition = next.composition,
        )
    }

    /**
     * Display hang/spans for the current IME buffer without rewriting it.
     * Used by [NoteChromeTransform] so composition can be `field = next`.
     */
    fun paintChrome(styled: AnnotatedString, visual: String, layoutText: String): AnnotatedString? {
        if (layoutText.isEmpty()) return null
        if (layoutText == visual) return styled
        if (styled.paragraphStyles.isEmpty() && styled.spanStyles.isEmpty()) return null
        val shift = NoteListGutters.align(visual, layoutText)
        if (!shift.ready) return null
        return remapAnnotated(styled, layoutText, shift)
    }

    /**
     * Composition keeps IME text/selection/composition (NOTE-IME-059) and
     * remaps hang from the document chrome onto that buffer so list wrap
     * does not snap to Body. Prefer [styled]/[visual] from the doc — the
     * previous field may already have lost hang after a raw IME frame.
     */
    fun carryChrome(styled: AnnotatedString, visual: String, next: TextFieldValue): TextFieldValue {
        val composing = next.composition?.takeIf {
            it.length > 0 && it.start in 0..next.text.length && it.end in 0..next.text.length
        } ?: return next
        val painted = paintChrome(styled, visual, next.text) ?: return next
        return TextFieldValue(
            annotatedString = painted,
            selection = next.selection,
            composition = composing,
        )
    }

    fun carryChrome(prev: TextFieldValue, next: TextFieldValue): TextFieldValue =
        carryChrome(prev.annotatedString, prev.text, next)

    private fun remapAnnotated(
        old: AnnotatedString,
        newText: String,
        shift: LayoutShift,
    ): AnnotatedString? {
        val builder = AnnotatedString.Builder(newText)
        var copied = 0
        old.paragraphStyles.forEach { range ->
            val mapped = remapRange(range.start, range.end, shift, newText.length) ?: return@forEach
            builder.addStyle(range.item, mapped.first, mapped.last + 1)
            copied += 1
        }
        old.spanStyles.forEach { range ->
            val mapped = remapRange(range.start, range.end, shift, newText.length) ?: return@forEach
            builder.addStyle(range.item, mapped.first, mapped.last + 1)
            copied += 1
        }
        if (copied == 0) return null
        return builder.toAnnotatedString()
    }

    private fun remapRange(start: Int, end: Int, shift: LayoutShift, newLen: Int): IntRange? {
        if (end <= start) return null
        val from = NoteListGutters.mapOffset(start, shift, newLen) ?: return null
        val toLast = NoteListGutters.mapOffset((end - 1).coerceAtLeast(start), shift, newLen) ?: return null
        val to = (toLast + 1).coerceAtMost(newLen)
        if (from >= to) return null
        return from until to
    }

    /**
     * Keep the IME buffer when the document visual still matches what
     * the keyboard sent. Rewriting the field and dropping composition
     * is what made letters slip on Yandex Keyboard.
     */
    fun afterEdit(
        next: TextFieldValue,
        rendered: String,
        styled: AnnotatedString,
        cursor: Int,
    ): TextFieldValue {
        val composing = next.composition?.takeIf {
            it.length > 0 && it.start in 0..next.text.length && it.end in 0..next.text.length
        }
        if (rendered == next.text && composing != null) {
            val at = cursor.coerceIn(0, next.text.length)
            return keepChrome(
                next.copy(selection = TextRange(at), composition = composing),
                rendered,
                styled,
            )
        }
        return TextFieldValue(
            annotatedString = styled,
            selection = TextRange(cursor.coerceIn(0, styled.length)),
            composition = null,
        )
    }
}

/**
 * Hang and list chrome on the display only. The IME buffer stays [TextFieldValue]
 * as the keyboard sent it (NOTE-IME-059).
 */
class NoteChromeTransform(
    private val styled: AnnotatedString,
    private val visual: String,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val painted = NoteFieldEcho.paintChrome(styled, visual, text.text) ?: text
        return TransformedText(painted, OffsetMapping.Identity)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NoteChromeTransform) return false
        return visual == other.visual && styled == other.styled
    }

    override fun hashCode(): Int = 31 * visual.hashCode() + styled.hashCode()
}
