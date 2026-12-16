package app.notex.attachments

import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

object SpreadsheetPreview {
    fun parse(file: File): List<List<String>> {
        val bytes = runCatching { file.readBytes() }.getOrDefault(ByteArray(0))
        if (bytes.isEmpty()) return emptyList()
        return when {
            isZip(bytes) -> xlsxRows(unzip(bytes))
            looksLikeXmlSpreadsheet(bytes) -> spreadsheetMlRows(bytes)
            else -> emptyList()
        }
    }

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()

    private fun looksLikeXmlSpreadsheet(bytes: ByteArray): Boolean {
        val head = bytes.copyOfRange(0, minOf(bytes.size, 800))
            .toString(Charsets.UTF_8)
            .trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (!head.startsWith("<")) return false
        return head.contains("Workbook", ignoreCase = true) ||
            head.contains("spreadsheet", ignoreCase = true) ||
            head.contains("Excel.Sheet", ignoreCase = true)
    }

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

    private fun xlsxRows(files: Map<String, ByteArray>): List<List<String>> {
        val shared = sharedStrings(files["xl/sharedStrings.xml"])
        val sheet = files.entries.firstOrNull { (name, _) ->
            name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")
        }?.value ?: return emptyList()
        val root = parse(sheet) ?: return emptyList()
        val rows = mutableListOf<List<String>>()
        for (row in descendants(root, "row")) {
            if (rows.size >= 200) break
            val cells = mutableListOf<String>()
            for (cell in children(row, "c")) {
                if (cells.size >= 30) break
                val type = cell.getAttribute("t")
                val value = when (type) {
                    "s" -> shared.getOrNull(childText(cell, "v").toIntOrNull() ?: -1).orEmpty()
                    "inlineStr" -> descendantText(cell, "t")
                    else -> childText(cell, "v")
                }
                cells += value
            }
            if (cells.isNotEmpty()) rows += cells
        }
        return rows
    }

    private fun sharedStrings(xml: ByteArray?): List<String> {
        if (xml == null || xml.isEmpty()) return emptyList()
        val root = parse(xml) ?: return emptyList()
        return descendants(root, "si").map { si ->
            buildString {
                fun walk(node: Node) {
                    if (node.nodeType == Node.ELEMENT_NODE) {
                        val el = node as Element
                        if (localName(el) == "t") {
                            append(el.textContent.orEmpty())
                            return
                        }
                    }
                    val kids = node.childNodes
                    for (i in 0 until kids.length) walk(kids.item(i))
                }
                walk(si)
            }
        }
    }

    private fun spreadsheetMlRows(bytes: ByteArray): List<List<String>> {
        val root = parse(bytes) ?: return emptyList()
        val rows = mutableListOf<List<String>>()
        for (row in descendants(root, "Row") + descendants(root, "row")) {
            if (rows.size >= 200) break
            val cells = mutableListOf<String>()
            for (cell in children(row, "Cell") + children(row, "cell")) {
                if (cells.size >= 30) break
                val data = children(cell, "Data").firstOrNull()
                    ?: children(cell, "data").firstOrNull()
                cells += data?.textContent.orEmpty()
            }
            if (cells.isEmpty()) {
                for (data in children(row, "Data") + children(row, "data")) {
                    if (cells.size >= 30) break
                    cells += data.textContent.orEmpty()
                }
            }
            if (cells.isNotEmpty()) rows += cells
        }
        return rows
    }

    private fun parse(bytes: ByteArray): Element? = runCatching {
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
        }.newDocumentBuilder().parse(ByteArrayInputStream(bytes)).documentElement
    }.getOrNull()

    private fun localName(el: Element): String = el.tagName.substringAfter(':')

    private fun children(parent: Element, name: String): List<Element> {
        val out = mutableListOf<Element>()
        val kids = parent.childNodes
        for (i in 0 until kids.length) {
            val node = kids.item(i)
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                if (localName(el) == name || localName(el).equals(name, ignoreCase = true)) out += el
            }
        }
        return out
    }

    private fun descendants(parent: Element, name: String): List<Element> {
        val out = mutableListOf<Element>()
        fun walk(node: Node) {
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                if (localName(el) == name || localName(el).equals(name, ignoreCase = true)) {
                    out += el
                    return
                }
            }
            val kids = node.childNodes
            for (i in 0 until kids.length) walk(kids.item(i))
        }
        val kids = parent.childNodes
        for (i in 0 until kids.length) walk(kids.item(i))
        return out
    }

    private fun childText(parent: Element, name: String): String =
        children(parent, name).firstOrNull()?.textContent.orEmpty()

    private fun descendantText(parent: Element, name: String): String {
        fun walk(node: Node): String? {
            if (node.nodeType == Node.ELEMENT_NODE) {
                val el = node as Element
                if (localName(el) == name) return el.textContent.orEmpty()
            }
            val kids = node.childNodes
            for (i in 0 until kids.length) {
                walk(kids.item(i))?.let { return it }
            }
            return null
        }
        return walk(parent).orEmpty()
    }
}
