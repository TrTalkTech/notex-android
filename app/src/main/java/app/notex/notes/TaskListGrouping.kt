package app.notex.notes

import app.notex.data.Note
import java.text.Collator
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

data class TaskSection(val title: String, val tasks: List<Note>)

data class TaskChip(val tag: String?, val label: String, val count: Int = 0)

object TaskListGrouping {
    private val dayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val collator = Collator.getInstance(Locale("ru"))

    fun chips(tasks: List<Note>): List<TaskChip> {
        val counts = linkedMapOf<String, Int>()
        tasks.forEach { task ->
            TaskMeta.list(task.tags).forEach { tag ->
                counts[tag] = (counts[tag] ?: 0) + 1
            }
        }
        val tags = counts.entries.sortedWith { left, right -> collator.compare(left.key, right.key) }
        return listOf(TaskChip(null, "Все")) + tags.map { (tag, count) -> TaskChip(tag, "$tag · $count", count) }
    }

    /** Tag rows for the Tags mode: counts exclude completed (`done`) tasks. */
    fun tagRows(tasks: List<Note>): List<TaskChip> {
        val active = tasks.filter { it.status != TaskMeta.DONE }
        val counts = linkedMapOf<String, Int>()
        var untagged = 0
        active.forEach { task ->
            val tags = TaskMeta.list(task.tags)
            if (tags.isEmpty()) {
                untagged += 1
            } else {
                tags.forEach { tag -> counts[tag] = (counts[tag] ?: 0) + 1 }
            }
        }
        val rows = counts.entries
            .sortedWith { left, right -> collator.compare(left.key, right.key) }
            .map { (tag, count) -> TaskChip(tag, tag, count) }
        return if (untagged > 0) rows + TaskChip("", "Без тега", untagged) else rows
    }

    fun accepts(task: Note, tag: String?): Boolean =
        tag == null || tag in TaskMeta.list(task.tags)

    fun acceptsTagFilter(task: Note, tag: String?): Boolean = when {
        tag == null -> true
        tag.isEmpty() -> TaskMeta.list(task.tags).isEmpty()
        else -> tag in TaskMeta.list(task.tags)
    }

    fun sections(tasks: List<Note>, today: LocalDate, includeDone: Boolean = true): List<TaskSection> {
        val done = tasks.filter { it.status == TaskMeta.DONE }
        val open = tasks.filter { it.status != TaskMeta.DONE }
        val grouped = open.groupBy { bucket(it, today) }
        val out = mutableListOf<TaskSection>()
        listOf(
            "overdue" to "Просроченные",
            "today" to "Сегодня",
            "later" to "Позже",
            "none" to "Без даты",
        ).forEach { (key, title) ->
            val items = grouped[key].orEmpty()
            if (items.isEmpty()) return@forEach
            val sorted = when (key) {
                "overdue", "later" -> items.sortedWith(compareBy({ it.due }, { it.title.lowercase() }))
                else -> items.sortedBy { it.title.lowercase() }
            }
            out += TaskSection(title, sorted)
        }
        if (includeDone && done.isNotEmpty()) {
            out += TaskSection("Готово", done.sortedByDescending { it.updatedAt })
        }
        return out
    }

    fun byStatus(tasks: List<Note>, status: String, today: LocalDate): List<Note> {
        val key = TaskMeta.normalizeStatus(status)
        val matched = tasks.filter { TaskMeta.normalizeStatus(it.status) == key }
        return if (key == TaskMeta.DONE) {
            matched.sortedByDescending { it.updatedAt }
        } else {
            matched.sortedWith(
                compareBy<Note> { statusSortKey(it, today) }
                    .thenBy { it.due.ifBlank { "9999-99-99" } }
                    .thenBy { it.title.lowercase() },
            )
        }
    }

    fun formatDue(due: String): String {
        val date = parseDue(due) ?: return ""
        return date.format(dayFmt)
    }

    fun parseDue(due: String): LocalDate? {
        val text = TaskMeta.normalizeDue(due)
        if (text.isEmpty()) return null
        return try {
            LocalDate.parse(text)
        } catch (_: Exception) {
            null
        }
    }

    fun overdue(task: Note, today: LocalDate): Boolean {
        if (task.status == TaskMeta.DONE) return false
        val due = parseDue(task.due) ?: return false
        return due < today
    }

    private fun statusSortKey(task: Note, today: LocalDate): Int = when (bucket(task, today)) {
        "overdue" -> 0
        "today" -> 1
        "later" -> 2
        else -> 3
    }

    private fun bucket(task: Note, today: LocalDate): String {
        val due = parseDue(task.due) ?: return "none"
        return when {
            due < today -> "overdue"
            due == today -> "today"
            else -> "later"
        }
    }
}
