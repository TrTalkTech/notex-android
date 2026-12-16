package app.notex.notes

import app.notex.data.NoteEntity
import app.notex.data.NoteKinds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

class NoteArchiveExportTest {
    @Test
    fun buildsFullZipWithNotesTasksTrashAndReadme() {
        val root = File.createTempFile("notex-archive", "").also {
            it.delete()
            it.mkdirs()
        }
        try {
            val files = File(root, "files").also { it.mkdirs() }
            val cache = File(root, "cache").also { it.mkdirs() }
            val notes = listOf(
                entity("n1", "Заметка", NoteKinds.NOTE, trashed = false),
                entity("t1", "Задача", NoteKinds.TASK, trashed = false, status = TaskMeta.OPEN),
                entity("x1", "В корзине", NoteKinds.NOTE, trashed = true),
            )
            notes.forEach { note ->
                val dir = File(files, "notes/${note.id}").also { it.mkdirs() }
                File(dir, "index.md").writeText("body")
                if (note.id == "n1") File(dir, "0.jpg").writeBytes(byteArrayOf(1, 2, 3))
            }
            val result = NoteArchiveExport.build(files, cache, notes)
            assertTrue(result.file.isFile)
            assertEquals(1, result.noteCount)
            assertEquals(1, result.taskCount)
            assertEquals(1, result.trashCount)
            ZipFile(result.file).use { zip ->
                val names = zip.entries().asSequence().map { it.name }.toSet()
                assertTrue(names.any { it.startsWith("Notes/") && it.endsWith(".md") })
                assertTrue(names.any { it.startsWith("Tasks/") && it.endsWith(".md") })
                assertTrue(names.any { it.startsWith("Trash/") && it.endsWith(".md") })
                assertTrue(names.any { it.startsWith("Notes/attachments/") })
                assertTrue("README.txt" in names)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    private fun entity(
        id: String,
        title: String,
        kind: String,
        trashed: Boolean,
        status: String = "",
    ) = NoteEntity(
        id = id,
        createdAt = 1,
        updatedAt = 2,
        title = title,
        body = "text",
        trashed = trashed,
        kind = kind,
        status = status,
        due = "",
        tags = "",
        trashedAt = if (trashed) 3 else 0,
    )
}
