package app.notex.attachments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpreadsheetPreviewTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun parsesMinimalXlsxSharedStrings() {
        val file = folder.newFile("sample.xlsx")
        file.writeBytes(
            zip(
                "xl/sharedStrings.xml" to """
                    <?xml version="1.0"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="2" uniqueCount="2">
                      <si><t>Name</t></si>
                      <si><t>Ada</t></si>
                    </sst>
                """.trimIndent().toByteArray(),
                "xl/worksheets/sheet1.xml" to """
                    <?xml version="1.0"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>Age</t></is></c></row>
                        <row r="2"><c r="A2" t="s"><v>1</v></c><c r="B2"><v>36</v></c></row>
                      </sheetData>
                    </worksheet>
                """.trimIndent().toByteArray(),
            ),
        )
        val rows = SpreadsheetPreview.parse(file)
        assertEquals(2, rows.size)
        assertEquals(listOf("Name", "Age"), rows[0])
        assertEquals(listOf("Ada", "36"), rows[1])
    }

    @Test
    fun emptyOrUnknownBytesYieldEmpty() {
        val empty = folder.newFile("empty.xlsx")
        empty.writeBytes(ByteArray(0))
        assertTrue(SpreadsheetPreview.parse(empty).isEmpty())
        val junk = folder.newFile("junk.xlsx")
        junk.writeBytes("not-a-spreadsheet".toByteArray())
        assertTrue(SpreadsheetPreview.parse(junk).isEmpty())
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
