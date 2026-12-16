package app.notex.attachments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentKindsTest {
    @Test
    fun classifiesPreviewableKinds() {
        assertTrue(DocumentKinds.isPdf("sample.pdf"))
        assertTrue(DocumentKinds.isOffice("brief.docx"))
        assertTrue(DocumentKinds.isSpreadsheet("grid.xlsx"))
        assertTrue(DocumentKinds.isImage("0.JPG"))
        assertTrue(DocumentKinds.isText("readme.md"))
        assertTrue(DocumentKinds.canPreviewInApp("deck.pptx"))
        assertFalse(DocumentKinds.canPreviewInApp("archive.zip"))
    }

    @Test
    fun mimeOfGuessesCommonTypes() {
        assertEquals("application/pdf", DocumentKinds.mimeOf("a.pdf", null))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            DocumentKinds.mimeOf("a.docx", null),
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            DocumentKinds.mimeOf("a.xlsx", null),
        )
        assertEquals("image/jpeg", DocumentKinds.mimeOf("a.jpg", "application/octet-stream"))
    }
}
