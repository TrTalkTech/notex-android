package app.notex.notes

import app.notex.data.Note
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class NoteListSection(val title: String, val notes: List<Note>)

object NoteListGrouping {
    private val ru = Locale("ru")
    private val monthFmt = DateTimeFormatter.ofPattern("LLLL", ru)
    private val monthYearFmt = DateTimeFormatter.ofPattern("LLLL yyyy", ru)
    private val dayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy", ru)
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun sections(
        notes: List<Note>,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<NoteListSection> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val pinned = notes.filter { it.pinned }.sortedByDescending { it.updatedAt }
        val rest = notes.filter { !it.pinned }.sortedByDescending { it.updatedAt }
        val out = mutableListOf<NoteListSection>()
        if (pinned.isNotEmpty()) out += NoteListSection("Закреплённые", pinned)
        rest.groupBy { sectionTitle(it.updatedAt, today, zone) }
            .toList()
            .sortedByDescending { minUpdated(it.second) }
            .forEach { (title, group) ->
                out += NoteListSection(title, group.sortedByDescending { it.updatedAt })
            }
        return out
    }

    fun countLabel(n: Int): String {
        val n10 = n % 10
        val n100 = n % 100
        val word = when {
            n100 in 11..14 -> "заметок"
            n10 == 1 -> "заметка"
            n10 in 2..4 -> "заметки"
            else -> "заметок"
        }
        return "$n $word"
    }

    fun cardTitle(note: Note): String {
        val plain = NoteMarkup.plain(note.body)
        return note.title.ifBlank {
            plain.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(80).orEmpty()
        }.ifBlank { "Заметка" }
    }

    fun cardPreview(note: Note): String {
        val plain = NoteMarkup.plain(note.body)
        val text = if (note.title.isBlank()) {
            plain.lineSequence().dropWhile { it.isBlank() }.drop(1).joinToString(" ").trim()
        } else {
            plain.replace('\n', ' ').trim()
        }
        return text.ifBlank { "Нет дополнительного текста" }
    }

    fun metaPrefix(updatedAt: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val zoned = Instant.ofEpochMilli(updatedAt).atZone(zone)
        return if (zoned.toLocalDate() == today) zoned.format(timeFmt) else zoned.format(dayFmt)
    }

    private fun sectionTitle(updatedAt: Long, today: LocalDate, zone: ZoneId): String {
        val date = Instant.ofEpochMilli(updatedAt).atZone(zone).toLocalDate()
        return when {
            date == today -> "Сегодня"
            date == today.minusDays(1) -> "Вчера"
            date >= today.minusDays(30) -> "Предыдущие 30 дней"
            date.year == today.year -> date.format(monthFmt).replaceFirstChar { it.titlecase(ru) }
            else -> date.format(monthYearFmt).replaceFirstChar { it.titlecase(ru) }
        }
    }

    private fun minUpdated(notes: List<Note>): Long = notes.maxOf { it.updatedAt }
}
