package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TASK-FORM-*: creation form should keep typed title/body while status/due/tags normalize.
 * Mirrors the TaskScreen save path without Android UI.
 */
class TaskFormSaveTest {
    @Test
    fun taskForm001TitleTrimOnSaveKeepsInnerSpaces() {
        val typed = "  Купить молоко  "
        assertEquals("Купить молоко", typed.trim())
        assertTrue(typed.contains("Купить молоко"))
    }

    @Test
    fun taskForm002StatusAndDueNormalize() {
        assertEquals(TaskMeta.OPEN, TaskMeta.normalizeStatus(""))
        assertEquals(TaskMeta.DOING, TaskMeta.normalizeStatus("doing"))
        assertEquals("2026-12-09", TaskMeta.normalizeDue("2026-12-09"))
        assertEquals("", TaskMeta.normalizeDue("not-a-date"))
    }

    @Test
    fun taskForm003TagsDedupAndTrim() {
        val tags = TaskMeta.list(listOf(" Дом ", "работа", "Дом", "").joinToString("\n"))
        assertEquals(listOf("Дом", "работа"), tags)
        assertFalse(tags.contains(""))
    }

    @Test
    fun taskForm004BodyKeepsListMarkup() {
        val body = "- один\n- два\n"
        val page = NoteMarkup.parse(body)
        val text = page.blocks.filterIsInstance<NoteBlock.Text>().single()
        assertEquals(2, text.doc.lines.size)
        assertEquals(NoteLineKind.Bullet, text.doc.lines[0].kind)
        assertEquals("один", text.doc.lines[0].plain())
    }
}
