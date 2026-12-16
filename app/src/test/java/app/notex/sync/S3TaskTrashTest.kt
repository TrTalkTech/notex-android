package app.notex.sync

import app.notex.data.NoteEntity
import app.notex.data.NoteKinds
import app.notex.data.showsInNoteList
import app.notex.notes.TaskMeta
import app.notex.vault.Vault
import app.notex.vault.VaultMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class S3TaskTrashTest {
    @Test
    fun tasksAndTrashStayOutOfTheNoteList() {
        val store = MemoryObjectStore()
        store.put("00 - Mobile/Tasks.md", "заметка с именем Tasks\n".toByteArray(), 5)
        store.put("00 - Mobile/Tasks/Купить молоко.md", "2 литра\n".toByteArray(), 5)
        store.put("00 - Mobile/Trash/Старое.md", "старый текст\n".toByteArray(), 5)
        store.put("Daily/не трогать.md", "daily\n".toByteArray(), 5)
        val app = tempDir()
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        val notes = Vault(app).readAllNotes()
        val listed = notes.filter { it.showsInNoteList() }
        assertEquals(listOf("Tasks"), listed.map { it.title })
        assertTrue(listed.single().body.contains("заметка с именем Tasks"))
        val task = notes.single { it.title == "Купить молоко" }
        assertEquals(NoteKinds.TASK, task.kind)
        assertEquals(TaskMeta.OPEN, task.status)
        assertFalse(task.trashed)
        assertTrue(task.body.contains("2 литра"))
        val trashed = notes.single { it.title == "Старое" }
        assertTrue(trashed.trashed)
        assertFalse(trashed.showsInNoteList())
        assertFalse(notes.any { it.body.contains("daily") })
    }

    @Test
    fun missingFoldersGetKeepMarkers() {
        val store = MemoryObjectStore()
        val app = tempDir()
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        assertEquals(0, store.get("00 - Mobile/Tasks/.keep")!!.bytes.size)
        assertEquals(0, store.get("00 - Mobile/Trash/.keep")!!.bytes.size)
        store.resetTracking()
        val second = S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        assertEquals(0, second.uploaded)
        assertFalse(store.methodsUsed().contains("PUT"))
    }

    @Test
    fun emptyTrashDeletesTrashObjectsAndKeepsMarker() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val live = note("live-1", "Живая", "остаётся")
        val gone = note("gone-1", "Старая", "в корзину")
        Vault(app).writeNote(live)
        Vault(app).writeNote(gone)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(live, gone)))
        val trashed = gone.copy(trashed = true, trashedAt = 50, updatedAt = 50)
        Vault(app).writeNote(trashed)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(live, trashed)))
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Trash/") && it.contains("Старая") && it.endsWith(".md") })
        Vault(app).deleteNote(gone.id)
        S3Sync(store, app).sync(
            config,
            S3PushPayload(listOf(live), purgeTrash = true),
        )
        assertTrue(store.keys().none { it.startsWith("00 - Mobile/Trash/") && it.endsWith(".md") })
        assertEquals(0, store.get("00 - Mobile/Trash/.keep")!!.bytes.size)
        assertTrue(store.keys().any { it == "00 - Mobile/Живая.md" })
        assertTrue(Vault(app).readNote(live.id)!!.showsInNoteList())
        assertEquals(null, Vault(app).readNote(gone.id))
    }

    @Test
    fun deleteForeverRemovesOneTrashKey() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val first = note("purge-1", "Первая", "один")
        val second = note("purge-2", "Вторая", "два")
        Vault(app).writeNote(first)
        Vault(app).writeNote(second)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(first, second)))
        val a = first.copy(trashed = true, updatedAt = 40)
        val b = second.copy(trashed = true, updatedAt = 40)
        Vault(app).writeNote(a)
        Vault(app).writeNote(b)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(a, b)))
        Vault(app).deleteNote(first.id)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(b), purgeNoteIds = setOf(first.id)))
        assertTrue(store.keys().none { it.contains("Первая") && it.endsWith(".md") })
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Trash/") && it.contains("Вторая") && it.endsWith(".md") })
        assertTrue(store.get("00 - Mobile/Trash/.keep") != null)
    }

    @Test
    fun taskRoundTripStaysInTasksFolder() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val task = note("task-1", "Купить молоко", "2 литра").copy(
            kind = NoteKinds.TASK,
            status = TaskMeta.OPEN,
            due = "2026-12-10",
            tags = TaskMeta.store(listOf("дом", "магазин")),
        )
        Vault(app).writeNote(task)
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(task)))
        val key = store.keys().single { it.endsWith(".md") && it.contains("Купить") }
        assertTrue(key.startsWith("00 - Mobile/Tasks/"))
        assertFalse(key.contains("/Trash/"))
        val text = store.get(key)!!.bytes.decodeToString()
        assertTrue(text.contains("kind: task"))
        assertTrue(text.contains("status: open"))
        assertTrue(text.contains("due: \"2026-12-10\""))
        assertTrue(text.contains("tags: [дом, магазин]"))
        val other = tempDir()
        val pulled = S3Sync(store, other).sync(vaultConfig(), S3PushPayload(emptyList()))
        val imported = pulled.notes.single { it.title == "Купить молоко" }
        assertEquals(NoteKinds.TASK, imported.kind)
        assertEquals("2026-12-10", imported.due)
        assertEquals(listOf("дом", "магазин"), TaskMeta.list(imported.tags))
        assertTrue(pulled.notes.none { it.showsInNoteList() && it.title == "Купить молоко" })
    }

    @Test
    fun restoreReturnsNoteToRootAndTaskToTasks() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val noteItem = note("back-note", "Блокнот", "текст")
        val task = note("back-task", "Позвонить", "маме").copy(kind = NoteKinds.TASK, status = TaskMeta.DOING)
        Vault(app).writeNote(noteItem)
        Vault(app).writeNote(task)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(noteItem, task)))
        val trashedNote = noteItem.copy(trashed = true, updatedAt = 80)
        val trashedTask = task.copy(trashed = true, updatedAt = 80)
        Vault(app).writeNote(trashedNote)
        Vault(app).writeNote(trashedTask)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(trashedNote, trashedTask)))
        assertFalse(store.keys().contains("00 - Mobile/Блокнот.md"))
        val restoredNote = trashedNote.copy(trashed = false, trashedAt = 0L, updatedAt = 90)
        val restoredTask = trashedTask.copy(trashed = false, trashedAt = 0L, updatedAt = 90)
        Vault(app).writeNote(restoredNote)
        Vault(app).writeNote(restoredTask)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(restoredNote, restoredTask)))
        assertTrue(store.get("00 - Mobile/Блокнот.md")!!.bytes.decodeToString().contains("текст"))
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Tasks/") && it.contains("Позвонить") })
        assertTrue(store.keys().none { it.startsWith("00 - Mobile/Trash/") && it.endsWith(".md") })
        assertFalse(Vault(app).readNote(noteItem.id)!!.trashed)
        assertEquals(NoteKinds.TASK, Vault(app).readNote(task.id)!!.kind)
        assertFalse(Vault(app).readNote(task.id)!!.trashed)
    }

    @Test
    fun remoteEditBeatsLocalTrash() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("edit-live", "Спор", "phone")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = "00 - Mobile/Спор.md"
        val remote = store.get(key)!!.bytes.decodeToString().replace("phone", "REMOTE-LIVE")
        store.put(key, remote.toByteArray(), 9_999_999)
        val trashed = item.copy(trashed = true, updatedAt = 90)
        Vault(app).writeNote(trashed)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(trashed)))
        assertTrue(store.get(key)!!.bytes.decodeToString().contains("REMOTE-LIVE"))
        assertFalse(Vault(app).readNote(item.id)!!.trashed)
        assertTrue(store.keys().none { it.startsWith("00 - Mobile/Trash/") && it.endsWith(".md") })
    }

    @Test
    fun taskMarkdownRoundTripKeepsMeta() {
        val task = note("milk", "Купить молоко", "2 литра").copy(
            kind = NoteKinds.TASK,
            status = TaskMeta.OPEN,
            due = "2026-12-10",
            tags = TaskMeta.store(listOf("дом", "магазин", "дом")),
        )
        val text = VaultMarkdown.noteMarkdown(task)
        val back = VaultMarkdown.noteFromMarkdown(text, "milk", "Купить молоко", 1)
        assertEquals(NoteKinds.TASK, back.kind)
        assertEquals(TaskMeta.OPEN, back.status)
        assertEquals("2026-12-10", back.due)
        assertEquals(listOf("дом", "магазин"), TaskMeta.list(back.tags))
        assertEquals("2 литра", back.body.trim())
    }

    private fun vaultConfig() = S3Config(
        endpoint = "http://127.0.0.1",
        region = "us-east-1",
        bucket = "obsidian-main",
        accessKey = "x",
        secretKey = "y",
        pathStyle = true,
        prefix = "00 - Mobile",
        mode = S3Mode.VAULT_FOLDER,
        syncDeletions = true,
    )

    private fun note(id: String, title: String, body: String) = NoteEntity(
        id = id,
        createdAt = 1,
        updatedAt = 2,
        title = title,
        body = body,
        trashed = false,
    )

    private fun tempDir(): File = File.createTempFile("s3task", "dir").apply {
        delete()
        mkdirs()
    }
}
