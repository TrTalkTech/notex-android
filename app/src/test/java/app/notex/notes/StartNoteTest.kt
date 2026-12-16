package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartNoteTest {
    @Test
    fun approvedWordingSurvivesTheEditor() {
        val stored = StartNote.entity(1_700_000_000_000L)
        assertEquals(StartNote.ID, stored.id)
        assertEquals("С чего начать", stored.title)
        assertFalse(stored.pinned)
        assertFalse(stored.trashed)
        val text = stored.body
        listOf(
            "Папка в бакете",
            "Не оставляйте",
            "Переносить удаления",
            "Проверить подключение",
            "Подключение проверено",
            "manifest.json",
            "Название (obsidian).md",
            "00 - Mobile",
            "Забыть ключи",
            "Remotely Save",
        ).forEach { phrase ->
            assertTrue(phrase, text.contains(phrase))
        }
        assertTrue(text.contains("- [ ]"))
        assertTrue(text.contains("## Одна папка для телефона"))
        assertEquals(text, NoteMarkup.canonical(text))
    }
}
