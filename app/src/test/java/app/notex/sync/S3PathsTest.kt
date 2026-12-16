package app.notex.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class S3PathsTest {
    @Test
    fun normalizesPrefixAndKeepsFolderInside() {
        assertEquals("00 - Mobile/", S3Paths.normalizePrefix(" /00 - Mobile "))
        assertEquals("00 - Mobile/Блокнот.md", S3Paths.join("00 - Mobile", "Блокнот.md"))
        assertEquals("Блокнот.md", S3Paths.relativeToPrefix("00 - Mobile/Блокнот.md", "00 - Mobile"))
        assertNull(S3Paths.relativeToPrefix("Daily/note.md", "00 - Mobile"))
        assertFalse(S3Paths.inPrefix("other/x.md", "00 - Mobile"))
    }

    @Test
    fun tasksAndTrashRoutesSkipNotesAndKeep() {
        assertEquals(S3Paths.VaultRoute.NOTE, S3Paths.route("Tasks.md"))
        assertEquals(S3Paths.VaultRoute.NOTE, S3Paths.route("Блокнот.md"))
        assertEquals(S3Paths.VaultRoute.TASK, S3Paths.route("Tasks/Купить молоко.md"))
        assertEquals(S3Paths.VaultRoute.TRASH, S3Paths.route("Trash/Блокнот__a1b2c3d4.md"))
        assertEquals(S3Paths.VaultRoute.SKIP, S3Paths.route("Trash/attachments/Блокнот/0.bin"))
        assertEquals(S3Paths.VaultRoute.NOTE, S3Paths.route("Папка/ещё.md"))
        assertTrue(S3Paths.skipHidden("00 - Mobile/Tasks/.keep"))
        assertEquals("Блокнот__a1b2c3d4.md", S3Paths.trashFileName("Блокнот", "a1b2c3d4-ffff"))
    }

    @Test
    fun skipsHiddenAndObsidianConfig() {
        assertTrue(S3Paths.skipHidden(".obsidian/app.json"))
        assertTrue(S3Paths.skipHidden("00 - Mobile/.obsidian/workspace.json"))
        assertTrue(S3Paths.skipHidden(".trash/old.md"))
        assertFalse(S3Paths.skipHidden("00 - Mobile/Блокнот.md"))
        assertFalse(S3Paths.skipHidden("00 - Mobile/.notex/settings.json"))
    }

    @Test
    fun rejectsPathTraversalOutOfPrefix() {
        assertFalse(S3Paths.inPrefix("00 - Mobile/../Daily/secret.md", "00 - Mobile"))
        assertFalse(S3Paths.inPrefix("00 - Mobile/../../.obsidian/app.json", "00 - Mobile"))
        assertFalse(S3Paths.inPrefix("../escape.md", "00 - Mobile"))
        assertTrue(S3Paths.inPrefix("00 - Mobile/attachments/Note/a.png", "00 - Mobile"))
        assertEquals("attachments/Note/a.png", S3Paths.attachmentRelative("Note", "a.png"))
    }

    @Test
    fun copyBesideKeepsExtension() {
        assertEquals("00 - Mobile/Блокнот (телефон).md", S3Paths.copyBeside("00 - Mobile/Блокнот.md"))
    }

    @Test
    fun isConflictCopyDetectsObsidianAndPhoneSuffix() {
        assertTrue(S3Paths.isConflictCopy("00 - Mobile/Блокнот (obsidian).md"))
        assertTrue(S3Paths.isConflictCopy("00 - Mobile/Блокнот (obsidian 2).md"))
        assertTrue(S3Paths.isConflictCopy("00 - Mobile/Блокнот (телефон).md"))
        assertTrue(S3Paths.isConflictCopy("00 - Mobile/Блокнот (телефон 3).md"))
        assertFalse(S3Paths.isConflictCopy("00 - Mobile/Блокнот.md"))
        assertFalse(S3Paths.isConflictCopy("00 - Mobile/Заметки про obsidian.md"))
    }
}
