package app.notex.attachments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OfficePreviewTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun extractsDocxParagraphText() {
        val file = folder.newFile("sample.docx")
        file.writeBytes(
            zip(
                "word/document.xml" to """
                    <?xml version="1.0"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:r><w:t>Hello</w:t></w:r><w:r><w:t xml:space="preserve"> world</w:t></w:r></w:p>
                        <w:p><w:r><w:t>Second</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                """.trimIndent().toByteArray(),
            ),
        )
        val pages = OfficePreview.render(file)
        assertEquals(1, pages.size)
        assertTrue(pages[0].text.contains("Hello"))
        assertTrue(pages[0].text.contains("world"))
        assertTrue(pages[0].text.contains("Second"))
    }

    @Test
    fun binaryOfficeYieldsEmpty() {
        val file = folder.newFile("legacy.doc")
        file.writeBytes("not-zip".toByteArray())
        assertTrue(OfficePreview.render(file).isEmpty())
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
