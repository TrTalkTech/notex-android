package app.notex.sync

import app.notex.data.NoteEntity
import app.notex.vault.Vault
import app.notex.vault.VaultMarkdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class S3SyncTest {
    @Test
    fun archiveRoundTripIntoEmptyApp() {
        val store = MemoryObjectStore()
        val phone = tempDir()
        val note = note("note-1", "Покупки", "- молоко\n- хлеб")
        Vault(phone).writeNote(note)
        File(Vault(phone).noteDir(note.id), "0.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        File(File(phone, "memory/mem-1"), "index.md").apply {
            parentFile?.mkdirs()
            writeText("# Статья\n\nтекст\n")
        }
        File(File(phone, "memory/mem-1"), "highlights.json").writeText("[]")
        val config = archiveConfig()
        val pushed = S3Sync(store, phone).sync(config, S3PushPayload(listOf(note)))
        assertTrue(pushed.uploaded >= 2)
        assertTrue(store.keys().any { it.endsWith("notes/note-1/index.md") })
        assertTrue(store.keys().any { it.endsWith("notes/note-1/0.jpg") })
        assertFalse(store.keys().any { it.contains("memory/") })
        store.put("memory/leftover/index.md", "# leftover\n".toByteArray(), 1_700_000_000)

        val clean = tempDir()
        val pulled = S3Sync(store, clean).sync(config, S3PushPayload(emptyList()))
        assertTrue(pulled.downloaded >= 2)
        val restored = Vault(clean).readNote("note-1")
        assertNotNull(restored)
        assertEquals("Покупки", restored!!.title)
        assertTrue(restored.body.contains("молоко"))
        assertTrue(File(clean, "notes/note-1/0.jpg").isFile)
        assertEquals("1,2,3,4", File(clean, "notes/note-1/0.jpg").readBytes().joinToString(","))
        assertFalse(File(clean, "memory/mem-1/index.md").isFile)
        assertFalse(File(clean, "memory/leftover/index.md").isFile)
    }

    @Test
    fun vaultFolderDownloadsOnlyChosenPrefix() {
        val store = MemoryObjectStore()
        store.put("Daily/secret.md", "# Daily\n\nне должно попасть\n".toByteArray(), 1_700_000_000)
        store.put(".obsidian/app.json", "{}".toByteArray(), 1_700_000_000)
        store.put(
            "00 - Mobile/Блокнот.md",
            "# Блокнот\n\nпервая строка с телефона\n".toByteArray(),
            1_700_000_100,
        )
        store.put(
            "00 - Mobile/Список.md",
            "# Список\n\nсинтетический список\n".toByteArray(),
            1_700_000_200,
        )
        val app = tempDir()
        val config = vaultConfig()
        val report = S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertTrue(report.downloaded >= 2)
        val notes = Vault(app).readAllNotes()
        assertEquals(2, notes.size)
        assertTrue(notes.any { it.title == "Блокнот" && it.body.contains("первая строка") })
        assertTrue(notes.any { it.title == "Список" })
        assertFalse(notes.any { it.body.contains("не должно попасть") })
        assertFalse(File(app, "notes").walkTopDown().filter { it.isFile }.any { it.readText().contains("не должно попасть") })
    }

    @Test
    fun vaultFolderUploadsNewNoteWithoutTouchingOtherKeys() {
        val store = MemoryObjectStore()
        store.put("Daily/keep.md", "keep\n".toByteArray(), 10)
        store.put("00 - Mobile/Блокнот.md", "уже было\n".toByteArray(), 10)
        val app = tempDir()
        val note = note("n-new", "С телефона", "новая мысль")
        Vault(app).writeNote(note)
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(note)))
        assertEquals("keep\n", store.get("Daily/keep.md")!!.bytes.decodeToString())
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/") && it.endsWith("С телефона.md") })
        val uploaded = store.get("00 - Mobile/С телефона.md")!!.bytes.decodeToString()
        assertTrue(uploaded.contains("новая мысль"))
        assertTrue(uploaded.contains("id: n-new"))
        assertTrue(uploaded.contains("title: \"С телефона\"") || uploaded.contains("title: С телефона"))
        assertFalse(Regex("""(?m)^# С телефона""").containsMatchIn(uploaded))
        assertEquals("уже было\n", store.get("00 - Mobile/Блокнот.md")!!.bytes.decodeToString())
    }

    @Test
    fun vaultFolderConflictCopiesLocalBeside() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val note = note("c1", "Конфликт", "локальная версия")
        Vault(app).writeNote(note)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(note)))
        val key = "00 - Mobile/Конфликт.md"
        store.put(key, "удалённая версия\n".toByteArray(), 9_999_999)
        val local = Vault(app).readNote("c1")!!.copy(body = "локальная правка", updatedAt = 8_000_000)
        Vault(app).writeNote(local)
        val report = S3Sync(store, app).sync(config, S3PushPayload(listOf(local)))
        assertTrue(report.conflicts >= 1)
        assertTrue(store.keys().any { it.contains("(obsidian)") })
        val copy = store.keys().first { it.contains("(obsidian)") }
        assertTrue(store.get(copy)!!.bytes.decodeToString().contains("удалённая версия"))
        assertTrue(store.get(key)!!.bytes.decodeToString().contains("локальная правка"))
        val after = Vault(app).readNote("c1")!!
        assertTrue(after.body.contains("локальная правка"))
        assertFalse(after.body.contains("удалённая версия"))
    }

    @Test
    fun remotelySaveTestVaultSeedsMobileFolder() {
        val root = testVaultDir()
        val store = MemoryObjectStore()
        seedLikeRemotelySave(store, root)
        val app = tempDir()
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        val notes = Vault(app).readAllNotes()
        assertEquals(2, notes.size)
        assertTrue(notes.any { it.title == "Блокнот" })
        assertTrue(notes.any { it.title == "Список" })
        assertFalse(store.get("Daily/не трогать.md") == null)
        assertFalse(notes.any { it.body.contains("не должен попасть") || it.body.contains("не должны") })
        assertTrue(Vault(app).readAllNotes().none { it.body.contains("вне `00 - Mobile`") || it.title == "Daily" })
    }

    @Test
    fun s3Etag003NumericListEtagDoesNotForceRedownload() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("etag-3", "Etag3", "BODY-3")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = store.keys().first { S3Paths.isMarkdown(it) && S3Paths.inPrefix(it, "00 - Mobile") }
        val real = store.get(key)!!.meta.etag
        store.retag(key, "&#34;$real&#34;")
        store.resetTracking()
        val report = S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        assertFalse(store.gotKeys().contains(key))
        assertEquals("BODY-3", Vault(app).readNote("etag-3")!!.body)
        assertTrue(report.skipped >= 1)
    }

    @Test
    fun s3Rename001TitleChangeMovesMarkdownKey() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("rn-1", "Old", "ТЕЛО-RN")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val oldKey = store.keys().first { S3Paths.isMarkdown(it) && S3Paths.inPrefix(it, "00 - Mobile") }
        val local = item.copy(title = "Новое имя", updatedAt = 80)
        Vault(app).writeNote(local)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(local)))
        val dest = "00 - Mobile/Новое имя.md"
        assertTrue(store.get(dest)!!.bytes.decodeToString().contains("ТЕЛО-RN"))
        assertEquals(null, store.get(oldKey))
        assertEquals("rn-1", SyncIndex(File(app, "sync/s3-index.tsv")).load().ofKey(dest)?.noteId)
        assertEquals("Новое имя", Vault(app).readNote("rn-1")!!.title)
        assertEquals(1, store.keys().count { S3Paths.isMarkdown(it) && S3Paths.inPrefix(it, "00 - Mobile") && !it.contains("(") })
    }

    @Test
    fun parseObsidianMarkdownWithoutFrontmatter() {
        val note = VaultMarkdown.noteFromMarkdown(
            raw = "# Заголовок\n\nтело\n",
            idHint = "generated",
            titleHint = "файл",
            updatedHint = 5,
        )
        assertEquals("Заголовок", note.title)
        assertEquals("тело", note.body.trim())
        assertEquals("generated", note.id)
    }

    private fun archiveConfig() = S3Config(
        endpoint = "http://127.0.0.1",
        region = "us-east-1",
        bucket = "clean",
        accessKey = "x",
        secretKey = "y",
        pathStyle = true,
        prefix = "",
        mode = S3Mode.ARCHIVE,
    )

    private fun vaultConfig() = S3Config(
        endpoint = "http://127.0.0.1",
        region = "us-east-1",
        bucket = "obsidian-main",
        accessKey = "x",
        secretKey = "y",
        pathStyle = true,
        prefix = "00 - Mobile",
        mode = S3Mode.VAULT_FOLDER,
    )

    private fun note(id: String, title: String, body: String) = NoteEntity(
        id = id,
        createdAt = 1,
        updatedAt = 2,
        title = title,
        body = body,
        trashed = false,
        pinned = false,
    )

    private fun tempDir(): File = File.createTempFile("s3sync", "dir").apply {
        delete()
        mkdirs()
    }

    private fun testVaultDir(): File {
        var dir = File(".").canonicalFile
        repeat(6) {
            val candidate = File(dir, "tools/s3-test-vault")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile ?: return File("tools/s3-test-vault")
        }
        return File("tools/s3-test-vault")
    }

    private fun seedLikeRemotelySave(store: MemoryObjectStore, vault: File) {
        vault.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = file.relativeTo(vault).invariantSeparatorsPath
            store.put(relative, file.readBytes(), file.lastModified() / 1000)
        }
    }
}
