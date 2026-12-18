package app.notex.notes

enum class NoteMark { Bold, Italic, Underline, Strike, Code }

enum class NoteLineKind { Body, Bullet, Number, Check, Heading2, Heading3, Mono, Quote }

data class NoteStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val href: String = "",
)

data class NoteRun(val text: String, val style: NoteStyle = NoteStyle())

data class NoteLine(
    val kind: NoteLineKind = NoteLineKind.Body,
    val checked: Boolean = false,
    val runs: List<NoteRun> = emptyList(),
    val indent: Int = 0,
)

data class NoteDoc(val lines: List<NoteLine>)

sealed class NoteBlock {
    data class Text(val doc: NoteDoc) : NoteBlock()
    data class Image(val name: String, val alt: String = "") : NoteBlock()
    data class Table(val header: List<List<NoteRun>>, val rows: List<List<List<NoteRun>>>) : NoteBlock()
    data object Rule : NoteBlock()
}

data class NotePage(val blocks: List<NoteBlock>)

data class NoteCaret(val line: Int, val offset: Int)

data class NoteEdit(val doc: NoteDoc, val cursor: Int)

data class LineCaret(val doc: NoteDoc, val line: Int, val offset: Int)

data class NoteSpan(val start: Int, val end: Int, val style: NoteStyle)

object NoteMarkup {
    const val LIST_PAD = "\u2003"
    const val LIST_GUTTER = LIST_PAD + LIST_PAD
    const val LIST_INSET = LIST_PAD
    const val LIST_NEST = LIST_PAD

    fun isGutterChar(ch: Char): Boolean =
        ch == ' ' || ch == '\u2003' || ch == '\u2007' || ch == '\u00A0'
    const val BODY_LINE_HEIGHT_SP = 24
    const val LIST_LINE_HEIGHT_SP = 24
    const val LIST_BLOCK_LINE_HEIGHT_SP = 32
    /** Extra space on the list↔body break only. 24 + 8 = 32 join, wraps stay 24. */
    const val LIST_JUNCTION_GAP_SP = 8
    const val BULLET_DIAMETER_DP = 6.5f
    const val NOTE_TEXT_SIZE_MIN = 14
    const val NOTE_TEXT_SIZE_DEFAULT = 17
    const val NOTE_TEXT_SIZE_MAX = 22
    const val QUOTE_INDENT_EM = 2
    private val BARE_URL = Regex("""https?://[^\s<>"'\)\]»]+""", RegexOption.IGNORE_CASE)

    fun scaledSp(textSp: Int, atDefault: Int): Float =
        textSp * atDefault / NOTE_TEXT_SIZE_DEFAULT.toFloat()

    private val fileName = Regex("^[A-Za-z0-9._-]+$")
    private val imageLine = Regex("^!\\[(.*?)]\\((.+?)\\)\\s*$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{3,}:?\\s*(\\|\\s*:?-{3,}:?\\s*)+\\|?\\s*$")
    private val ruleLine = Regex("^\\s*(-{3,}|\\*{3,}|_{3,})\\s*$")

    fun parse(raw: String): NotePage {
        if (raw.isEmpty()) return blankPage()
        val rows = raw.split('\n')
        val blocks = mutableListOf<NoteBlock>()
        val text = mutableListOf<NoteLine>()
        fun flushText() {
            while (text.isNotEmpty() && text.last().isBlankBody()) text.removeAt(text.lastIndex)
            if (text.isNotEmpty()) {
                blocks += NoteBlock.Text(NoteDoc(text.toList()))
                text.clear()
            }
        }
        var i = 0
        while (i < rows.size) {
            if (rows[i].isBlank()) {
                // Keep one empty Body between text lines so two lists stay apart
                // after save/reload. Leading blanks before any content are skipped.
                if (text.isNotEmpty() && !text.last().isBlankBody()) {
                    text += NoteLine()
                }
                i += 1
                continue
            }
            val table = readTable(rows, i)
            if (table != null) {
                flushText()
                blocks += table.first
                i = table.second
                continue
            }
            if (ruleLine.matches(rows[i]) && !rows[i].contains('|')) {
                flushText()
                blocks += NoteBlock.Rule
                i += 1
                continue
            }
            val image = readImage(rows[i])
            if (image != null) {
                flushText()
                blocks += image
                i += 1
                continue
            }
            val fence = readFence(rows, i)
            if (fence != null) {
                text += fence.first
                i = fence.second
                continue
            }
            text += parseLine(rows[i])
            i += 1
        }
        flushText()
        if (blocks.isEmpty()) return blankPage()
        return NotePage(blocks)
    }

    fun canonical(raw: String): String = serialize(parse(raw)).trimStart().trimEnd('\n')

    fun serialize(page: NotePage): String {
        if (page.blocks.isEmpty()) return ""
        val parts = page.blocks.mapNotNull { block ->
            when (block) {
                is NoteBlock.Text -> serialize(block.doc).takeIf { it.isNotEmpty() }
                is NoteBlock.Image -> {
                    val alt = block.alt.replace("]", "\\]")
                    "![${alt}](${block.name})"
                }
                is NoteBlock.Table -> serializeTable(block)
                is NoteBlock.Rule -> "---"
            }
        }
        if (parts.isEmpty()) return ""
        return parts.joinToString("\n\n") + "\n"
    }

    fun serialize(doc: NoteDoc): String {
        if (doc.lines.isEmpty()) return ""
        if (doc.lines.size == 1 && doc.lines[0].kind == NoteLineKind.Body && doc.lines[0].plain().isEmpty()) return ""
        val out = StringBuilder()
        var i = 0
        while (i < doc.lines.size) {
            val line = doc.lines[i]
            if (line.kind == NoteLineKind.Mono) {
                val chunk = mutableListOf(line)
                var j = i + 1
                while (j < doc.lines.size && doc.lines[j].kind == NoteLineKind.Mono) {
                    chunk += doc.lines[j]
                    j += 1
                }
                if (out.isNotEmpty()) out.append('\n')
                out.append("```\n")
                chunk.forEach { row -> out.append(row.plain()).append('\n') }
                out.append("```")
                i = j
                continue
            }
            if (out.isNotEmpty()) out.append('\n')
            val pad = "  ".repeat(line.indent.coerceIn(0, 3))
            val prefix = when (line.kind) {
                NoteLineKind.Body -> ""
                NoteLineKind.Heading2 -> "## "
                NoteLineKind.Heading3 -> "### "
                NoteLineKind.Bullet -> "- "
                NoteLineKind.Number -> "${numberFor(doc, i)}. "
                NoteLineKind.Check -> if (line.checked) "- [x] " else "- [ ] "
                NoteLineKind.Mono -> ""
                NoteLineKind.Quote -> "> "
            }
            out.append(pad).append(prefix).append(serializeRuns(line.runs))
            i += 1
        }
        return out.toString()
    }

    fun plain(raw: String): String = visualPage(parse(raw))

    fun visualPage(page: NotePage): String = buildString {
        page.blocks.forEachIndexed { index, block ->
            if (index > 0) append('\n')
            when (block) {
                is NoteBlock.Text -> append(readable(block.doc))
                is NoteBlock.Image -> append(block.alt.ifBlank { block.name })
                is NoteBlock.Table -> {
                    val cells = (listOf(block.header) + block.rows).flatten()
                    append(cells.joinToString(" · ") { it.plain().ifBlank { " " } })
                }
                is NoteBlock.Rule -> {}
            }
        }
    }

    fun spans(doc: NoteDoc): List<NoteSpan> {
        val out = mutableListOf<NoteSpan>()
        var pos = 0
        doc.lines.forEachIndexed { index, line ->
            if (index > 0) pos += 1
            pos += prefix(doc, index).length
            val lineStart = pos
            for (run in line.runs) {
                if (run.text.isNotEmpty() && run.style != NoteStyle()) {
                    out += NoteSpan(pos, pos + run.text.length, run.style)
                }
                pos += run.text.length
            }
            val heading = when (line.kind) {
                NoteLineKind.Heading2 -> NoteStyle(bold = true)
                NoteLineKind.Heading3 -> NoteStyle(bold = true)
                NoteLineKind.Mono -> NoteStyle(code = true)
                NoteLineKind.Quote -> NoteStyle(italic = true)
                else -> null
            }
            if (heading != null && pos > lineStart) {
                out += NoteSpan(lineStart, pos, heading)
            }
            findBareUrls(line.plain()).forEach { hit ->
                val from = lineStart + hit.start
                val to = lineStart + hit.end
                val overlaps = out.any { span ->
                    span.style.href.isNotBlank() && span.start < to && from < span.end
                }
                if (!overlaps) out += NoteSpan(from, to, NoteStyle(href = hit.style.href))
            }
        }
        return out
    }

    fun hrefAt(doc: NoteDoc, visualOffset: Int): String? =
        spans(doc).lastOrNull { span ->
            span.style.href.isNotBlank() && visualOffset in span.start until span.end
        }?.style?.href

    fun fromPlain(text: String): String = serialize(
        NotePage(
            listOf(
                NoteBlock.Text(
                    NoteDoc(
                        text.split('\n').map { line ->
                            NoteLine(runs = if (line.isEmpty()) emptyList() else listOf(NoteRun(line)))
                        },
                    ),
                ),
            ),
        ),
    )

    fun appendPlain(existing: String, addition: String): String {
        val base = parse(existing)
        val extra = parse(fromPlain(addition))
        if (base.blocks.all { it is NoteBlock.Text && it.doc.lines.all { line -> line.isBlankBody() } }) {
            return serialize(extra)
        }
        return serialize(NotePage(base.blocks + extra.blocks))
    }

    fun visual(doc: NoteDoc): String = buildString {
        doc.lines.forEachIndexed { index, line ->
            if (index > 0) append('\n')
            append(prefix(doc, index))
            append(line.plain())
        }
    }

    fun prefixLength(doc: NoteDoc, index: Int): Int = prefix(doc, index).length

    fun indentWidth(line: NoteLine): Int = LIST_NEST.repeat(line.indent.coerceIn(0, 3)).length

    fun isListKind(kind: NoteLineKind): Boolean =
        kind == NoteLineKind.Bullet || kind == NoteLineKind.Number || kind == NoteLineKind.Check

    fun listInsetWidth(line: NoteLine): Int =
        if (isListKind(line.kind)) LIST_INSET.length + indentWidth(line) else 0

    data class ListBlockEdge(val first: Boolean, val last: Boolean)

    fun listBlockEdge(doc: NoteDoc, index: Int): ListBlockEdge {
        val line = doc.lines.getOrNull(index) ?: return ListBlockEdge(false, false)
        if (!isListKind(line.kind)) return ListBlockEdge(false, false)
        val prev = doc.lines.getOrNull(index - 1)
        val next = doc.lines.getOrNull(index + 1)
        return ListBlockEdge(
            first = prev == null || !isListKind(prev.kind),
            last = next == null || !isListKind(next.kind),
        )
    }

    data class ParagraphPad(val extraAbove: Boolean, val extraBelow: Boolean) {
        val any: Boolean get() = extraAbove || extraBelow
    }

    fun paragraphPad(doc: NoteDoc, index: Int): ParagraphPad {
        val line = doc.lines.getOrNull(index) ?: return ParagraphPad(false, false)
        if (isListKind(line.kind) || line.isBlankBody()) return ParagraphPad(false, false)
        val prev = neighborLine(doc, index, -1)
        val next = neighborLine(doc, index, 1)
        return ParagraphPad(
            extraAbove = prev != null && isListKind(prev.kind),
            extraBelow = next != null && isListKind(next.kind),
        )
    }

    private fun neighborLine(doc: NoteDoc, index: Int, step: Int): NoteLine? {
        var i = index + step
        while (i in doc.lines.indices) {
            val line = doc.lines[i]
            if (!line.isBlankBody()) return line
            i += step
        }
        return null
    }

    fun paragraphPadHeightSp(pad: ParagraphPad): Int =
        if (pad.any) LIST_BLOCK_LINE_HEIGHT_SP else LIST_LINE_HEIGHT_SP

    fun listParagraphHeightSp(edge: ListBlockEdge): Int =
        if (edge.first || edge.last) LIST_BLOCK_LINE_HEIGHT_SP else LIST_LINE_HEIGHT_SP

    fun listLabel(doc: NoteDoc, index: Int): String? {
        val line = doc.lines.getOrNull(index) ?: return null
        return when (line.kind) {
            NoteLineKind.Bullet -> "•"
            NoteLineKind.Number -> "${numberFor(doc, index)}."
            else -> null
        }
    }

    fun mapCaret(old: NoteDoc, next: NoteDoc, visual: Int): Int {
        if (next.lines.isEmpty()) return 0
        val spot = spotAt(old, visual)
        val line = spot.line.coerceIn(0, next.lines.lastIndex)
        val offset = spot.offset.coerceIn(0, next.lines[line].plain().length)
        return caretVisual(next, NoteCaret(line, offset))
    }

    fun snapCaret(doc: NoteDoc, visual: Int): Int {
        val spot = spotAt(doc, visual)
        return if (spot.inPrefix) caretVisual(doc, NoteCaret(spot.line, 0))
        else visual.coerceIn(0, this.visual(doc).length)
    }

    fun caretAtTappedLineEnd(doc: NoteDoc, visual: Int): Int {
        if (doc.lines.isEmpty()) return 0
        return caretAtLineEnd(doc, spotAt(doc, visual).line)
    }

    fun caretAtLastLineEnd(doc: NoteDoc): Int {
        if (doc.lines.isEmpty()) return 0
        return caretAtLineEnd(doc, doc.lines.lastIndex)
    }

    fun caretAtLineEnd(doc: NoteDoc, line: Int): Int {
        if (doc.lines.isEmpty()) return 0
        val index = line.coerceIn(0, doc.lines.lastIndex)
        return caretVisual(doc, NoteCaret(index, doc.lines[index].plain().length))
    }

    fun visualOffset(doc: NoteDoc, line: Int, localOffset: Int): Int {
        if (doc.lines.isEmpty()) return 0
        val index = line.coerceIn(0, doc.lines.lastIndex)
        return caretVisual(doc, NoteCaret(index, localOffset))
    }

    fun lineIndexAt(doc: NoteDoc, visual: Int): Int =
        if (doc.lines.isEmpty()) 0 else spotAt(doc, visual).line

    fun localOffsetAt(doc: NoteDoc, visual: Int): Int =
        if (doc.lines.isEmpty()) 0 else spotAt(doc, visual).offset

    fun hrefInLine(line: NoteLine, localOffset: Int): String? {
        if (localOffset < 0) return null
        return lineLinks(line).firstOrNull { localOffset in it.start until it.end }?.style?.href
    }

    fun findBareUrls(text: String): List<NoteSpan> {
        if (text.isEmpty()) return emptyList()
        val found = mutableListOf<NoteSpan>()
        BARE_URL.findAll(text).forEach { match ->
            val href = match.value.trimEnd('.', ',', ';', ':', ')', ']')
            if (href.length < 8) return@forEach
            found += NoteSpan(match.range.first, match.range.first + href.length, NoteStyle(href = href))
        }
        return found
    }

    fun lineLinks(line: NoteLine): List<NoteSpan> {
        val text = line.plain()
        if (text.isEmpty()) return emptyList()
        val marked = BooleanArray(text.length)
        val out = mutableListOf<NoteSpan>()
        var pos = 0
        for (run in line.runs) {
            val end = pos + run.text.length
            if (run.style.href.isNotBlank() && run.text.isNotEmpty()) {
                out += NoteSpan(pos, end, run.style)
                for (i in pos until end.coerceAtMost(marked.size)) marked[i] = true
            }
            pos = end
        }
        findBareUrls(text).forEach { hit ->
            val overlap = (hit.start until hit.end).any { it in marked.indices && marked[it] }
            if (!overlap) out += hit
        }
        return out
    }

    /**
     * Body text that is only a markdown number marker: `1.` or `1. item`.
     * `1.5` and `see 1. item` do not match. The returned string is the item
     * text after the marker; empty when the user has only typed the marker.
     */
    fun typedNumberRemainder(plain: String): String? {
        val match = TYPED_NUMBER.matchEntire(plain) ?: return null
        return match.groups[2]?.value ?: ""
    }

    /**
     * Replace the plain text of one line. Kind stays put, except a body line
     * that the user just typed as `1.` / `1. text` becomes a numbered item.
     * Newlines are stripped — use [splitLine] for Enter.
     */
    fun editLineText(
        doc: NoteDoc,
        lineIndex: Int,
        newPlain: String,
        typing: NoteStyle?,
    ): LineCaret {
        if (doc.lines.isEmpty()) {
            val text = normalizeBreaks(newPlain).replace("\n", "")
            val next = NoteDoc(
                listOf(
                    NoteLine(runs = if (text.isEmpty()) emptyList() else listOf(NoteRun(text, typing ?: NoteStyle()))),
                ),
            )
            return promoteTypedNumber(LineCaret(next, 0, text.length))
        }
        val index = lineIndex.coerceIn(0, doc.lines.lastIndex)
        val line = doc.lines[index]
        var incoming = normalizeBreaks(newPlain).replace("\n", "")
        val old = line.plain()
        // The space in "1. item" is the marker, not the first character of the item.
        if (line.kind == NoteLineKind.Number && old.isEmpty() &&
            (incoming.startsWith(' ') || incoming.startsWith('\t'))
        ) {
            incoming = incoming.drop(1)
        }
        if (incoming == old) return LineCaret(doc, index, incoming.length)
        // Pass a collapsed caret at the end of the old plain text — not a full-line
        // selection. Claiming (0, old.length) makes resolve() treat every keystroke as a
        // whole-line replace and parks the caret at the end of list items.
        val temp = NoteDoc(listOf(line.copy(kind = NoteLineKind.Body, checked = false, indent = 0)))
        val edited = edit(temp, old.length, old.length, incoming, typing)
        val newRuns = edited.doc.lines.firstOrNull()?.runs.orEmpty()
        val lines = doc.lines.toMutableList()
        lines[index] = line.copy(runs = newRuns)
        val next = NoteDoc(lines)
        val caret = edited.cursor.coerceIn(0, lines[index].plain().length)
        return promoteTypedNumber(LineCaret(next, index, caret))
    }

    private val TYPED_NUMBER = Regex("""^(\d{1,9})\.(?:[ \t](.*))?$""")

    private fun promoteTypedNumber(caret: LineCaret): LineCaret {
        val line = caret.doc.lines.getOrNull(caret.line) ?: return caret
        if (line.kind != NoteLineKind.Body) return caret
        val plain = line.plain()
        val remainder = typedNumberRemainder(plain) ?: return caret
        val prefix = plain.length - remainder.length
        val lines = caret.doc.lines.toMutableList()
        lines[caret.line] = line.copy(
            kind = NoteLineKind.Number,
            checked = false,
            runs = dropPlainPrefix(line.runs, prefix),
        )
        val offset = (caret.offset - prefix).coerceIn(0, remainder.length)
        return LineCaret(NoteDoc(lines), caret.line, offset)
    }

    private fun dropPlainPrefix(runs: List<NoteRun>, count: Int): List<NoteRun> {
        if (count <= 0) return runs
        var left = count
        val out = ArrayList<NoteRun>(runs.size)
        for (run in runs) {
            if (left <= 0) {
                out += run
            } else if (run.text.length <= left) {
                left -= run.text.length
            } else {
                val kept = run.text.substring(left)
                left = 0
                if (kept.isNotEmpty()) out += run.copy(text = kept)
            }
        }
        return out
    }

    fun splitLine(doc: NoteDoc, lineIndex: Int, localOffset: Int): LineCaret {
        if (doc.lines.isEmpty()) {
            return LineCaret(NoteDoc(listOf(NoteLine(), NoteLine())), 1, 0)
        }
        val index = lineIndex.coerceIn(0, doc.lines.lastIndex)
        val vis = visualOffset(doc, index, localOffset)
        val old = visual(doc)
        val incoming = old.substring(0, vis) + "\n" + old.substring(vis)
        val edited = edit(doc, vis, vis, incoming, null)
        val spot = spotAt(edited.doc, edited.cursor)
        return LineCaret(edited.doc, spot.line, spot.offset)
    }

    fun backspaceAtLineStart(doc: NoteDoc, lineIndex: Int): LineCaret {
        if (doc.lines.isEmpty()) return LineCaret(doc, 0, 0)
        val index = lineIndex.coerceIn(0, doc.lines.lastIndex)
        val line = doc.lines[index]
        if (line.indent > 0) {
            val lines = doc.lines.toMutableList()
            lines[index] = line.copy(indent = line.indent - 1)
            return LineCaret(NoteDoc(lines), index, 0)
        }
        if (isListKind(line.kind)) {
            val lines = doc.lines.toMutableList()
            lines[index] = line.copy(kind = NoteLineKind.Body, checked = false)
            return LineCaret(NoteDoc(lines), index, 0)
        }
        if (index == 0) return LineCaret(doc, 0, 0)
        val prev = doc.lines[index - 1]
        val caret = prev.plain().length
        val lines = doc.lines.toMutableList()
        lines[index - 1] = prev.copy(runs = prev.runs + line.runs)
        lines.removeAt(index)
        return LineCaret(NoteDoc(lines), index - 1, caret)
    }

    fun listHangEm(doc: NoteDoc, index: Int): Int {
        val line = doc.lines.getOrNull(index) ?: return 0
        if (!isListKind(line.kind)) return 0
        return prefixLength(doc, index)
    }

    data class ListParagraphSpec(
        val hangEm: Int,
        val firstLineEm: Int,
        val restLineEm: Int,
        val lineHeightSp: Int,
        val extraItemGap: Boolean,
        val ownLineHeight: Boolean,
    )

    fun listParagraphSpec(doc: NoteDoc, index: Int): ListParagraphSpec? {
        val hang = listHangEm(doc, index)
        if (hang <= 0) return null
        return ListParagraphSpec(
            hangEm = hang,
            firstLineEm = 0,
            restLineEm = hang,
            lineHeightSp = LIST_LINE_HEIGHT_SP,
            extraItemGap = false,
            ownLineHeight = false,
        )
    }

    data class LineRange(val start: Int, val contentEnd: Int, val styleEnd: Int)

    fun lineRange(doc: NoteDoc, index: Int): LineRange {
        var pos = 0
        doc.lines.forEachIndexed { i, line ->
            if (i > 0) pos += 1
            val start = pos
            val contentEnd = pos + prefixLength(doc, i) + line.plain().length
            if (i == index) {
                val styleEnd = if (i < doc.lines.lastIndex) contentEnd + 1 else contentEnd
                return LineRange(start, contentEnd, styleEnd)
            }
            pos = contentEnd
        }
        return LineRange(0, 0, 0)
    }

    fun paragraphChromeRange(doc: NoteDoc, index: Int): IntRange? {
        val line = doc.lines.getOrNull(index) ?: return null
        if (line.isBlankBody()) return null
        if (!needsContentParagraphChrome(doc, index, line)) return null
        val range = lineRange(doc, index)
        val end = if (junctionBreakRange(doc, index) != null || listItemBreakRange(doc, index) != null) {
            range.contentEnd
        } else {
            range.styleEnd
        }
        if (end <= range.start) return null
        return range.start until end
    }

    /**
     * The `\n` between two list items. It must not keep the item's 24sp
     * lineHeight — that empty line is the extra gap between bullets.
     */
    fun listItemBreakRange(doc: NoteDoc, index: Int): IntRange? {
        val line = doc.lines.getOrNull(index) ?: return null
        val next = doc.lines.getOrNull(index + 1) ?: return null
        if (!isListKind(line.kind) || !isListKind(next.kind)) return null
        if (junctionBreakRange(doc, index) != null) return null
        val range = lineRange(doc, index)
        if (range.styleEnd <= range.contentEnd) return null
        return range.contentEnd until range.styleEnd
    }

    /**
     * The `\n` after this line, when it is the list↔body join. Styled with
     * [LIST_JUNCTION_GAP_SP] so wrap lines of the neighbor stay 24.
     */
    fun junctionBreakRange(doc: NoteDoc, index: Int): IntRange? {
        val range = lineRange(doc, index)
        if (range.styleEnd <= range.contentEnd) return null
        if (paragraphPad(doc, index).extraBelow) return range.contentEnd until range.styleEnd
        val next = index + 1
        if (next in doc.lines.indices && paragraphPad(doc, next).extraAbove) {
            return range.contentEnd until range.styleEnd
        }
        return null
    }

    fun junctionGapSp(doc: NoteDoc, index: Int): Int =
        if (junctionBreakRange(doc, index) != null) LIST_JUNCTION_GAP_SP else 0

    /**
     * Hang / quote / indent on the line's glyphs. Pad-only Body has no content
     * chrome: 32 join lives on [junctionBreakRange], not as lineHeight 32 on wraps.
     */
    fun needsContentParagraphChrome(
        doc: NoteDoc,
        index: Int,
        line: NoteLine = doc.lines[index],
    ): Boolean {
        if (listHangEm(doc, index) > 0) return true
        if (line.kind == NoteLineKind.Quote) return true
        if (line.kind == NoteLineKind.Body && line.indent > 0) return true
        return false
    }

    /**
     * Per-line ParagraphStyle only when indent or the 32sp list junction
     * actually differ from the field TextStyle. Plain Body inherits 24sp;
     * giving every line its own paragraph is what made Enter bounce neighbors.
     */
    fun needsParagraphChrome(doc: NoteDoc, index: Int, line: NoteLine = doc.lines[index]): Boolean {
        if (paragraphPad(doc, index).any) return true
        return needsContentParagraphChrome(doc, index, line)
    }

    fun normalizeBreaks(text: String): String =
        text.replace("\r\n", "\n").replace('\u2029', '\n').replace('\u2028', '\n')

    fun edit(doc: NoteDoc, selectionStart: Int, selectionEnd: Int, newText: String, typing: NoteStyle?): NoteEdit {
        val old = visual(doc)
        val incoming = normalizeBreaks(newText)
        val selStart = selectionStart.coerceIn(0, old.length)
        val selEnd = selectionEnd.coerceIn(0, old.length)
        if (incoming == old) return NoteEdit(doc, selEnd)
        var (delStart, delEnd, insert) = resolve(old, incoming, selStart, selEnd) ?: diff(old, incoming)
        val corrected = autocompleteReplace(old, delStart, delEnd, insert)
        delStart = corrected.first
        delEnd = corrected.second
        insert = normalizeBreaks(corrected.third)
        val spot = spotAt(doc, delStart)
        if (delStart == delEnd && spot.inPrefix) {
            val after = geoms(doc)[spot.line].let { it.vis + it.prefix }
            delStart = after
            delEnd = after
        }
        val listEdit = listEnter(doc, delStart, delEnd, insert)
        if (listEdit != null) return listEdit
        val listDelete = listDelete(doc, delStart, delEnd, insert)
        if (listDelete != null) return listDelete
        val style = typing ?: styleBefore(doc, delStart)
        val pieces = pieces(doc)
        val out = ArrayList<Piece>(pieces.size + insert.length)
        var vis = 0
        var inserted = false
        var caret = NoteCaret(0, 0)
        var running = NoteCaret(0, 0)
        var glyphsOnLine = false
        fun push(piece: Piece, mark: Boolean = false) {
            when (piece) {
                is Piece.Break -> {
                    out += piece
                    running = NoteCaret(running.line + 1, 0)
                    glyphsOnLine = false
                }
                is Piece.Glyph -> {
                    out += piece
                    running = running.copy(offset = running.offset + 1)
                    glyphsOnLine = true
                }
                is Piece.Prefix -> if (!glyphsOnLine) out += piece
            }
            if (mark) caret = running
        }
        fun emit() {
            if (inserted) return
            inserted = true
            insert.forEach { ch ->
                if (ch == '\n' || ch == '\u2028' || ch == '\u2029') push(Piece.Break) else push(Piece.Glyph(ch, style))
            }
            caret = running
        }
        for (piece in pieces) {
            val next = vis + piece.width
            val overlaps = delStart < delEnd && vis < delEnd && next > delStart
            when {
                !overlaps && next <= delStart -> push(piece)
                !overlaps && vis >= delEnd -> {
                    emit()
                    push(piece)
                }
                overlaps -> if (!inserted && delStart <= next) emit()
            }
            vis = next
        }
        if (!inserted) emit()
        val nextDoc = fromPieces(out)
        return NoteEdit(nextDoc, caretVisual(nextDoc, caret))
    }

    fun toggleMark(doc: NoteDoc, start: Int, end: Int, mark: NoteMark): NoteDoc {
        val regions = regions(doc, start, end)
        if (regions.isEmpty()) return doc
        val turnOff = regions.all { (index, range) -> range.all { chars(doc.lines[index], it, mark) } }
        val lines = doc.lines.mapIndexed { index, line ->
            val range = regions[index] ?: return@mapIndexed line
            line.copy(runs = mapRange(line.runs, range.first, range.last + 1) { style ->
                if (turnOff) setMark(style, mark, false) else setMark(style, mark, true)
            })
        }
        return NoteDoc(lines)
    }

    fun toggleList(doc: NoteDoc, start: Int, end: Int, kind: NoteLineKind): Pair<NoteDoc, Int> {
        val range = lineRange(doc, start, end)
        val all = range.all { doc.lines[it].kind == kind }
        val lines = doc.lines.mapIndexed { index, line ->
            if (index !in range) line
            else if (all) line.copy(kind = NoteLineKind.Body, checked = false)
            else line.copy(kind = kind, checked = false)
        }
        val next = NoteDoc(lines)
        return next to caretVisual(next, NoteCaret(spotAt(doc, minOf(start, end)).line, spotAt(doc, minOf(start, end)).offset))
    }

    fun cycleCheck(doc: NoteDoc, start: Int, end: Int): Pair<NoteDoc, Int> {
        val range = lineRange(doc, start, end)
        val linesIn = range.map { doc.lines[it] }
        val nextKind = when {
            linesIn.any { it.kind != NoteLineKind.Check } -> CheckStep.Unchecked
            linesIn.all { !it.checked } -> CheckStep.Checked
            else -> CheckStep.Body
        }
        val lines = doc.lines.mapIndexed { index, line ->
            if (index !in range) line
            else when (nextKind) {
                CheckStep.Unchecked -> line.copy(kind = NoteLineKind.Check, checked = false)
                CheckStep.Checked -> line.copy(kind = NoteLineKind.Check, checked = true)
                CheckStep.Body -> line.copy(kind = NoteLineKind.Body, checked = false)
            }
        }
        val next = NoteDoc(lines)
        val spot = spotAt(doc, minOf(start, end))
        return next to caretVisual(next, NoteCaret(spot.line, spot.offset))
    }

    fun toggleCheckAt(doc: NoteDoc, visual: Int): NoteDoc? {
        val spot = spotAt(doc, visual)
        if (!spot.inPrefix) return null
        return toggleCheckLine(doc, spot.line)
    }

    fun toggleCheckLine(doc: NoteDoc, line: Int): NoteDoc? {
        val row = doc.lines.getOrNull(line) ?: return null
        if (row.kind != NoteLineKind.Check) return null
        val lines = doc.lines.toMutableList()
        lines[line] = row.copy(checked = !row.checked)
        return NoteDoc(lines)
    }

    fun setParagraphKind(doc: NoteDoc, start: Int, end: Int, kind: NoteLineKind): Pair<NoteDoc, Int> {
        val range = lineRange(doc, start, end)
        val lines = doc.lines.mapIndexed { index, line ->
            if (index !in range) line
            else line.copy(
                kind = kind,
                checked = kind == NoteLineKind.Check && line.checked,
                indent = when (kind) {
                    NoteLineKind.Heading2, NoteLineKind.Heading3, NoteLineKind.Mono -> 0
                    else -> line.indent
                },
            )
        }
        val next = NoteDoc(lines)
        val spot = spotAt(doc, minOf(start, end))
        return next to caretVisual(next, NoteCaret(spot.line, spot.offset))
    }

    fun insertChecklistAtEnd(doc: NoteDoc): Pair<NoteDoc, Int> {
        val lines = doc.lines.ifEmpty { listOf(NoteLine()) }
        val last = lines.last()
        val nextLines = when {
            last.kind == NoteLineKind.Check && last.plain().isEmpty() -> lines
            last.kind == NoteLineKind.Body && last.plain().isEmpty() ->
                lines.dropLast(1) + last.copy(kind = NoteLineKind.Check, checked = false)
            else -> lines + NoteLine(NoteLineKind.Check)
        }
        val next = NoteDoc(nextLines)
        return next to caretAtLastLineEnd(next)
    }

    fun insertChecklistAtEnd(page: NotePage): Pair<NotePage, Int> {
        val ensured = ensureTrailingText(page)
        val index = ensured.blocks.indexOfLast { it is NoteBlock.Text }.coerceAtLeast(0)
        val doc = (ensured.blocks.getOrNull(index) as? NoteBlock.Text)?.doc ?: blank()
        val (next, _) = insertChecklistAtEnd(doc)
        return replaceText(ensured, index, next) to index
    }

    fun cycleHeading(doc: NoteDoc, start: Int, end: Int): Pair<NoteDoc, Int> {
        val range = lineRange(doc, start, end)
        val nextKind = when {
            range.all { doc.lines[it].kind == NoteLineKind.Heading2 } -> NoteLineKind.Heading3
            range.all { doc.lines[it].kind == NoteLineKind.Heading3 } -> NoteLineKind.Body
            else -> NoteLineKind.Heading2
        }
        val lines = doc.lines.mapIndexed { index, line ->
            if (index !in range) line
            else line.copy(kind = nextKind, checked = false, indent = 0)
        }
        val next = NoteDoc(lines)
        return next to caretVisual(next, NoteCaret(spotAt(doc, minOf(start, end)).line, spotAt(doc, minOf(start, end)).offset))
    }

    fun toggleMono(doc: NoteDoc, start: Int, end: Int): Pair<NoteDoc, Int> {
        val range = lineRange(doc, start, end)
        val all = range.all { doc.lines[it].kind == NoteLineKind.Mono }
        val lines = doc.lines.mapIndexed { index, line ->
            if (index !in range) line
            else line.copy(
                kind = if (all) NoteLineKind.Body else NoteLineKind.Mono,
                checked = false,
                indent = 0,
            )
        }
        val next = NoteDoc(lines)
        return next to caretVisual(next, NoteCaret(spotAt(doc, minOf(start, end)).line, spotAt(doc, minOf(start, end)).offset))
    }

    fun indentable(kind: NoteLineKind): Boolean =
        kind == NoteLineKind.Body || isListKind(kind)

    fun canChangeIndent(doc: NoteDoc, start: Int, end: Int, delta: Int): Boolean {
        val range = lineRange(doc, start, end)
        return range.any { index ->
            val line = doc.lines[index]
            indentable(line.kind) && (line.indent + delta).coerceIn(0, 3) != line.indent
        }
    }

    fun changeIndent(doc: NoteDoc, start: Int, end: Int, delta: Int): Pair<NoteDoc, Int> {
        val range = lineRange(doc, start, end)
        val lines = doc.lines.mapIndexed { index, line ->
            if (index !in range || !indentable(line.kind)) line
            else line.copy(indent = (line.indent + delta).coerceIn(0, 3))
        }
        val next = NoteDoc(lines)
        return next to caretVisual(next, NoteCaret(spotAt(doc, minOf(start, end)).line, spotAt(doc, minOf(start, end)).offset))
    }

    fun applyLink(doc: NoteDoc, start: Int, end: Int, href: String, label: String? = null): NoteEdit {
        val url = href.trim()
        if (url.isEmpty()) return NoteEdit(doc, end)
        val from = minOf(start, end)
        val to = maxOf(start, end)
        val visual = visual(doc)
        if (from < to) {
            return NoteEdit(toggleHref(doc, from, to, url), to)
        }
        val text = label?.ifBlank { url } ?: url
        val inserted = visual.replaceRange(from, from, text)
        val edited = edit(doc, from, from, inserted, NoteStyle(href = url))
        return NoteEdit(toggleHref(edited.doc, from, from + text.length, url), from + text.length)
    }

    fun headingOn(doc: NoteDoc, start: Int, end: Int): NoteLineKind? {
        val range = lineRange(doc, start, end)
        if (range.all { doc.lines[it].kind == NoteLineKind.Heading2 }) return NoteLineKind.Heading2
        if (range.all { doc.lines[it].kind == NoteLineKind.Heading3 }) return NoteLineKind.Heading3
        return null
    }

    fun monoOn(doc: NoteDoc, start: Int, end: Int): Boolean =
        lineRange(doc, start, end).all { doc.lines[it].kind == NoteLineKind.Mono }

    fun buttonStyle(doc: NoteDoc, start: Int, end: Int, typing: NoteStyle?): NoteStyle {
        if (start != end) {
            val regions = regions(doc, start, end)
            if (regions.isEmpty()) return NoteStyle()
            return NoteStyle(
                bold = regions.all { (index, range) -> range.all { chars(doc.lines[index], it, NoteMark.Bold) } },
                italic = regions.all { (index, range) -> range.all { chars(doc.lines[index], it, NoteMark.Italic) } },
                underline = regions.all { (index, range) -> range.all { chars(doc.lines[index], it, NoteMark.Underline) } },
                strike = regions.all { (index, range) -> range.all { chars(doc.lines[index], it, NoteMark.Strike) } },
                code = regions.all { (index, range) -> range.all { chars(doc.lines[index], it, NoteMark.Code) } },
            )
        }
        return typing ?: styleBefore(doc, start)
    }

    fun listOn(doc: NoteDoc, start: Int, end: Int, kind: NoteLineKind): Boolean =
        lineRange(doc, start, end).all { doc.lines[it].kind == kind }

    fun checksOn(doc: NoteDoc, start: Int, end: Int): Boolean =
        lineRange(doc, start, end).all { it < doc.lines.size && doc.lines[it].kind == NoteLineKind.Check }

    fun flip(style: NoteStyle, mark: NoteMark): NoteStyle = when (mark) {
        NoteMark.Bold -> style.copy(bold = !style.bold)
        NoteMark.Italic -> style.copy(italic = !style.italic)
        NoteMark.Underline -> style.copy(underline = !style.underline)
        NoteMark.Strike -> style.copy(strike = !style.strike)
        NoteMark.Code -> style.copy(code = !style.code)
    }

    fun prepend(doc: NoteDoc, text: String): NoteDoc {
        if (text.isEmpty()) return doc
        val parts = text.split('\n')
        val head = parts.dropLast(1).map { line ->
            NoteLine(runs = if (line.isEmpty()) emptyList() else listOf(NoteRun(line)))
        }
        val first = doc.lines.firstOrNull() ?: NoteLine()
        val merged = merge(listOf(NoteRun(parts.last())) + first.runs)
        val tail = listOf(first.copy(runs = if (parts.last().isEmpty()) first.runs else merged)) + doc.lines.drop(1)
        return NoteDoc(head + tail)
    }

    fun blankPage(): NotePage = NotePage(listOf(NoteBlock.Text(blank())))

    fun blankTable(): NoteBlock.Table {
        fun row() = List(3) { emptyList<NoteRun>() }
        return NoteBlock.Table(header = row(), rows = listOf(row(), row()))
    }

    fun splitText(doc: NoteDoc, visual: Int): Pair<NoteDoc, NoteDoc> {
        val spot = spotAt(doc, visual)
        val line = doc.lines[spot.line]
        val (leftRuns, rightRuns) = splitRuns(line.runs, spot.offset)
        val left = doc.lines.take(spot.line) + line.copy(runs = leftRuns)
        val rightLine = line.copy(runs = rightRuns, checked = false)
        val right = listOf(rightLine) + doc.lines.drop(spot.line + 1)
        return NoteDoc(left.ifEmpty { listOf(NoteLine()) }) to NoteDoc(right.ifEmpty { listOf(NoteLine()) })
    }

    fun insertBlock(page: NotePage, blockIndex: Int, visual: Int, block: NoteBlock): NotePage {
        val blocks = page.blocks.toMutableList()
        val current = blocks.getOrNull(blockIndex) as? NoteBlock.Text ?: return NotePage(blocks + block)
        val (left, right) = splitText(current.doc, visual)
        val next = mutableListOf<NoteBlock>()
        next += blocks.take(blockIndex)
        if (!left.lines.all { it.isBlankBody() }) next += NoteBlock.Text(left)
        next += block
        if (!right.lines.all { it.isBlankBody() }) next += NoteBlock.Text(right)
        else if (block !is NoteBlock.Text) next += NoteBlock.Text(blank())
        next += blocks.drop(blockIndex + 1)
        return ensureTrailingText(NotePage(next))
    }

    fun replaceBlock(page: NotePage, index: Int, block: NoteBlock): NotePage {
        if (index !in page.blocks.indices) return page
        val next = page.blocks.toMutableList()
        next[index] = block
        return NotePage(next)
    }

    fun removeBlock(page: NotePage, index: Int): NotePage {
        if (index !in page.blocks.indices) return page
        val next = page.blocks.toMutableList()
        next.removeAt(index)
        if (next.isEmpty()) return blankPage()
        if (next.none { it is NoteBlock.Text }) {
            val at = index.coerceAtMost(next.size)
            next.add(at, NoteBlock.Text(blank()))
        }
        return ensureTrailingText(NotePage(next))
    }

    fun replaceText(page: NotePage, index: Int, doc: NoteDoc): NotePage {
        if (index !in page.blocks.indices) return page
        val pieces = splitByRules(doc)
        val next = page.blocks.toMutableList()
        next.removeAt(index)
        next.addAll(index, pieces)
        return ensureTrailingText(NotePage(next))
    }

    fun ensureTrailingText(page: NotePage): NotePage {
        if (page.blocks.lastOrNull() is NoteBlock.Text) return page
        return NotePage(page.blocks + NoteBlock.Text(blank()))
    }

    private fun splitByRules(doc: NoteDoc): List<NoteBlock> {
        val out = mutableListOf<NoteBlock>()
        val buf = mutableListOf<NoteLine>()
        fun flush() {
            if (buf.isNotEmpty()) {
                out += NoteBlock.Text(NoteDoc(buf.toList()))
                buf.clear()
            }
        }
        for (line in doc.lines) {
            if (line.kind == NoteLineKind.Body && line.indent == 0 && ruleLine.matches(line.plain())) {
                flush()
                out += NoteBlock.Rule
            } else {
                buf += line
            }
        }
        flush()
        return if (out.isEmpty()) listOf(NoteBlock.Text(blank())) else out
    }

    fun resizeTable(table: NoteBlock.Table, columns: Int, rows: Int): NoteBlock.Table {
        val cols = columns.coerceIn(1, 8)
        val data = rows.coerceIn(1, 30)
        fun fit(cells: List<List<NoteRun>>) = List(cols) { cells.getOrElse(it) { emptyList() } }
        return NoteBlock.Table(
            header = fit(table.header),
            rows = List(data) { r -> fit(table.rows.getOrElse(r) { emptyList() }) },
        )
    }

    fun updateTableCell(table: NoteBlock.Table, row: Int, column: Int, runs: List<NoteRun>): NoteBlock.Table {
        if (row == 0) {
            val header = table.header.toMutableList()
            if (column in header.indices) header[column] = runs
            return table.copy(header = header)
        }
        val rows = table.rows.mapIndexed { index, cells ->
            if (index != row - 1) cells
            else cells.mapIndexed { col, cell -> if (col == column) runs else cell }
        }
        return table.copy(rows = rows)
    }

    private enum class CheckStep { Unchecked, Checked, Body }

    private fun blank() = NoteDoc(listOf(NoteLine()))

    private fun NoteLine.isBlankBody(): Boolean =
        kind == NoteLineKind.Body && indent == 0 && !checked && plain().isEmpty()

    private fun parseLine(line: String): NoteLine {
        val lead = line.takeWhile { it == ' ' }.length
        val indent = (lead / 2).coerceIn(0, 3)
        val rest = line.substring(lead)
        if (rest.startsWith("### ")) {
            return NoteLine(NoteLineKind.Heading3, runs = parseRuns(rest.substring(4)))
        }
        if (rest.startsWith("## ")) {
            return NoteLine(NoteLineKind.Heading2, runs = parseRuns(rest.substring(3)))
        }
        if (rest.length >= 2 && rest.startsWith("`") && rest.endsWith("`") && !rest.drop(1).dropLast(1).contains('`') && !rest.startsWith("```")) {
            return NoteLine(NoteLineKind.Mono, runs = listOf(NoteRun(rest.substring(1, rest.lastIndex))))
        }
        val check = Regex("^- \\[([ xX])](?: |$)").find(rest)
        if (check != null) {
            return NoteLine(
                NoteLineKind.Check,
                check.groupValues[1] != " ",
                parseRuns(rest.substring(check.value.length)),
                indent,
            )
        }
        if (rest.startsWith("- ")) {
            return NoteLine(NoteLineKind.Bullet, runs = parseRuns(rest.substring(2)), indent = indent)
        }
        val number = Regex("^\\d+\\. ").find(rest)
        if (number != null) {
            return NoteLine(NoteLineKind.Number, runs = parseRuns(rest.substring(number.value.length)), indent = indent)
        }
        if (rest == ">") {
            return NoteLine(NoteLineKind.Quote, indent = indent)
        }
        if (rest.startsWith("> ")) {
            return NoteLine(NoteLineKind.Quote, runs = parseRuns(rest.substring(2)), indent = indent)
        }
        return NoteLine(runs = parseRuns(rest), indent = indent)
    }

    private fun parseRuns(text: String): List<NoteRun> {
        val runs = mutableListOf<NoteRun>()
        val buf = StringBuilder()
        var style = NoteStyle()
        var i = 0
        fun flush() {
            if (buf.isNotEmpty()) {
                runs += NoteRun(buf.toString(), style)
                buf.clear()
            }
        }
        while (i < text.length) {
            when {
                text.startsWith("\\", i) && i + 1 < text.length && text[i + 1] in "\\*~<`[]|" -> {
                    buf.append(text[i + 1])
                    i += 2
                }
                text.startsWith("**", i) -> {
                    flush(); style = style.copy(bold = !style.bold); i += 2
                }
                text.startsWith("~~", i) -> {
                    flush(); style = style.copy(strike = !style.strike); i += 2
                }
                text.startsWith("<u>", i) -> {
                    flush(); style = style.copy(underline = true); i += 3
                }
                text.startsWith("</u>", i) -> {
                    flush(); style = style.copy(underline = false); i += 4
                }
                text[i] == '`' -> {
                    flush(); style = style.copy(code = !style.code); i += 1
                }
                text[i] == '[' && style.href.isEmpty() -> {
                    val close = text.indexOf("](", i)
                    val end = if (close >= 0) text.indexOf(')', close + 2) else -1
                    if (close > i && end > close) {
                        flush()
                        val label = text.substring(i + 1, close)
                        val href = text.substring(close + 2, end)
                        parseRuns(label).forEach { run ->
                            runs += run.copy(style = run.style.copy(href = href))
                        }
                        i = end + 1
                    } else {
                        buf.append('[')
                        i += 1
                    }
                }
                text[i] == '*' -> {
                    flush(); style = style.copy(italic = !style.italic); i += 1
                }
                else -> {
                    buf.append(text[i]); i += 1
                }
            }
        }
        flush()
        return merge(runs)
    }

    private fun serializeRuns(runs: List<NoteRun>): String = buildString {
        for (run in merge(runs)) {
            append(wrap(run.style, escape(run.text)))
        }
    }

    private fun wrap(style: NoteStyle, text: String): String {
        var value = text
        if (style.code) value = "`$value`"
        if (style.bold) value = "**$value**"
        if (style.italic) value = "*$value*"
        if (style.underline) value = "<u>$value</u>"
        if (style.strike) value = "~~$value~~"
        if (style.href.isNotBlank()) value = "[$value](${style.href})"
        return value
    }

    private fun escape(text: String): String = buildString {
        for (ch in text) {
            if (ch == '\\' || ch == '*' || ch == '~' || ch == '<' || ch == '`' || ch == '[' || ch == ']' || ch == '|') append('\\')
            append(ch)
        }
    }

    private fun isListEnterInsert(insert: String): Boolean {
        val normalized = normalizeBreaks(insert)
        if (normalized.isEmpty() || normalized[0] != '\n') return false
        return normalized.drop(1).all { isGutterChar(it) || it == ' ' }
    }

    private fun continueChecked(doc: NoteDoc, line: Int): NoteEdit {
        val row = doc.lines[line]
        val lines = doc.lines.toMutableList()
        lines.add(
            line + 1,
            NoteLine(kind = NoteLineKind.Check, checked = false, indent = row.indent),
        )
        val next = NoteDoc(lines)
        return NoteEdit(next, caretVisual(next, NoteCaret(line + 1, 0)))
    }

    private fun listEnter(doc: NoteDoc, delStart: Int, delEnd: Int, insert: String): NoteEdit? {
        if (!isListEnterInsert(insert) || delStart != delEnd) return null
        val spot = spotAt(doc, delStart)
        val line = doc.lines[spot.line]
        val continues = isListKind(line.kind) ||
            line.kind == NoteLineKind.Quote ||
            (line.kind == NoteLineKind.Body && line.indent > 0)
        if (!continues) return null
        val geom = geoms(doc)[spot.line]
        if (delStart < geom.vis + geom.prefix) return null
        if (line.kind == NoteLineKind.Check && line.checked) {
            return continueChecked(doc, spot.line)
        }
        val (left, right) = splitRuns(line.runs, spot.offset)
        if (left.isEmpty() && right.isEmpty()) {
            val lines = doc.lines.toMutableList()
            lines[spot.line] = if (line.indent > 0) {
                line.copy(indent = line.indent - 1)
            } else {
                line.copy(kind = NoteLineKind.Body, checked = false)
            }
            val next = NoteDoc(lines)
            return NoteEdit(next, caretVisual(next, NoteCaret(spot.line, 0)))
        }
        val lines = doc.lines.toMutableList()
        lines[spot.line] = line.copy(runs = left)
        lines.add(spot.line + 1, line.copy(checked = false, runs = right))
        val next = NoteDoc(lines)
        return NoteEdit(next, caretVisual(next, NoteCaret(spot.line + 1, 0)))
    }

    private fun listDelete(doc: NoteDoc, delStart: Int, delEnd: Int, insert: String): NoteEdit? {
        if (delStart == delEnd && isListEnterInsert(insert)) return null
        if (insert.any { it != '\n' && !isGutterChar(it) }) return null
        if (delStart == delEnd && insert.isEmpty()) return null
        val rows = geoms(doc)
        rows.forEachIndexed { index, geom ->
            val line = doc.lines[index]
            if (!isListKind(line.kind) || line.plain().isNotEmpty()) return@forEachIndexed
            val lineStart = geom.vis
            val lineEnd = geom.vis + geom.prefix + geom.plain
            val breakPos = if (index > 0) geom.vis - 1 else lineStart
            val overlapsLine = delStart < lineEnd && delEnd > lineStart
            val eatsBreakBefore = index > 0 && delStart <= breakPos && delEnd >= geom.vis
            val rewritesEmpty = delStart <= lineEnd && delEnd >= breakPos && insert.all { it == '\n' || isGutterChar(it) }
            if (overlapsLine || eatsBreakBefore || (delStart < delEnd && rewritesEmpty)) {
                return dropListLine(doc, index)
            }
        }
        return null
    }

    private fun dropListLine(doc: NoteDoc, index: Int): NoteEdit {
        if (doc.lines.size <= 1) {
            val next = NoteDoc(listOf(NoteLine()))
            return NoteEdit(next, 0)
        }
        val lines = doc.lines.toMutableList()
        lines.removeAt(index)
        val next = NoteDoc(lines)
        val caretLine = (index - 1).coerceAtLeast(0)
        return NoteEdit(next, caretAtLineEnd(next, caretLine))
    }

    private data class Geom(val vis: Int, val prefix: Int, val plain: Int)

    private data class Spot(val line: Int, val offset: Int, val inPrefix: Boolean)

    private sealed interface Piece {
        val width: Int
        data class Prefix(
            val kind: NoteLineKind,
            val checked: Boolean,
            val indent: Int,
            override val width: Int,
        ) : Piece
        data class Glyph(val ch: Char, val style: NoteStyle) : Piece {
            override val width: Int get() = 1
        }
        data object Break : Piece {
            override val width: Int get() = 1
        }
    }

    private fun pieces(doc: NoteDoc): List<Piece> {
        val out = mutableListOf<Piece>()
        doc.lines.forEachIndexed { index, line ->
            if (index > 0) out += Piece.Break
            val marker = prefix(doc, index)
            out += Piece.Prefix(line.kind, line.checked, line.indent, marker.length)
            for (run in line.runs) {
                run.text.forEach { out += Piece.Glyph(it, run.style) }
            }
        }
        return out
    }

    private fun fromPieces(pieces: List<Piece>): NoteDoc {
        val lines = mutableListOf<NoteLine>()
        var kind = NoteLineKind.Body
        var checked = false
        var indent = 0
        val runs = mutableListOf<NoteRun>()
        val buf = StringBuilder()
        var style = NoteStyle()
        var atStart = true
        var pending: Piece.Prefix? = null
        var trailingBreak = false
        fun flushRun() {
            if (buf.isNotEmpty()) {
                runs += NoteRun(buf.toString(), style)
                buf.clear()
            }
        }
        fun flushLine() {
            flushRun()
            lines += NoteLine(kind, checked, merge(runs.toList()), indent)
            kind = NoteLineKind.Body
            checked = false
            indent = 0
            runs.clear()
            atStart = true
        }
        for (piece in pieces) {
            when (piece) {
                is Piece.Prefix -> if (atStart) {
                    pending = null
                    kind = piece.kind
                    checked = piece.checked
                    indent = piece.indent
                }
                is Piece.Glyph -> {
                    if (atStart) {
                        pending?.let { marker ->
                            kind = marker.kind
                            checked = false
                            indent = marker.indent
                        }
                        pending = null
                    }
                    if (buf.isNotEmpty() && style != piece.style) flushRun()
                    style = piece.style
                    buf.append(piece.ch)
                    atStart = false
                    trailingBreak = false
                }
                Piece.Break -> {
                    val nextPending = if (isListKind(kind) && (checked || buf.isNotEmpty() || runs.isNotEmpty())) {
                        Piece.Prefix(kind, checked = false, indent = indent, width = 0)
                    } else {
                        null
                    }
                    flushLine()
                    pending = nextPending
                    trailingBreak = true
                }
            }
        }
        if (pending != null && atStart && buf.isEmpty() && runs.isEmpty()) {
            kind = pending!!.kind
            indent = pending!!.indent
            checked = false
            pending = null
        }
        val skipEmptyBody = atStart && buf.isEmpty() && runs.isEmpty() &&
            kind == NoteLineKind.Body && lines.isNotEmpty() && !trailingBreak
        if (!skipEmptyBody) flushLine()
        if (lines.isEmpty()) return blank()
        return NoteDoc(lines)
    }

    private fun prefix(doc: NoteDoc, index: Int): String {
        val line = doc.lines[index]
        if (!isListKind(line.kind)) return ""
        return LIST_INSET + LIST_NEST.repeat(line.indent.coerceIn(0, 3)) + LIST_GUTTER
    }

    private fun readable(doc: NoteDoc): String = buildString {
        doc.lines.forEachIndexed { index, line ->
            if (index > 0) append('\n')
            append(readablePrefix(doc, index))
            append(line.plain())
        }
    }

    private fun readablePrefix(doc: NoteDoc, index: Int): String {
        val line = doc.lines[index]
        val pad = when {
            isListKind(line.kind) -> "  ".repeat(1 + line.indent.coerceIn(0, 3))
            line.kind == NoteLineKind.Quote -> "  ".repeat(QUOTE_INDENT_EM)
            line.kind == NoteLineKind.Body && line.indent > 0 -> "  ".repeat(line.indent.coerceIn(0, 3))
            else -> ""
        }
        val mark = when (line.kind) {
            NoteLineKind.Body, NoteLineKind.Mono -> ""
            NoteLineKind.Heading2, NoteLineKind.Heading3 -> ""
            NoteLineKind.Bullet -> "• "
            NoteLineKind.Number -> "${numberFor(doc, index)}. "
            NoteLineKind.Check -> if (line.checked) "● " else "○ "
            NoteLineKind.Quote -> ""
        }
        return pad + mark
    }

    private fun numberFor(doc: NoteDoc, index: Int): Int {
        val indent = doc.lines[index].indent
        var n = 1
        var i = index - 1
        while (i >= 0) {
            val line = doc.lines[i]
            when {
                line.kind == NoteLineKind.Number && line.indent == indent -> {
                    n += 1
                    i -= 1
                }
                line.indent > indent -> i -= 1
                else -> break
            }
        }
        return n
    }

    private fun geoms(doc: NoteDoc): List<Geom> {
        var pos = 0
        return doc.lines.mapIndexed { index, line ->
            val pre = prefix(doc, index).length
            val plain = line.plain().length
            val geom = Geom(pos, pre, plain)
            pos += pre + plain + if (index == doc.lines.lastIndex) 0 else 1
            geom
        }
    }

    private fun spotAt(doc: NoteDoc, visual: Int): Spot {
        val rows = geoms(doc)
        val clamped = visual.coerceIn(0, visual(doc).length)
        for ((index, geom) in rows.withIndex()) {
            val end = geom.vis + geom.prefix + geom.plain
            if (clamped <= end) {
                return if (geom.prefix > 0 && clamped < geom.vis + geom.prefix) Spot(index, 0, true)
                else Spot(index, clamped - geom.vis - geom.prefix, false)
            }
        }
        val last = doc.lines.lastIndex.coerceAtLeast(0)
        return Spot(last, doc.lines.getOrNull(last)?.plain()?.length ?: 0, false)
    }

    private fun caretVisual(doc: NoteDoc, caret: NoteCaret): Int {
        if (doc.lines.isEmpty()) return 0
        val line = caret.line.coerceIn(0, doc.lines.lastIndex)
        val geom = geoms(doc)[line]
        return geom.vis + geom.prefix + caret.offset.coerceIn(0, geom.plain)
    }

    private fun styleBefore(doc: NoteDoc, visual: Int): NoteStyle {
        val spot = spotAt(doc, visual)
        if (spot.offset <= 0) return NoteStyle()
        return styleAt(doc.lines[spot.line], spot.offset - 1)
    }

    private fun styleAt(line: NoteLine, index: Int): NoteStyle {
        var cursor = 0
        for (run in line.runs) {
            if (index < cursor + run.text.length) return run.style
            cursor += run.text.length
        }
        return NoteStyle()
    }

    private fun regions(doc: NoteDoc, start: Int, end: Int): Map<Int, IntRange> {
        val from = minOf(start, end)
        val to = maxOf(start, end)
        if (from == to) return emptyMap()
        val found = linkedMapOf<Int, IntRange>()
        geoms(doc).forEachIndexed { index, geom ->
            val plainStart = geom.vis + geom.prefix
            val plainEnd = plainStart + geom.plain
            val a = maxOf(from, plainStart)
            val b = minOf(to, plainEnd)
            if (a < b) found[index] = (a - plainStart) until (b - plainStart)
        }
        return found
    }

    private fun lineRange(doc: NoteDoc, start: Int, end: Int): IntRange {
        val from = spotAt(doc, minOf(start, end)).line
        val maxPos = maxOf(start, end)
        val endSpot = spotAt(doc, maxPos)
        var to = endSpot.line
        if (start != end && endSpot.offset == 0 && !endSpot.inPrefix && to > from) {
            val geom = geoms(doc)[to]
            if (maxPos == geom.vis) to -= 1
        }
        return from..to.coerceAtLeast(from)
    }

    private fun chars(line: NoteLine, index: Int, mark: NoteMark): Boolean {
        val style = styleAt(line, index)
        return when (mark) {
            NoteMark.Bold -> style.bold
            NoteMark.Italic -> style.italic
            NoteMark.Underline -> style.underline
            NoteMark.Strike -> style.strike
            NoteMark.Code -> style.code
        }
    }

    private fun setMark(style: NoteStyle, mark: NoteMark, on: Boolean): NoteStyle = when (mark) {
        NoteMark.Bold -> style.copy(bold = on)
        NoteMark.Italic -> style.copy(italic = on)
        NoteMark.Underline -> style.copy(underline = on)
        NoteMark.Strike -> style.copy(strike = on)
        NoteMark.Code -> style.copy(code = on)
    }

    private fun toggleHref(doc: NoteDoc, start: Int, end: Int, href: String): NoteDoc {
        val regions = regions(doc, start, end)
        if (regions.isEmpty()) return doc
        val lines = doc.lines.mapIndexed { index, line ->
            val range = regions[index] ?: return@mapIndexed line
            line.copy(runs = mapRange(line.runs, range.first, range.last + 1) { style ->
                style.copy(href = href)
            })
        }
        return NoteDoc(lines)
    }

    private fun mapRange(runs: List<NoteRun>, start: Int, end: Int, change: (NoteStyle) -> NoteStyle): List<NoteRun> {
        val next = mutableListOf<NoteRun>()
        var index = 0
        for (run in runs) {
            val runEnd = index + run.text.length
            if (runEnd <= start || index >= end) {
                next += run
            } else {
                val left = (start - index).coerceAtLeast(0)
                val right = (end - index).coerceAtMost(run.text.length)
                if (left > 0) next += run.copy(text = run.text.substring(0, left))
                next += NoteRun(run.text.substring(left, right), change(run.style))
                if (right < run.text.length) next += run.copy(text = run.text.substring(right))
            }
            index = runEnd
        }
        return merge(next)
    }

    private fun splitRuns(runs: List<NoteRun>, offset: Int): Pair<List<NoteRun>, List<NoteRun>> {
        val left = mutableListOf<NoteRun>()
        val right = mutableListOf<NoteRun>()
        var index = 0
        var passed = false
        for (run in runs) {
            if (passed) {
                right += run
                continue
            }
            val end = index + run.text.length
            when {
                offset >= end -> left += run
                offset <= index -> {
                    right += run
                    passed = true
                }
                else -> {
                    val cut = offset - index
                    left += run.copy(text = run.text.substring(0, cut))
                    right += run.copy(text = run.text.substring(cut))
                    passed = true
                }
            }
            index = end
        }
        return merge(left) to merge(right)
    }

    private fun merge(runs: List<NoteRun>): List<NoteRun> {
        val out = mutableListOf<NoteRun>()
        for (run in runs) {
            if (run.text.isEmpty()) continue
            val last = out.lastOrNull()
            if (last != null && last.style == run.style) out[out.lastIndex] = last.copy(text = last.text + run.text)
            else out += run
        }
        return out
    }

    private fun autocompleteReplace(
        old: String,
        delStart: Int,
        delEnd: Int,
        insert: String,
    ): Triple<Int, Int, String> {
        if (delStart != delEnd || insert.length < 2 || insert.any { !it.isLetter() }) {
            return Triple(delStart, delEnd, insert)
        }
        var wordStart = delStart
        while (wordStart > 0 && old[wordStart - 1].isLetter()) wordStart -= 1
        val existing = old.substring(wordStart, delStart)
        if (existing.length < 2) return Triple(delStart, delEnd, insert)
        val share = existing.commonPrefixWith(insert).length
        val related = insert.startsWith(existing) || existing.startsWith(insert) || share >= 3
        if (!related) return Triple(delStart, delEnd, insert)
        return Triple(wordStart, delStart, insert)
    }

    private fun resolve(old: String, newText: String, selStart: Int, selEnd: Int): Triple<Int, Int, String>? {
        val removed = selEnd - selStart
        val insertedLen = newText.length - old.length + removed
        if (insertedLen < 0 || selStart + insertedLen > newText.length) return null
        val inserted = newText.substring(selStart, selStart + insertedLen)
        if (old.replaceRange(selStart, selEnd, inserted) != newText) return null
        return Triple(selStart, selEnd, inserted)
    }

    private fun diff(old: String, newText: String): Triple<Int, Int, String> {
        var start = 0
        val shared = minOf(old.length, newText.length)
        while (start < shared && old[start] == newText[start]) start++
        var endOld = old.length
        var endNew = newText.length
        while (endOld > start && endNew > start && old[endOld - 1] == newText[endNew - 1]) {
            endOld--
            endNew--
        }
        return Triple(start, endOld, newText.substring(start, endNew))
    }

    private fun readImage(line: String): NoteBlock.Image? {
        val match = imageLine.matchEntire(line) ?: return null
        val name = match.groupValues[2].trim()
        if (name.contains("://") || !fileName.matches(name)) return null
        return NoteBlock.Image(name = name, alt = match.groupValues[1].replace("\\]", "]"))
    }

    private fun readFence(lines: List<String>, start: Int): Pair<List<NoteLine>, Int>? {
        if (!lines[start].trim().startsWith("```")) return null
        val chunk = mutableListOf<NoteLine>()
        var i = start + 1
        while (i < lines.size && !lines[i].trim().startsWith("```")) {
            chunk += NoteLine(NoteLineKind.Mono, runs = listOf(NoteRun(lines[i])))
            i += 1
        }
        if (chunk.isEmpty()) chunk += NoteLine(NoteLineKind.Mono)
        val next = if (i < lines.size) i + 1 else i
        return chunk to next
    }

    private fun readTable(lines: List<String>, start: Int): Pair<NoteBlock.Table, Int>? {
        if (start + 1 >= lines.size) return null
        val header = splitRow(lines[start]) ?: return null
        if (header.isEmpty() || !tableSep.matches(lines[start + 1])) return null
        val rows = mutableListOf<List<List<NoteRun>>>()
        var i = start + 2
        while (i < lines.size) {
            val row = splitRow(lines[i]) ?: break
            if (row.isEmpty()) break
            rows += fit(row, header.size)
            i += 1
        }
        if (rows.isEmpty()) rows.add(List(header.size) { emptyList() })
        return NoteBlock.Table(fit(header, header.size), rows) to i
    }

    private fun splitRow(line: String): List<List<NoteRun>>? {
        val trimmed = line.trim()
        if (!trimmed.contains('|')) return null
        if (tableSep.matches(line)) return null
        if (trimmed.startsWith("#") || trimmed.startsWith("```") || trimmed.startsWith("![")) return null
        var body = trimmed
        if (body.startsWith("|")) body = body.drop(1)
        if (body.endsWith("|")) body = body.dropLast(1)
        val cells = mutableListOf<String>()
        val buf = StringBuilder()
        var escape = false
        for (ch in body) {
            when {
                escape -> {
                    buf.append(ch)
                    escape = false
                }
                ch == '\\' -> escape = true
                ch == '|' -> {
                    cells += buf.toString()
                    buf.clear()
                }
                else -> buf.append(ch)
            }
        }
        cells += buf.toString()
        if (cells.all { it.isBlank() } && !trimmed.contains('|')) return null
        return cells.map { parseRuns(it.trim()) }
    }

    private fun fit(cells: List<List<NoteRun>>, width: Int): List<List<NoteRun>> =
        List(width) { cells.getOrElse(it) { emptyList() } }

    private fun serializeTable(table: NoteBlock.Table): String {
        val width = maxOf(table.header.size, table.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
        fun cell(runs: List<NoteRun>): String = serializeRuns(runs).ifEmpty { " " }
        fun row(cells: List<List<NoteRun>>): String {
            val padded = List(width) { cell(cells.getOrElse(it) { emptyList() }) }
            return "| " + padded.joinToString(" | ") + " |"
        }
        return buildString {
            append(row(table.header))
            append('\n')
            append("| " + List(width) { "---" }.joinToString(" | ") + " |")
            val rows = table.rows.ifEmpty { listOf(List(width) { emptyList() }) }
            rows.forEach { cells ->
                append('\n')
                append(row(cells))
            }
        }
    }
}

internal fun NoteLine.plain(): String = buildString { runs.forEach { append(it.text) } }

internal fun List<NoteRun>.plain(): String = joinToString("") { it.text }
