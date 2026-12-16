package app.notex.ui

import app.notex.notes.NoteDoc
import app.notex.notes.NoteMarkup
import app.notex.notes.plain
import kotlin.math.min

data class LayoutShift(val ready: Boolean, val at: Int, val delta: Int)

data class ListGutter(
    val index: Int,
    val line: app.notex.notes.NoteLine,
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
)

object NoteListGutters {
    fun layoutReady(visual: String, layoutText: String): Boolean =
        visual.isNotEmpty() && visual == layoutText

    fun align(visual: String, layoutText: String): LayoutShift {
        if (visual.isEmpty() || layoutText.isEmpty()) return LayoutShift(false, 0, 0)
        if (visual == layoutText) return LayoutShift(true, visual.length, 0)
        val limit = min(visual.length, layoutText.length)
        var pre = 0
        while (pre < limit && visual[pre] == layoutText[pre]) pre += 1
        var suf = 0
        while (
            suf < visual.length - pre &&
            suf < layoutText.length - pre &&
            visual[visual.length - 1 - suf] == layoutText[layoutText.length - 1 - suf]
        ) {
            suf += 1
        }
        return LayoutShift(true, pre, layoutText.length - visual.length)
    }

    fun mapOffset(visualPos: Int, shift: LayoutShift, layoutLen: Int): Int? {
        if (!shift.ready || layoutLen <= 0) return null
        val mapped = if (visualPos < shift.at) visualPos else visualPos + shift.delta
        if (mapped !in 0 until layoutLen) return null
        return mapped
    }

    fun layoutReady(visual: String, layoutText: String, doc: NoteDoc): Boolean {
        if (visual.isEmpty() || layoutText.isEmpty()) return false
        if (visual == layoutText) return true
        val shift = align(visual, layoutText)
        if (!shift.ready) return false
        var sawList = false
        doc.lines.indices.forEach { index ->
            val marker = markerRange(doc, index) ?: return@forEach
            sawList = true
            val from = mapOffset(marker.first, shift, layoutText.length) ?: return false
            val to = mapOffset(marker.last, shift, layoutText.length) ?: return false
            if (from > to) return false
            if (!(from..to).all { NoteMarkup.isGutterChar(layoutText[it]) }) return false
        }
        return sawList
    }

    fun markerRange(doc: NoteDoc, index: Int): IntRange? {
        val line = doc.lines.getOrNull(index) ?: return null
        if (!NoteMarkup.isListKind(line.kind)) return null
        var pos = 0
        doc.lines.forEachIndexed { i, row ->
            if (i > 0) pos += 1
            if (i == index) {
                val prefix = NoteMarkup.prefixLength(doc, i)
                if (prefix <= 0) return null
                val from = pos + NoteMarkup.listInsetWidth(line)
                val to = pos + prefix - 1
                if (to < from) return null
                return from..to
            }
            pos += NoteMarkup.prefixLength(doc, i) + row.plain().length
        }
        return null
    }

    fun keepLastGutters(visual: String, layoutText: String, doc: NoteDoc): Boolean {
        if (doc.lines.none { NoteMarkup.isListKind(it.kind) }) return false
        if (layoutReady(visual, layoutText)) return false
        if (layoutReady(visual, layoutText, doc)) return false
        val shift = align(visual, layoutText)
        if (!shift.ready) return true
        var mappedLetter = false
        doc.lines.indices.forEach { index ->
            val marker = markerRange(doc, index) ?: return@forEach
            val from = mapOffset(marker.first, shift, layoutText.length) ?: return@forEach
            val to = mapOffset(marker.last, shift, layoutText.length) ?: return@forEach
            if (from > to) return@forEach
            if (!(from..to).all { NoteMarkup.isGutterChar(layoutText[it]) }) mappedLetter = true
        }
        return !mappedLetter
    }

    fun gutters(doc: NoteDoc, result: androidx.compose.ui.text.TextLayoutResult): List<ListGutter> {
        val layoutText = result.layoutInput.text.text
        val visual = NoteMarkup.visual(doc)
        if (!layoutReady(visual, layoutText, doc)) return emptyList()
        val last = layoutText.lastIndex
        if (last < 0) return emptyList()
        val shift = align(visual, layoutText)
        val out = mutableListOf<ListGutter>()
        var pos = 0
        doc.lines.forEachIndexed { index, line ->
            if (index > 0) pos += 1
            val prefix = NoteMarkup.prefixLength(doc, index)
            if (NoteMarkup.isListKind(line.kind)) {
                val from = mapOffset(
                    pos + NoteMarkup.listInsetWidth(line),
                    shift,
                    layoutText.length,
                ) ?: return@forEachIndexed
                val to = mapOffset(
                    pos + prefix - 1,
                    shift,
                    layoutText.length,
                ) ?: return@forEachIndexed
                val lineIndex = result.getLineForOffset(from.coerceIn(0, last))
                out += ListGutter(
                    index = index,
                    line = line,
                    left = result.getBoundingBox(from.coerceIn(0, last)).left,
                    right = result.getBoundingBox(to.coerceIn(0, last)).right,
                    top = result.getLineTop(lineIndex),
                    bottom = result.getLineBottom(lineIndex),
                )
            }
            pos += prefix + line.plain().length
        }
        return out
    }

    fun shownGutters(
        doc: NoteDoc,
        result: androidx.compose.ui.text.TextLayoutResult,
        previous: List<ListGutter>,
    ): List<ListGutter> {
        val computed = gutters(doc, result)
        if (computed.isNotEmpty()) return computed
        val layoutText = result.layoutInput.text.text
        val visual = NoteMarkup.visual(doc)
        return if (keepLastGutters(visual, layoutText, doc)) previous else emptyList()
    }

    fun firstPlainIndex(doc: NoteDoc, index: Int): Int? {
        val line = doc.lines.getOrNull(index) ?: return null
        if (line.plain().isEmpty()) return null
        var pos = 0
        doc.lines.forEachIndexed { i, row ->
            if (i > 0) pos += 1
            if (i == index) return pos + NoteMarkup.prefixLength(doc, i)
            pos += NoteMarkup.prefixLength(doc, i) + row.plain().length
        }
        return null
    }
}
