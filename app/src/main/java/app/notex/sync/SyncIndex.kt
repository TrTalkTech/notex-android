package app.notex.sync

import java.io.File

internal data class IndexEntry(
    val key: String,
    val etag: String,
    val sha256: String,
    val noteId: String = "",
    val deletedAt: Long = 0L,
    val remoteSha256: String = "",
) {
    val tombstone: Boolean get() = deletedAt > 0L
}

internal class SyncIndex(private val file: File) {
    private val byKey = linkedMapOf<String, IndexEntry>()

    fun load(): SyncIndex {
        byKey.clear()
        if (!file.isFile) return this
        file.readLines().forEach { line ->
            if (line.isBlank() || line.startsWith("#")) return@forEach
            val parts = line.split('\t')
            if (parts.size < 3) return@forEach
            val key = unescape(parts[0])
            val entry = IndexEntry(
                key = key,
                etag = S3Client.stripEtag(parts[1]),
                sha256 = parts[2],
                noteId = parts.getOrNull(3)?.let { unescape(it) }.orEmpty(),
                deletedAt = parts.getOrNull(4)?.toLongOrNull() ?: 0L,
                remoteSha256 = parts.getOrNull(5).orEmpty(),
            )
            byKey[key] = entry
        }
        return this
    }

    fun save() {
        file.parentFile?.mkdirs()
        file.writeText(
            byKey.values.joinToString("\n") { entry ->
                listOf(
                    escape(entry.key),
                    entry.etag,
                    entry.sha256,
                    escape(entry.noteId),
                    entry.deletedAt.toString(),
                    entry.remoteSha256,
                ).joinToString("\t")
            } + if (byKey.isEmpty()) "" else "\n",
        )
    }

    fun ofKey(key: String): IndexEntry? = byKey[key]

    fun ofNote(id: String): IndexEntry? {
        if (id.isBlank()) return null
        return byKey.values.firstOrNull { it.noteId == id && !it.tombstone }
            ?: byKey.values.firstOrNull { it.noteId == id }
    }

    fun remember(entry: IndexEntry) {
        val live = entry.copy(deletedAt = 0L)
        byKey.entries.removeIf { it.value.noteId.isNotBlank() && it.value.noteId == live.noteId && it.key != live.key }
        byKey[live.key] = live
    }

    fun tombstone(key: String, noteId: String = "", at: Long, keep: IndexEntry? = null) {
        val last = keep ?: byKey[key]
        byKey[key] = IndexEntry(
            key = key,
            etag = last?.etag.orEmpty(),
            sha256 = last?.sha256.orEmpty(),
            noteId = noteId.ifBlank { last?.noteId.orEmpty() },
            deletedAt = at,
            remoteSha256 = last?.remoteSha256.orEmpty(),
        )
    }

    fun entries(): Collection<IndexEntry> = byKey.values.toList()

    fun keys(): Set<String> = byKey.keys.toSet()

    private fun escape(raw: String): String = raw.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

    private fun unescape(raw: String): String = buildString {
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    't' -> append('\t')
                    'n' -> append('\n')
                    '\\' -> append('\\')
                    else -> append(raw[i + 1])
                }
                i += 2
            } else {
                append(ch)
                i += 1
            }
        }
    }
}
