package app.notex.notes

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import app.notex.data.NoteEntity
import app.notex.data.NoteKinds
import app.notex.sync.S3Paths
import app.notex.vault.Vault
import app.notex.vault.VaultMarkdown
import java.io.BufferedOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object NoteArchiveExport {
    data class Result(val file: File, val noteCount: Int, val taskCount: Int, val trashCount: Int)

    fun build(filesDir: File, cacheDir: File, notes: List<NoteEntity>): Result {
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
        val dir = File(cacheDir, "share").also { it.mkdirs() }
        val target = File(dir, "NoteX-archive-$stamp.zip")
        val vault = Vault(filesDir)
        var notesN = 0
        var tasksN = 0
        var trashN = 0
        ZipOutputStream(BufferedOutputStream(target.outputStream())).use { zip ->
            val used = mutableSetOf<String>()
            notes.forEach { note ->
                val folder = when {
                    note.trashed -> {
                        trashN += 1
                        "Trash"
                    }
                    note.kind == NoteKinds.TASK -> {
                        tasksN += 1
                        "Tasks"
                    }
                    else -> {
                        notesN += 1
                        "Notes"
                    }
                }
                val stem = uniqueStem(S3Paths.safeFileName(note.title, note.id), used, folder)
                zip.putNextEntry(ZipEntry("$folder/$stem.md"))
                zip.write(VaultMarkdown.noteMarkdown(note).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                vault.noteDir(note.id).listFiles()
                    ?.filter { it.isFile && it.name != Vault.INDEX }
                    ?.forEach { media ->
                        zip.putNextEntry(ZipEntry("$folder/attachments/$stem/${media.name}"))
                        media.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
            val readme = buildString {
                appendLine("NoteX archive")
                appendLine("Exported: $stamp")
                appendLine("Notes: $notesN")
                appendLine("Tasks: $tasksN")
                appendLine("Trash: $trashN")
            }
            zip.putNextEntry(ZipEntry("README.txt"))
            zip.write(readme.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return Result(target, notesN, tasksN, trashN)
    }

    fun share(context: Context, file: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "NoteX archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Экспорт архива NoteX"))
    }

    private fun uniqueStem(base: String, used: MutableSet<String>, folder: String): String {
        var stem = base.ifBlank { "note" }
        var key = "$folder/$stem"
        var n = 2
        while (key in used) {
            stem = "$base-$n"
            key = "$folder/$stem"
            n += 1
        }
        used += key
        return stem
    }
}
