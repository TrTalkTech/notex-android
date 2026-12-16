package app.notex.attachments

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import app.notex.vault.Vault
import app.notex.vault.VaultMarkdown
import java.io.File

object NoteAttachments {
    fun listDocumentFiles(files: List<File>): List<File> =
        files.filter { it.isFile && !DocumentKinds.isImage(it.name) }

    fun listDocumentFiles(vault: Vault, noteId: String): List<File> =
        listDocumentFiles(vault.listNoteMedia(noteId))

    fun resolveLocal(vault: Vault, noteId: String, href: String): File? {
        val raw = href.trim()
        if (raw.isBlank()) return null
        if (raw.contains("://") && !raw.startsWith("file:", ignoreCase = true)) return null
        val path = when {
            raw.startsWith("file:", ignoreCase = true) ->
                runCatching { File(java.net.URI(raw)).name }.getOrNull().orEmpty()
            else -> VaultMarkdown.linkDestination(raw)
        }
        if (path.isBlank() || path.contains("://")) return null
        val name = File(path).name
        if (name.isBlank() || name == Vault.INDEX) return null
        val direct = vault.noteMediaFile(noteId, name)
        if (direct.isFile) return direct
        return vault.listNoteMedia(noteId).firstOrNull {
            it.name.equals(name, ignoreCase = true)
        }
    }

    fun openExternally(context: Context, file: File): Boolean {
        if (!file.isFile) return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val mime = DocumentKinds.mimeOf(file.name, null)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(Intent.createChooser(intent, file.name))
        }.isSuccess
    }
}
