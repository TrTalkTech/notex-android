package app.notex.attachments

import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

data class OfficePage(val title: String, val text: String)

/**
 * Lightweight OOXML text preview (docx / pptx). Calendar uses native ODR + WebView;
 * NoteX reimplements without the ~125MB JNI dependency so the existing AGP/Kotlin
 * toolchain stays intact. Binary .doc/.ppt fall through as empty.
 */
object OfficePreview {
    fun isOffice(fileName: String): Boolean = DocumentKinds.isOffice(fileName)

    fun render(source: File): List<OfficePage> {
        val bytes = runCatching { source.readBytes() }.getOrDefault(ByteArray(0))
        if (bytes.isEmpty() || !isZip(bytes)) return emptyList()
        val files = unzip(bytes)
        return when (DocumentKinds.extensionOf(source.name)) {
            "docx" -> listOfNotNull(docxPage(files))
            "pptx" -> pptxPages(files)
            else -> emptyList()
        }
    }

    private fun docxPage(files: Map<String, ByteArray>): OfficePage? {
        val xml = files["word/document.xml"] ?: return null
        val text = collectText(xml).trim()
        if (text.isBlank()) return null
        return OfficePage("Документ", text)
    }

    private fun pptxPages(files: Map<String, ByteArray>): List<OfficePage> {
        val slides = files.entries
            .filter { (name, _) ->
                name.startsWith("ppt/slides/slide") && name.endsWith(".xml") && !name.contains("_rels")
            }
            .sortedBy { it.key }
        return slides.mapIndexedNotNull { index, (_, xml) ->
            val text = collectText(xml).trim()
            if (text.isBlank()) null else OfficePage("Слайд ${index + 1}", text)
        }
    }

    private fun collectText(xml: ByteArray): String {
        val root = parse(xml) ?: return ""
        val out = StringBuilder()
        fun walk(node: Node) {
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                val local = el.tagName.substringAfter(':')
                when (local) {
                    "t" -> {
                        out.append(el.textContent.orEmpty())
                    }
                    "tab" -> out.append('\t')
                    "br" -> out.append('\n')
                    "p" -> {
                        val before = out.length
                        val children = el.childNodes
                        for (i in 0 until children.length) walk(children.item(i))
                        if (out.length > before) out.append('\n')
                        return
                    }
                }
            }
            val children = node.childNodes
            for (i in 0 until children.length) walk(children.item(i))
        }
        walk(root)
        return out.toString().replace(Regex("\n{3,}"), "\n\n")
    }

    private fun parse(bytes: ByteArray): Element? = runCatching {
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }.getOrNull()

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val out = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.size < 20_000_000) {
                    out[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return out
    }
}
