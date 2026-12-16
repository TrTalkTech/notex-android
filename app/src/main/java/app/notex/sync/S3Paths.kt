package app.notex.sync

object S3Paths {
    const val ATTACHMENTS_DIR = "attachments"
    const val NOTEX_DIR = ".notex"
    const val TASKS_DIR = "Tasks"
    const val TRASH_DIR = "Trash"
    const val KEEP_NAME = ".keep"

    enum class VaultRoute { NOTE, TASK, TRASH, SKIP }
    private val CONFLICT_COPY_STEM = Regex(""" \((obsidian|телефон)( \d+)?\)$""")

    fun normalizePrefix(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/').trim('/')
        return if (trimmed.isEmpty()) "" else "$trimmed/"
    }

    fun join(prefix: String, relative: String): String {
        val path = relative.replace('\\', '/').trimStart('/')
        return normalizePrefix(prefix) + path
    }

    fun canonicalSegments(key: String): List<String>? {
        val out = ArrayList<String>()
        key.replace('\\', '/').split('/').forEach { part ->
            when {
                part.isEmpty() || part == "." -> Unit
                part == ".." -> if (out.isEmpty()) return null else out.removeAt(out.lastIndex)
                else -> out += part
            }
        }
        return out
    }

    fun canonicalKey(key: String): String? = canonicalSegments(key)?.joinToString("/")

    fun relativeToPrefix(key: String, prefix: String): String? {
        val canon = canonicalKey(key) ?: return null
        val head = canonicalKey(prefix.trim('/')) ?: return null
        if (head.isEmpty()) return canon
        if (canon == head) return ""
        if (!canon.startsWith("$head/")) return null
        return canon.removePrefix("$head/")
    }

    fun inPrefix(key: String, prefix: String): Boolean = relativeToPrefix(key, prefix) != null

    fun skipHidden(key: String): Boolean {
        val parts = canonicalSegments(key) ?: return true
        return parts.any { part ->
            part.startsWith('.') && !part.equals(NOTEX_DIR, ignoreCase = true)
        }
    }

    fun parentKey(key: String): String {
        val canon = canonicalKey(key) ?: return ""
        val slash = canon.lastIndexOf('/')
        return if (slash < 0) "" else canon.substring(0, slash + 1)
    }

    fun fileName(key: String): String {
        val canon = canonicalKey(key) ?: return key.substringAfterLast('/').substringAfterLast('\\')
        return canon.substringAfterLast('/')
    }

    fun stem(name: String): String {
        val base = fileName(name)
        val slash = base.lastIndexOf('.')
        return if (slash <= 0) base else base.substring(0, slash)
    }

    fun safeFileName(title: String, id: String): String {
        val cleaned = title.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "-")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(80)
        return cleaned.ifBlank { id }
    }

    fun copyBeside(key: String, label: String = "телефон"): String {
        val name = fileName(key)
        val dir = parentKey(key)
        val dot = name.lastIndexOf('.')
        val stem = if (dot <= 0) name else name.substring(0, dot)
        val ext = if (dot <= 0) "" else name.substring(dot)
        return "$dir$stem ($label)$ext"
    }

    fun isConflictCopy(key: String): Boolean =
        CONFLICT_COPY_STEM.containsMatchIn(stem(key))

    fun isMarkdown(key: String): Boolean = canonicalKey(key)?.endsWith(".md", ignoreCase = true) == true

    fun route(relative: String): VaultRoute {
        val parts = relative.replace('\\', '/').trim('/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return VaultRoute.SKIP
        if (parts.any { it == ATTACHMENTS_DIR || it == NOTEX_DIR }) return VaultRoute.SKIP
        if (parts.size == 1) return VaultRoute.NOTE
        return when (parts.first()) {
            TASKS_DIR -> VaultRoute.TASK
            TRASH_DIR -> VaultRoute.TRASH
            else -> VaultRoute.NOTE
        }
    }

    fun underFolder(relative: String, folder: String): Boolean {
        val rel = relative.replace('\\', '/').trim('/')
        return rel == folder || rel.startsWith("$folder/")
    }

    fun trashFileName(title: String, id: String): String {
        val base = safeFileName(title, id)
        val tail = id.take(8).ifBlank { "note" }
        return "${base}__$tail.md"
    }

    fun attachmentRelative(noteStem: String, fileName: String): String =
        "$ATTACHMENTS_DIR/${safeFileName(noteStem, "note")}/${fileName(fileName)}"
}
