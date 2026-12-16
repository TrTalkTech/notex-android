package app.notex.notes

import app.notex.data.Note
import app.notex.data.NoteKinds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TaskListGroupingTest {
    private val today = LocalDate.of(2026, 12, 9)

    @Test
    fun groupsOverdueTodayLaterUndatedThenDone() {
        val tasks = listOf(
            task("later", "Позже", due = "2026-12-20"),
            task("done", "Сделано", due = "2026-12-01", status = TaskMeta.DONE),
            task("none", "Без дня"),
            task("today", "Сегодня", due = "2026-12-09"),
            task("late", "Просрочено", due = "2026-12-01"),
        )
        val titles = TaskListGrouping.sections(tasks, today).map { it.title }
        assertEquals(listOf("Просроченные", "Сегодня", "Позже", "Без даты", "Готово"), titles)
        assertEquals("Просрочено", TaskListGrouping.sections(tasks, today)[0].tasks.single().title)
        assertEquals("Сделано", TaskListGrouping.sections(tasks, today).last().tasks.single().title)
    }

    @Test
    fun hidesDoneSectionWhenRequested() {
        val tasks = listOf(
            task("open", "Открыта"),
            task("done", "Сделано", status = TaskMeta.DONE),
        )
        val titles = TaskListGrouping.sections(tasks, today, includeDone = false).map { it.title }
        assertEquals(listOf("Без даты"), titles)
        assertFalse(titles.contains("Готово"))
    }

    @Test
    fun tagRowsExcludeCompletedFromCounts() {
        val tasks = listOf(
            task("a", "Одна", tags = listOf("дом")),
            task("b", "Две", tags = listOf("дом"), status = TaskMeta.DONE),
            task("c", "Три", tags = listOf("магазин")),
            task("d", "Четыре"),
        )
        val rows = TaskListGrouping.tagRows(tasks)
        assertEquals(listOf("дом" to 1, "магазин" to 1, "Без тега" to 1), rows.map { it.label to it.count })
        assertTrue(TaskListGrouping.acceptsTagFilter(tasks[3], ""))
        assertFalse(TaskListGrouping.acceptsTagFilter(tasks[0], ""))
    }

    @Test
    fun chipsCountTagsAndHideZeros() {
        val tasks = listOf(
            task("a", "Одна", tags = listOf("дом", "магазин")),
            task("b", "Две", tags = listOf("дом")),
            task("c", "Три", tags = listOf("Альфа")),
        )
        val chips = TaskListGrouping.chips(tasks)
        assertEquals("Все", chips.first().label)
        assertEquals(listOf("Альфа · 1", "дом · 2", "магазин · 1"), chips.drop(1).map { it.label })
        assertTrue(TaskListGrouping.accepts(tasks[0], "магазин"))
        assertTrue(TaskListGrouping.accepts(tasks[0], "дом"))
        assertFalse(TaskListGrouping.accepts(tasks[1], "магазин"))
        assertTrue(TaskListGrouping.accepts(tasks[1], null))
    }

    @Test
    fun byStatusOrdersActiveByDueBuckets() {
        val tasks = listOf(
            task("later", "Позже", due = "2026-12-20", status = TaskMeta.OPEN),
            task("late", "Просрочено", due = "2026-12-01", status = TaskMeta.OPEN),
            task("doing", "Сейчас", status = TaskMeta.DOING),
        )
        val open = TaskListGrouping.byStatus(tasks, TaskMeta.OPEN, today).map { it.title }
        assertEquals(listOf("Просрочено", "Позже"), open)
        assertEquals(listOf("Сейчас"), TaskListGrouping.byStatus(tasks, TaskMeta.DOING, today).map { it.title })
    }

    @Test
    fun statusCyclesOpenDoingDoneOpen() {
        assertEquals(TaskMeta.DOING, TaskMeta.nextStatus(TaskMeta.OPEN))
        assertEquals(TaskMeta.DONE, TaskMeta.nextStatus(TaskMeta.DOING))
        assertEquals(TaskMeta.OPEN, TaskMeta.nextStatus(TaskMeta.DONE))
        assertEquals(TaskMeta.DOING, TaskMeta.nextStatus(""))
        assertEquals("Inbox", TaskMeta.label(TaskMeta.OPEN))
        assertEquals("В работе", TaskMeta.label(TaskMeta.DOING))
        assertEquals("Готово", TaskMeta.label(TaskMeta.DONE))
        assertEquals(listOf("дом"), TaskMeta.list(TaskMeta.store(listOf(" дом ", "", "дом"))))
    }

    private fun task(
        id: String,
        title: String,
        due: String = "",
        status: String = TaskMeta.OPEN,
        tags: List<String> = emptyList(),
    ) = Note(
        id = id,
        createdAt = 1,
        updatedAt = 2,
        title = title,
        body = "",
        kind = NoteKinds.TASK,
        status = status,
        due = due,
        tags = TaskMeta.store(tags),
    )
}
