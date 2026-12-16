package app.notex.notes

import app.notex.data.Note
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteListGroupingTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 11, 19)
    private val now = today.atTime(21, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun noteList001GroupsTodayThirtyDaysAndMonth() {
        val notes = listOf(
            note("a", today.atTime(21, 2), "Сегодняшняя"),
            note("b", today.minusDays(5).atTime(10, 0), "Неделю назад"),
            note("c", LocalDate.of(2026, 10, 4).atTime(12, 0), "Октябрьская"),
            note("d", LocalDate.of(2025, 9, 27).atTime(9, 0), "Прошлый год"),
        )
        val sections = NoteListGrouping.sections(notes, now, zone)
        assertEquals("Сегодня", sections[0].title)
        assertEquals("Предыдущие 30 дней", sections[1].title)
        assertEquals("Октябрь", sections[2].title)
        assertTrue(sections[3].title.contains("2025"))
    }

    @Test
    fun noteList002PinnedSectionComesFirst() {
        val notes = listOf(
            note("a", today.atTime(12, 0), "Обычная"),
            note("b", today.minusDays(40).atTime(12, 0), "Старая", pinned = true),
        )
        val sections = NoteListGrouping.sections(notes, now, zone)
        assertEquals("Закреплённые", sections.first().title)
        assertEquals("b", sections.first().notes.single().id)
        assertEquals("Сегодня", sections[1].title)
    }

    @Test
    fun noteList003CountLabel() {
        assertEquals("1 заметка", NoteListGrouping.countLabel(1))
        assertEquals("2 заметки", NoteListGrouping.countLabel(2))
        assertEquals("35 заметок", NoteListGrouping.countLabel(35))
        assertEquals("21 заметка", NoteListGrouping.countLabel(21))
    }

    @Test
    fun noteList005EmptyPreviewPlaceholder() {
        val empty = note("a", today.atTime(12, 0), "Пустая карточка").copy(body = "")
        assertEquals("Нет дополнительного текста", NoteListGrouping.cardPreview(empty))
    }

    @Test
    fun noteList004TodayMetaIsTime() {
        val at = today.atTime(21, 2).atZone(zone).toInstant().toEpochMilli()
        assertEquals("21:02", NoteListGrouping.metaPrefix(at, now, zone))
        val old = LocalDate.of(2026, 10, 13).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals("13.10.2026", NoteListGrouping.metaPrefix(old, now, zone))
    }

    private fun note(
        id: String,
        local: java.time.LocalDateTime,
        title: String,
        pinned: Boolean = false,
    ) = Note(
        id = id,
        createdAt = local.atZone(zone).toInstant().toEpochMilli(),
        updatedAt = local.atZone(zone).toInstant().toEpochMilli(),
        title = title,
        body = "превью",
        pinned = pinned,
    )
}
