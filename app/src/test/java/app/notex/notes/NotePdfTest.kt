package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotePdfTest {
    @Test
    fun pdf001PlainDocumentUsesTitleAndBody() {
        val text = NotePdf.plainDocument("Покупки", "- молоко\n- хлеб\n")
        assertTrue(text.startsWith("Покупки"))
        assertTrue(text.contains("молоко"))
        assertTrue(text.contains("хлеб"))
    }

    @Test
    fun pdf002BlankTitleFallsBack() {
        assertEquals("Заметка", NotePdf.plainDocument("  ", ""))
    }

    @Test
    fun pdf003WrapBreaksLongLine() {
        val lines = NotePdf.wrapLines(
            "один два три четыре пять шесть",
            measure = { it.length * 10f },
            maxWidth = 50f,
        )
        assertTrue(lines.size >= 3)
        assertTrue(lines.all { it.length * 10 <= 50 })
        assertTrue(lines.any { it.contains("один") })
        assertTrue(lines.any { it.contains("шесть") })
    }

    @Test
    fun pdf004WrapKeepsParagraphBreaks() {
        val lines = NotePdf.wrapLines(
            "первая\n\nвторая",
            measure = { it.length * 10f },
            maxWidth = 1000f,
        )
        assertEquals(listOf("первая", "", "вторая"), lines)
    }
}
