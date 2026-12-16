package app.notex.notes

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

object TaskMeta {
    const val OPEN = "open"
    const val DOING = "doing"
    const val DONE = "done"

    private val duePattern = Regex("""\d{4}-\d{2}-\d{2}""")

    fun normalizeStatus(raw: String): String = when (raw.trim()) {
        DOING -> DOING
        DONE -> DONE
        else -> OPEN
    }

    fun nextStatus(raw: String): String = when (raw.trim()) {
        DOING -> DONE
        DONE -> OPEN
        else -> DOING
    }

    fun label(raw: String): String = when (raw.trim()) {
        DOING -> "В работе"
        DONE -> "Готово"
        else -> "Inbox"
    }

    fun normalizeDue(raw: String): String {
        val text = raw.trim().trim('"')
        if (text.isEmpty() || !duePattern.matches(text)) return ""
        return try {
            LocalDate.parse(text).toString()
        } catch (_: Exception) {
            ""
        }
    }

    fun dueFromUtcMillis(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

    fun list(stored: String): List<String> {
        if (stored.isBlank()) return emptyList()
        val parts = if (stored.contains('\n')) stored.split('\n') else splitLoose(stored)
        return normalize(parts)
    }

    fun store(tags: Iterable<String>): String = normalize(tags).joinToString("\n")

    fun fromYaml(raw: String): String = store(splitLoose(raw))

    fun formatYaml(stored: String): String {
        val tags = list(stored)
        if (tags.isEmpty()) return "[]"
        return tags.joinToString(prefix = "[", postfix = "]") { item ->
            val quote = item.any { it.isWhitespace() || it in ":#{}[]&*!|>'\"%@`" || it == ',' }
            if (quote) "\"" + item.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" else item
        }
    }

    private fun splitLoose(raw: String): List<String> {
        var text = raw.trim()
        if (text.startsWith("[") && text.endsWith("]")) text = text.substring(1, text.length - 1)
        if (text.isBlank()) return emptyList()
        return text.split(',')
    }

    private fun normalize(raw: Iterable<String>): List<String> {
        val out = LinkedHashSet<String>()
        raw.forEach { piece ->
            val tag = piece.trim().removeSurrounding("\"").trim()
            if (tag.isNotEmpty() && tag !in out) out += tag
        }
        return out.toList()
    }
}
