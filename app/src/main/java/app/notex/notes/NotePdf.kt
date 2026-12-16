package app.notex.notes

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object NotePdf {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private const val TITLE_SIZE = 18f
    private const val BODY_SIZE = 12f
    private const val LINE_GAP = 4f

    fun plainDocument(title: String, body: String): String {
        val heading = title.trim().ifBlank { "Заметка" }
        val text = NoteMarkup.plain(body).trimEnd()
        return if (text.isBlank()) heading else "$heading\n\n$text"
    }

    fun wrapLines(text: String, measure: (String) -> Float, maxWidth: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = mutableListOf<String>()
        text.split('\n').forEach { paragraph ->
            if (paragraph.isEmpty()) {
                out += ""
                return@forEach
            }
            var rest = paragraph
            while (rest.isNotEmpty()) {
                if (measure(rest) <= maxWidth) {
                    out += rest
                    break
                }
                var cut = rest.length
                var lo = 1
                var hi = rest.length
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (measure(rest.take(mid)) <= maxWidth) lo = mid else hi = mid - 1
                }
                cut = lo.coerceAtLeast(1)
                val space = rest.lastIndexOf(' ', cut - 1)
                if (space >= 1) cut = space
                out += rest.take(cut).trimEnd()
                rest = rest.drop(cut).trimStart()
            }
        }
        return out
    }

    fun writePdf(file: File, title: String, body: String) {
        val doc = PdfDocument()
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = TITLE_SIZE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = BODY_SIZE
            typeface = Typeface.DEFAULT
        }
        val maxWidth = PAGE_WIDTH - MARGIN * 2
        val heading = title.trim().ifBlank { "Заметка" }
        val bodyLines = wrapLines(NoteMarkup.plain(body), { bodyPaint.measureText(it) }, maxWidth)
        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas: Canvas = page.canvas
        var y = MARGIN + titlePaint.textSize
        canvas.drawText(heading, MARGIN, y, titlePaint)
        y += titlePaint.fontSpacing + LINE_GAP * 2
        fun newPage() {
            doc.finishPage(page)
            pageNumber += 1
            page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            y = MARGIN + bodyPaint.textSize
        }
        bodyLines.forEach { line ->
            val lineHeight = bodyPaint.fontSpacing + LINE_GAP
            if (y + lineHeight > PAGE_HEIGHT - MARGIN) newPage()
            if (line.isNotEmpty()) canvas.drawText(line, MARGIN, y, bodyPaint)
            y += lineHeight
        }
        doc.finishPage(page)
        file.parentFile?.mkdirs()
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    fun share(context: Context, title: String, body: String) {
        val safe = title.trim().ifBlank { "note" }
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .take(48)
        val dir = File(context.cacheDir, "share").also { it.mkdirs() }
        val file = File(dir, "$safe.pdf")
        writePdf(file, title, body)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title.trim().ifBlank { "Заметка" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Поделиться заметкой"))
    }
}
