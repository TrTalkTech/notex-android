package app.notex.vault

import app.notex.data.NoteEntity
import java.io.File

class Vault(private val filesDir: File) {
    fun noteDir(id: String): File = File(filesDir, "notes/$id")

    fun noteFile(id: String): File = File(noteDir(id), INDEX)

    fun deleteNote(id: String) {
        noteDir(id).deleteRecursively()
    }

    fun noteMediaFile(id: String, name: String): File = File(noteDir(id), name)

    fun listNoteMedia(id: String): List<File> {
        val dir = noteDir(id)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && it.name != INDEX }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
    }

    fun nextNoteMediaName(id: String, extension: String): String {
        val ext = extension.ifBlank { "jpg" }.lowercase().replace(Regex("[^a-z0-9]"), "")
        val safe = if (ext.isBlank()) "jpg" else ext
        val used = noteDir(id).listFiles()
            ?.mapNotNull { it.nameWithoutExtension.toIntOrNull() }
            ?.toSet()
            .orEmpty()
        var n = 0
        while (n in used) n += 1
        return "$n.$safe"
    }

    fun copyNoteMedia(id: String, source: File, extension: String): String? {
        if (!source.isFile) return null
        val dir = noteDir(id).apply { mkdirs() }
        val name = nextNoteMediaName(id, extension)
        source.copyTo(File(dir, name), overwrite = true)
        return name
    }

    fun writeNote(note: NoteEntity) {
        noteDir(note.id).mkdirs()
        noteFile(note.id).writeText(VaultMarkdown.noteMarkdown(note))
    }

    fun hasNoteFile(id: String): Boolean = noteFile(id).isFile

    fun listNoteIds(): List<String> {
        val root = File(filesDir, "notes")
        if (!root.isDirectory) return emptyList()
        return root.listFiles()
            ?.filter { it.isDirectory && File(it, INDEX).isFile }
            ?.map { it.name }
            .orEmpty()
            .sorted()
    }

    fun readNote(id: String): NoteEntity? {
        val file = noteFile(id)
        if (!file.isFile) return null
        return VaultMarkdown.noteFromMarkdown(
            raw = file.readText(),
            idHint = id,
            titleHint = id,
            updatedHint = file.lastModified(),
        )
    }

    fun readAllNotes(): List<NoteEntity> = listNoteIds().mapNotNull { readNote(it) }

    companion object {
        const val INDEX = "index.md"
        const val VERSION = 1
        const val PREFS = "vault"
    }
}
