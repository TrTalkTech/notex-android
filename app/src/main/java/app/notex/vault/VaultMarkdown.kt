package app.notex.vault

import app.notex.data.NoteEntity
import app.notex.data.NoteKinds
import app.notex.notes.TaskMeta

object VaultMarkdown {
    data class Parsed(val meta: Map<String, String>, val body: String)

    fun noteMarkdown(note: NoteEntity, body: String = note.body): String {
        val trimmed = body.trimStart().trimEnd('\n')
        val task = note.kind == NoteKinds.TASK
        val meta = linkedMapOf(
            "id" to note.id,
            "title" to note.title,
            "created" to note.createdAt.toString(),
            "updated" to note.updatedAt.toString(),
            "kind" to if (task) NoteKinds.TASK else NoteKinds.NOTE,
        )
        if (task) {
            meta["status"] = TaskMeta.normalizeStatus(note.status)
            meta["due"] = TaskMeta.normalizeDue(note.due)
            meta["tags"] = TaskMeta.formatYaml(note.tags)
        }
        meta["trashed"] = note.trashed.toString()
        if (note.trashedAt > 0L) meta["trashedAt"] = note.trashedAt.toString()
        if (note.originKey.isNotBlank()) meta["originKey"] = note.originKey
        meta["pinned"] = note.pinned.toString()
        return document(
            meta,
            if (trimmed.isEmpty()) "" else "$trimmed\n",
            rawKeys = if (task) setOf("tags") else emptySet(),
        )
    }

    fun document(meta: Map<String, String>, body: String, rawKeys: Set<String> = emptySet()): String = buildString {
        append("---\n")
        meta.forEach { (key, value) ->
            append(key).append(": ").append(renderedValue(key, value, rawKeys)).append('\n')
        }
        append("---\n\n")
        append(body.trimStart().trimEnd('\n'))
        if (isNotEmpty() && !endsWith("\n")) append('\n')
    }

    fun parse(raw: String): Parsed {
        val text = raw.replace("\r\n", "\n")
        if (!text.startsWith("---\n")) {
            return Parsed(emptyMap(), normalizeBody(text))
        }
        val end = text.indexOf("\n---", 4)
        if (end < 0) return Parsed(emptyMap(), normalizeBody(text))
        val yaml = text.substring(4, end)
        val rest = text.substring(end + 4).trimStart('\n', '\r')
        val meta = linkedMapOf<String, String>()
        yaml.lineSequence().forEach { line ->
            val cut = line.indexOf(':')
            if (cut <= 0) return@forEach
            val key = line.substring(0, cut).trim()
            if (key.isEmpty()) return@forEach
            meta[key] = unquote(line.substring(cut + 1).trim())
        }
        return Parsed(meta, normalizeBody(rest))
    }

    fun noteFromMarkdown(
        raw: String,
        idHint: String,
        titleHint: String,
        updatedHint: Long,
    ): app.notex.data.NoteEntity {
        val parsed = parse(raw)
        val heading = Regex("^# (.+)\\n?").find(parsed.body)
        val headingTitle = heading?.groupValues?.get(1)?.trim().orEmpty()
        val yamlTitle = parsed.meta["title"].orEmpty()
        val title = yamlTitle.ifBlank { headingTitle }.ifBlank { titleHint }
        val body = if (heading != null && headingTitle == title.trim()) {
            parsed.body.removePrefix(heading.value).trimStart('\n')
        } else {
            parsed.body
        }
        val id = parsed.meta["id"].orEmpty().ifBlank { idHint }
        val kind = parsed.meta["kind"].orEmpty().ifBlank { NoteKinds.NOTE }
        val task = kind == NoteKinds.TASK
        return NoteEntity(
            id = id,
            createdAt = parsed.meta["created"]?.toLongOrNull() ?: updatedHint,
            updatedAt = parsed.meta["updated"]?.toLongOrNull() ?: updatedHint,
            title = title,
            body = body.trimEnd(),
            trashed = parsed.meta["trashed"] == "true",
            pinned = parsed.meta["pinned"] == "true",
            kind = if (task) NoteKinds.TASK else NoteKinds.NOTE,
            status = if (task) TaskMeta.normalizeStatus(parsed.meta["status"].orEmpty()) else parsed.meta["status"].orEmpty(),
            due = if (task) TaskMeta.normalizeDue(parsed.meta["due"].orEmpty()) else TaskMeta.normalizeDue(parsed.meta["due"].orEmpty()),
            tags = TaskMeta.fromYaml(parsed.meta["tags"].orEmpty()),
            trashedAt = parsed.meta["trashedAt"]?.toLongOrNull() ?: 0L,
            originKey = parsed.meta["originKey"].orEmpty(),
        )
    }

    fun imageRefs(markdown: String): List<String> {
        val found = linkedSetOf<String>()
        Regex("""!\[[^\]]*]\(([^)]+)\)""").findAll(markdown).forEach { match ->
            val target = linkDestination(match.groupValues[1])
            if (target.isNotBlank() && !target.contains("://") && !target.startsWith("mindspace://")) {
                found += target.replace('\\', '/')
            }
        }
        return found.toList()
    }

    /** Obsidian vault paths may contain spaces; only strip a trailing `"title"` / `'title'`. */
    fun linkDestination(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("<")) {
            return trimmed.removePrefix("<").substringBefore(">").trim().replace('\\', '/')
        }
        val withoutTitle = trimmed.replace(Regex("""\s+("([^"\\]|\\.)*"|'([^'\\]|\\.)*')\s*$"""), "").trim()
        return withoutTitle.trim('"').replace('\\', '/')
    }

    private fun normalizeBody(raw: String): String {
        val trimmed = raw.trimEnd()
        return if (trimmed.isEmpty()) "" else "$trimmed\n"
    }

    private fun unquote(raw: String): String {
        if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            return raw.substring(1, raw.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }
        return raw
    }

    private fun renderedValue(key: String, raw: String, rawKeys: Set<String>): String {
        if (key in rawKeys) return raw
        if (key == "due") return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return yamlValue(raw)
    }

    private fun yamlValue(raw: String): String {
        if (raw.isEmpty()) return "\"\""
        val needsQuote = raw.any { it in ":#{}[],&*!|>'\"%@`" || it.isWhitespace() }
        return if (needsQuote) "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" else raw
    }
}
