package app.notex.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VaultMarkdownTest {
    @Test
    fun parseReadsTitleFromHeadingAfterFrontmatter() {
        val text = VaultMarkdown.document(
            linkedMapOf("id" to "n1", "kind" to "note"),
            "# Покупки\n\n- молоко",
        )
        val note = VaultMarkdown.noteFromMarkdown(text, "n1", "n1", 1)
        assertEquals("Покупки", note.title)
        assertTrue(note.body.contains("молоко"))
    }

    @Test
    fun documentHasFrontmatterAndBody() {
        val text = VaultMarkdown.document(
            linkedMapOf("id" to "n1", "kind" to "note"),
            "# Заголовок\n\nТекст",
        )
        assertTrue(text.startsWith("---\n"))
        assertTrue(text.contains("id: n1"))
        assertTrue(text.contains("# Заголовок"))
    }

    @Test
    fun vaultWritesNoteFile() {
        val root = File.createTempFile("vault", "dir").apply {
            delete()
            mkdirs()
        }
        try {
            val vault = Vault(root)
            vault.writeNote(
                app.notex.data.NoteEntity(
                    id = "note-1",
                    createdAt = 1,
                    updatedAt = 2,
                    title = "Тема",
                    body = "- [ ] задача",
                    trashed = false,
                ),
            )
            val file = vault.noteFile("note-1")
            assertTrue(file.isFile)
            val text = file.readText()
            assertTrue(text.contains("kind: note"))
            assertTrue(text.contains("pinned: false"))
            assertTrue(text.contains("title: Тема"))
            assertTrue(text.contains("- [ ] задача"))
            assertFalse(text.contains("# Тема"))
            val round = vault.readNote("note-1")!!
            assertEquals("Тема", round.title)
            assertEquals("- [ ] задача", round.body.trim())
            val old = VaultMarkdown.noteFromMarkdown(
                raw = "---\nid: old\ntitle: Тема\n---\n\n# Тема\n\nстарый абзац\n",
                idHint = "old",
                titleHint = "Тема",
                updatedHint = 1,
            )
            assertEquals("Тема", old.title)
            assertEquals("старый абзац", old.body.trim())
        } finally {
            root.deleteRecursively()
        }
    }
}
