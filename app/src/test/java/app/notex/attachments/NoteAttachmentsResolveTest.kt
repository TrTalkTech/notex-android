package app.notex.attachments

import app.notex.vault.Vault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NoteAttachmentsResolveTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun resolvesVaultRelativeAndBareNames() {
        val vault = Vault(folder.root)
        val noteId = "note-1"
        val pdf = vault.noteMediaFile(noteId, "sample.pdf").also {
            it.parentFile?.mkdirs()
            it.writeText("%PDF-1.4")
        }
        assertEquals(pdf, NoteAttachments.resolveLocal(vault, noteId, "attachments/Attachment Samples/sample.pdf"))
        assertEquals(pdf, NoteAttachments.resolveLocal(vault, noteId, "sample.pdf"))
        assertNull(NoteAttachments.resolveLocal(vault, noteId, "https://example.com/a.pdf"))
        assertNull(NoteAttachments.resolveLocal(vault, noteId, "missing.docx"))
    }

    @Test
    fun listDocumentFilesSkipsImages() {
        val files = listOf(
            folder.newFile("0.jpg"),
            folder.newFile("sample.pdf"),
            folder.newFile("sample.docx"),
        )
        val docs = NoteAttachments.listDocumentFiles(files)
        assertEquals(listOf("sample.docx", "sample.pdf"), docs.map { it.name }.sorted())
    }
}
