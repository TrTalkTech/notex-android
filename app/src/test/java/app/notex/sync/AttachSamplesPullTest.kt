package app.notex.sync

import app.notex.vault.VaultMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AttachSamplesPullTest {
    @Test
    fun imageRefsKeepsSpacesInObsidianPaths() {
        val body = """
            Calendar-parity

            - Photo: ![](attachments/Attachment Samples/0.jpg)
            - Photo 2: ![](attachments/Attachment Samples/1.jpg "caption")
            - PDF: [sample.pdf](attachments/Attachment Samples/sample.pdf)
        """.trimIndent()
        val refs = VaultMarkdown.imageRefs(body)
        assertEquals(
            listOf(
                "attachments/Attachment Samples/0.jpg",
                "attachments/Attachment Samples/1.jpg",
            ),
            refs,
        )
        assertEquals(
            "attachments/Attachment Samples/0.jpg",
            VaultMarkdown.linkDestination("attachments/Attachment Samples/0.jpg"),
        )
        assertEquals(
            "attachments/Attachment Samples/1.jpg",
            VaultMarkdown.linkDestination("attachments/Attachment Samples/1.jpg \"caption\""),
        )
    }

    @Test
    fun pullsImagesAndOfficeAttachmentsOnImport() {
        val store = MemoryObjectStore()
        val md = """
            |---
            |id: ca61-attach-samples-20261211
            |title: "Attachment Samples"
            |created: 1
            |updated: 1
            |kind: note
            |trashed: false
            |pinned: false
            |---
            |
            |Calendar-parity
            |
            |- Photo: ![](attachments/Attachment Samples/0.jpg)
            |- Photo 2: ![](attachments/Attachment Samples/1.jpg)
            |- PDF: [sample.pdf](attachments/Attachment Samples/sample.pdf)
            |- Word: [sample.docx](attachments/Attachment Samples/sample.docx)
            |- Excel: [sample.xlsx](attachments/Attachment Samples/sample.xlsx)
        """.trimMargin()
        store.put("00 - Mobile/Attachment Samples.md", md.toByteArray(), 1, "text/markdown")
        store.put("00 - Mobile/attachments/Attachment Samples/0.jpg", byteArrayOf(1, 2, 3), 1, "image/jpeg")
        store.put("00 - Mobile/attachments/Attachment Samples/1.jpg", byteArrayOf(4, 5), 1, "image/jpeg")
        store.put("00 - Mobile/attachments/Attachment Samples/sample.pdf", byteArrayOf(9), 1, "application/pdf")
        store.put("00 - Mobile/attachments/Attachment Samples/sample.docx", byteArrayOf(8), 1, "application/octet-stream")
        store.put("00 - Mobile/attachments/Attachment Samples/sample.xlsx", byteArrayOf(7), 1, "application/octet-stream")
        val app = File.createTempFile("nxa", "dir").apply { delete(); mkdirs() }
        val config = S3Config(
            endpoint = "http://127.0.0.1",
            region = "us-east-1",
            bucket = "obsidian-main",
            accessKey = "x",
            secretKey = "y",
            pathStyle = true,
            prefix = "00 - Mobile",
            mode = S3Mode.VAULT_FOLDER,
        )
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        val noteDir = File(app, "notes/ca61-attach-samples-20261211")
        assertTrue(File(noteDir, "0.jpg").isFile)
        assertEquals(3, File(noteDir, "0.jpg").readBytes().size)
        assertTrue(File(noteDir, "1.jpg").isFile)
        assertTrue(File(noteDir, "sample.pdf").isFile)
        assertTrue(File(noteDir, "sample.docx").isFile)
        assertTrue(File(noteDir, "sample.xlsx").isFile)
        val body = File(noteDir, "index.md").readText()
        assertTrue(body.contains("![](0.jpg)"))
        assertTrue(body.contains("![](1.jpg)"))
        assertFalse(body.contains("attachments/Attachment Samples/0.jpg"))
    }
}
