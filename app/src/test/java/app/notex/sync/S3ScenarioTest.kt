package app.notex.sync

import app.notex.data.NoteEntity
import app.notex.vault.Vault
import app.notex.data.showsInNoteList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class S3ScenarioTest {
    @Test
    fun s3Arch001ArchiveRoundTripWithBinary() {
        val store = MemoryObjectStore()
        val phone = tempDir()
        val note = note("note-rt-1", "Архив", "тело архива")
        Vault(phone).writeNote(note)
        File(Vault(phone).noteDir(note.id), "photo.bin").writeBytes(byteArrayOf(0x00, 0xFF.toByte(), 0x10, 0x80.toByte(), 0x42, 0x00))
        File(File(phone, "memory/mem-rt-1"), "index.md").apply {
            parentFile?.mkdirs()
            writeText("# Память\n\nтекст\n")
        }
        File(File(phone, "memory/mem-rt-1"), "highlights.json").writeText("[]")
        val config = archiveConfig()
        S3Sync(store, phone).sync(config, S3PushPayload(listOf(note)))
        val before = store.snapshot()
        assertTrue(store.keys().any { it.endsWith("notes/note-rt-1/photo.bin") })
        assertTrue(store.keys().any { it.endsWith("manifest.json") })
        assertFalse(store.keys().any { it.contains("memory/") })
        val clean = tempDir()
        S3Sync(store, clean).sync(config, S3PushPayload(emptyList()))
        val restored = File(clean, "notes/note-rt-1/photo.bin").readBytes()
        assertEquals(listOf(0x00, 0xFF, 0x10, 0x80, 0x42, 0x00), restored.map { it.toInt() and 0xFF })
        assertEquals("Архив", Vault(clean).readNote("note-rt-1")?.title)
        assertFalse(File(clean, "memory/mem-rt-1/index.md").isFile)
        assertEquals(before.keys, store.snapshot().keys)
        before.forEach { (key, bytes) -> assertTrue(store.get(key)!!.bytes.contentEquals(bytes)) }
    }

    @Test
    fun s3Arch002ArchiveExtrasGoUnderData() {
        val store = MemoryObjectStore()
        val phone = tempDir()
        val extras = mapOf(
            "memories.json" to """[{"id":"m1","marker":"MEM"}]""".toByteArray(),
            "notes.json" to """[{"id":"n1","marker":"NOTE"}]""".toByteArray(),
        )
        S3Sync(store, phone).sync(archiveConfig(), S3PushPayload(emptyList(), extras = extras))
        assertFalse(store.keys().contains("data/memories.json"))
        assertTrue(store.keys().contains("data/notes.json"))
        assertTrue(store.get("manifest.json")!!.bytes.decodeToString().contains("\"mode\":\"archive\""))
        assertFalse(store.keys().any { it.startsWith("notes/") && it.endsWith("memories.json") })
        val clean = tempDir()
        val pulled = S3Sync(store, clean).sync(archiveConfig(), S3PushPayload(emptyList()))
        assertFalse(pulled.extras.containsKey("data/memories.json"))
        assertTrue(pulled.extras.getValue("data/notes.json").decodeToString().contains("NOTE"))
        assertTrue(File(clean, "sync/pull/data/notes.json").readText().contains("NOTE"))
    }

    @Test
    fun nxArch003FirstPullFromSeededBucketWritesManifest() {
        val store = MemoryObjectStore()
        val seed = tempDir()
        val note = note("seed-1", "Из бакета", "- [ ] хлеб")
        Vault(seed).writeNote(note)
        store.put("notes/seed-1/index.md", File(Vault(seed).noteDir(note.id), Vault.INDEX).readBytes(), 1_765_000_000L, "text/markdown")
        val phone = tempDir()
        val report = S3Sync(store, phone).sync(archiveConfig(), S3PushPayload(emptyList()))
        assertEquals("Из бакета", Vault(phone).readNote("seed-1")?.title)
        assertEquals(report.message, 1, report.downloaded)
        assertTrue(store.keys().toString(), store.keys().contains("manifest.json"))
        val again = S3Sync(store, phone).sync(archiveConfig(), S3PushPayload(Vault(phone).readAllNotes()))
        assertEquals(again.message, 0, again.uploaded)
    }

    @Test
    fun nxArch004EmptyPhoneAndEmptyBucketWriteNothing() {
        val store = MemoryObjectStore()
        S3Sync(store, tempDir()).sync(archiveConfig(), S3PushPayload(emptyList()))
        assertTrue(store.keys().toString(), store.keys().isEmpty())
    }

    @Test
    fun s3Vault001ImportsOnlyMobilePrefix() {
        val store = seededVault()
        val baseline = store.snapshot()
        val app = tempDir()
        val report = S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        val notes = Vault(app).readAllNotes()
        assertTrue(notes.any { it.title == "Блокнот" })
        assertTrue(notes.any { it.title == "Список" })
        assertFalse(notes.any { it.body.contains("не должно попасть") })
        assertFalse(notes.any { it.title == "Daily" || it.body.contains("SECRET-DAILY") })
        assertEquals(
            setOf("00 - Mobile/Tasks/.keep", "00 - Mobile/Trash/.keep"),
            store.keys() - baseline.keys,
        )
        baseline.forEach { (key, bytes) -> assertTrue(key, store.get(key)!!.bytes.contentEquals(bytes)) }
        assertTrue(report.downloaded >= 2)
    }

    @Test
    fun s3Vault002CanariesOutsidePrefixStayIntact() {
        val store = seededVault()
        val canaries = listOf(
            ".obsidian/app.json",
            ".trash/old.md",
            "Other/canary.md",
            "Archive/canary.bin",
            "root-canary.md",
        )
        val before = canaries.associateWith { store.get(it)!!.bytes.copyOf() }
        val app = tempDir()
        val extra = note("phone-1", "С телефона", "новая")
        Vault(app).writeNote(extra)
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(extra)))
        canaries.forEach { key ->
            assertTrue(store.get(key)!!.bytes.contentEquals(before.getValue(key)))
        }
        store.writtenKeys().forEach { key ->
            assertTrue(key, S3Paths.inPrefix(key, "00 - Mobile"))
        }
    }

    @Test
    fun s3Vault003NewNoteMediaLandsInAttachments() {
        val store = seededVault()
        val baseline = store.keys()
        val app = tempDir()
        val extra = note("phone-img-1", "Фото с телефона", "снимок\n\n![](image.png)\n")
        Vault(app).writeNote(extra)
        File(Vault(app).noteDir(extra.id), "image.png").writeBytes(byteArrayOf(1, 2, 3, 9))
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(extra)))
        val mdKey = store.keys().first { it.startsWith("00 - Mobile/") && it.endsWith("Фото с телефона.md") }
        val imageKey = "00 - Mobile/attachments/Фото с телефона/image.png"
        assertTrue(store.keys().contains(imageKey))
        assertEquals("1,2,3,9", store.get(imageKey)!!.bytes.joinToString(","))
        assertTrue(store.get(mdKey)!!.bytes.decodeToString().contains("attachments/Фото с телефона/image.png"))
        assertFalse(store.keys().contains("00 - Mobile/image.png"))
        assertFalse(store.keys().contains("00 - Mobile/Фото с телефона/image.png"))
        (store.keys() - baseline).forEach { key ->
            assertTrue(key, S3Paths.inPrefix(key, "00 - Mobile"))
        }
    }

    @Test
    fun s3Vault004SettingsRoundTripWithoutSecrets() {
        val store = seededVault()
        val settings = AppSettingsSync.encode("dark", 19)
        assertFalse(AppSettingsSync.containsSecrets(settings))
        val phoneA = tempDir()
        S3Sync(store, phoneA).sync(
            vaultConfig(),
            S3PushPayload(emptyList(), settings = settings),
        )
        val remote = store.get("00 - Mobile/.notex/settings.json")
        assertNotNull(remote)
        val json = remote!!.bytes.decodeToString()
        assertTrue(json.contains("\"theme\":\"dark\""))
        assertTrue(json.contains("\"textSize\":19"))
        val lower = json.lowercase()
        listOf("accesskey", "secretkey", "sponsr", "cookie", "password").forEach {
            assertFalse(it, lower.contains(it))
        }
        val phoneB = tempDir()
        val pulled = S3Sync(store, phoneB).sync(vaultConfig(), S3PushPayload(emptyList()))
        val decoded = AppSettingsSync.decode(pulled.extras.getValue(AppSettingsSync.RELATIVE))
        assertEquals("dark", decoded?.theme)
        assertEquals(19, decoded?.textSize)
    }

    @Test
    fun s3Vault005ConflictCopiesBesideAndKeepsRemote() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("c1", "Конфликт", "PHONE-V1")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = "00 - Mobile/Конфликт.md"
        store.put(key, "REMOTE-V2\n".toByteArray(), 9_999_999)
        val local = Vault(app).readNote("c1")!!.copy(body = "PHONE-V2", updatedAt = 8_000_000)
        Vault(app).writeNote(local)
        val report = S3Sync(store, app).sync(config, S3PushPayload(listOf(local)))
        assertTrue(report.conflicts >= 1)
        assertTrue(store.get(key)!!.bytes.decodeToString().contains("PHONE-V2"))
        val copy = store.keys().first { it.contains("(obsidian)") }
        assertTrue(store.get(copy)!!.bytes.decodeToString().contains("REMOTE-V2"))
        assertTrue(Vault(app).readNote("c1")!!.body.contains("PHONE-V2"))
        assertFalse(Vault(app).readNote("c1")!!.body.contains("REMOTE-V2"))
    }

    @Test
    fun s3Vault006PathTraversalDoesNotLeavePrefix() {
        val store = seededVault()
        val private = store.get("assets/private.png")!!.bytes.copyOf()
        val app = tempDir()
        store.put(
            "00 - Mobile/Злой.md",
            "# Злой\n\n![](../assets/private.png)\n".toByteArray(),
            20,
        )
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        assertTrue(store.get("assets/private.png")!!.bytes.contentEquals(private))
        val notes = Vault(app).readAllNotes()
        val evil = notes.first { it.title == "Злой" }
        assertFalse(File(Vault(app).noteDir(evil.id), "private.png").isFile)
        assertFalse(S3Paths.inPrefix("00 - Mobile/../assets/private.png", "00 - Mobile"))
        val escaped = note("esc-1", "../escape", "nope")
        Vault(app).writeNote(escaped)
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(Vault(app).readAllNotes()))
        store.writtenKeys().forEach { key ->
            assertFalse(key, key.split('/').contains(".."))
            if (key !in seededVault().keys()) {
                assertTrue(key, S3Paths.inPrefix(key, "00 - Mobile"))
            }
        }
    }

    @Test
    fun s3Vault007LocalDeleteDoesNotDeleteRemote() {
        val store = seededVault()
        store.put("00 - Mobile/keep-remote.md", "KEEP\n".toByteArray(), 30)
        store.put("00 - Mobile/attachments/keep-remote/a.bin", byteArrayOf(7, 7), 30)
        val app = tempDir()
        val config = vaultConfig(syncDeletions = false)
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        Vault(app).readAllNotes().forEach { Vault(app).deleteNote(it.id) }
        val before = store.snapshot()
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertTrue(store.get("00 - Mobile/keep-remote.md")!!.bytes.decodeToString().contains("KEEP"))
        assertEquals(before.keys, store.keys())
        assertFalse(store.methodsUsed().contains("DELETE"))
    }

    @Test
    fun s3VaultDel006LocalTrashDeletesRemoteAndAttachments() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("del-1", "Удаление", "тело\n\n![](0.bin)\n")
        Vault(app).writeNote(item)
        File(Vault(app).noteDir(item.id), "0.bin").writeBytes(byteArrayOf(9, 9, 9))
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        assertTrue(store.keys().any { it.endsWith("Удаление.md") })
        assertTrue(store.keys().any { it.contains("/attachments/") && it.endsWith("0.bin") })
        val trashed = item.copy(trashed = true, updatedAt = 9)
        Vault(app).writeNote(trashed)
        val report = S3Sync(store, app).sync(config, S3PushPayload(listOf(trashed)))
        assertTrue(report.deleted >= 1)
        assertFalse(store.keys().any { it == "00 - Mobile/Удаление.md" })
        assertFalse(store.keys().any { it.startsWith("00 - Mobile/attachments/") })
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Trash/") && it.contains("Удаление") && it.endsWith(".md") })
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Trash/attachments/") && it.endsWith("0.bin") })
        assertTrue(store.methodsUsed().contains("DELETE"))
        val kept = Vault(app).readNote(item.id)!!
        assertTrue(kept.trashed)
        assertFalse(kept.showsInNoteList())
        assertTrue(kept.originKey.endsWith("Удаление.md"))
    }

    @Test
    fun s3VaultDel009RemoteDeleteTrashesLocal() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("del-2", "Живая", "локальная")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = store.keys().first { it.endsWith("Живая.md") }
        store.delete(key)
        val report = S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        assertTrue(report.deleted >= 1)
        assertTrue(Vault(app).readNote(item.id)!!.trashed)
        assertFalse(store.keys().contains(key))
    }

    @Test
    fun s3VaultDel011LocalDeleteRemoteEditKeepsRemote() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("del-3", "Спор", "phone")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = store.keys().first { it.endsWith("Спор.md") }
        store.put(key, "# Спор\n\nREMOTE-LIVE\n".toByteArray(), 9_999_999)
        Vault(app).deleteNote(item.id)
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertTrue(store.get(key)!!.bytes.decodeToString().contains("REMOTE-LIVE"))
        val restored = Vault(app).readAllNotes().first { it.title == "Спор" || it.body.contains("REMOTE-LIVE") }
        assertTrue(restored.body.contains("REMOTE-LIVE"))
        assertFalse(restored.trashed)
    }

    @Test
    fun s3VaultDel012RemoteDeleteLocalEditReuploads() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("del-4", "Правка", "было")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = store.keys().first { it.endsWith("Правка.md") }
        store.delete(key)
        val edited = item.copy(body = "LOCAL-LIVE", updatedAt = 80)
        Vault(app).writeNote(edited)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(edited)))
        assertTrue(store.get(key)!!.bytes.decodeToString().contains("LOCAL-LIVE"))
        assertFalse(Vault(app).readNote(item.id)!!.trashed)
    }

    @Test
    fun s3VaultDel007TombstoneDoesNotReupload() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("del-5", "Томб", "раз")
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        Vault(app).deleteNote(item.id)
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertFalse(store.keys().any { it == "00 - Mobile/Томб.md" })
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Trash/") && it.contains("Томб") && it.endsWith(".md") })
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertFalse(store.keys().any { it == "00 - Mobile/Томб.md" })
        assertTrue(Vault(app).readAllNotes().none { it.showsInNoteList() && it.title == "Томб" })
    }

    @Test
    fun s3VaultDel014ToggleOffSkipsDelete() {
        val store = MemoryObjectStore()
        val app = tempDir()
        val item = note("del-6", "Флаг", "текст")
        Vault(app).writeNote(item)
        val off = vaultConfig(syncDeletions = false)
        S3Sync(store, app).sync(off, S3PushPayload(listOf(item)))
        Vault(app).deleteNote(item.id)
        store.resetTracking()
        S3Sync(store, app).sync(off, S3PushPayload(emptyList()))
        assertTrue(store.keys().any { it.endsWith("Флаг.md") })
        assertFalse(store.methodsUsed().contains("DELETE"))
    }

    @Test
    fun s3VaultDel019CanariesOutsidePrefixSurviveDelete() {
        val store = seededVault()
        val daily = store.get("Daily/secret.md")!!.bytes.copyOf()
        val obsidian = store.get(".obsidian/app.json")!!.bytes.copyOf()
        val app = tempDir()
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        Vault(app).readAllNotes().forEach { Vault(app).deleteNote(it.id) }
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertTrue(store.get("Daily/secret.md")!!.bytes.contentEquals(daily))
        assertTrue(store.get(".obsidian/app.json")!!.bytes.contentEquals(obsidian))
        assertTrue(store.get("Other/canary.md")!!.bytes.decodeToString().contains("tasks"))
        assertFalse(store.keys().any { it == "00 - Mobile/Блокнот.md" })
        assertTrue(store.keys().any { it.startsWith("00 - Mobile/Trash/") && it.contains("Блокнот") && it.endsWith(".md") })
        assertTrue(Vault(app).readAllNotes().none { it.showsInNoteList() && it.title == "Блокнот" })
    }

    @Test
    fun s3Vault008SecondSyncIsSkipOnly() {
        val store = seededVault()
        val app = tempDir()
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        val before = store.snapshot()
        store.writtenKeys().toList()
        val second = S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertEquals(0, second.uploaded)
        assertEquals(0, second.downloaded)
        assertEquals(0, second.conflicts)
        assertTrue(second.skipped > 0)
        before.forEach { (key, bytes) -> assertTrue(store.get(key)!!.bytes.contentEquals(bytes)) }
    }

    @Test
    fun s3Vault009SameTitleGetsIdSuffix() {
        val store = MemoryObjectStore()
        store.put("00 - Mobile/Совпадение.md", "ORIGINAL-REMOTE\n".toByteArray(), 40)
        val app = tempDir()
        val extra = note("abcdef12-3456-7890", "Совпадение", "NEW-PHONE")
        Vault(app).writeNote(extra)
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(extra)))
        assertTrue(store.get("00 - Mobile/Совпадение.md")!!.bytes.decodeToString().contains("ORIGINAL-REMOTE"))
        val created = store.keys().filter { it.startsWith("00 - Mobile/Совпадение") && it.endsWith(".md") }
        assertTrue(created.any { it.contains("abcdef12") })
        assertTrue(store.get(created.first { it.contains("abcdef12") })!!.bytes.decodeToString().contains("NEW-PHONE"))
    }

    @Test
    fun s3Vault010ImportDoesNotRewriteExistingMarkdown() {
        val store = MemoryObjectStore()
        val original = "# Odd\r\n\r\nfront: yes\r\n![](../assets/original name.png) and [[wiki]]\r\n"
        store.put("00 - Mobile/Odd.md", original.toByteArray(Charsets.UTF_8), 50)
        store.put("assets/original name.png", byteArrayOf(4, 5, 6), 50)
        val beforeMd = store.get("00 - Mobile/Odd.md")!!.bytes.copyOf()
        val app = tempDir()
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertTrue(store.get("00 - Mobile/Odd.md")!!.bytes.contentEquals(beforeMd))
        assertTrue(store.get("00 - Mobile/Odd.md")!!.bytes.decodeToString().contains("../assets/original name.png"))
        assertFalse(store.keys().any { it.contains("attachments") && it.contains("original name") })
    }

    @Test
    fun s3Vault011HiddenSkipExceptMindspace() {
        val store = seededVault()
        store.put("00 - Mobile/.obsidian/workspace.json", "{}".toByteArray(), 60)
        store.put("00 - Mobile/.trash/old.md", "trashed".toByteArray(), 60)
        store.put("00 - Mobile/.DS_Store", "ds".toByteArray(), 60)
        store.put("00 - Mobile/.notex/settings.json", AppSettingsSync.encode("light", 15), 60)
        val app = tempDir()
        val pulled = S3Sync(store, app).sync(vaultConfig(), S3PushPayload(emptyList()))
        assertFalse(Vault(app).readAllNotes().any { it.body.contains("trashed") })
        val decoded = AppSettingsSync.decode(pulled.extras.getValue(AppSettingsSync.RELATIVE))
        assertEquals("light", decoded?.theme)
        val obsidian = store.get(".obsidian/app.json")!!.bytes.copyOf()
        S3Sync(store, app).sync(
            vaultConfig(),
            S3PushPayload(Vault(app).readAllNotes(), settings = AppSettingsSync.encode("dark", 16)),
        )
        assertTrue(store.get(".obsidian/app.json")!!.bytes.contentEquals(obsidian))
        assertTrue(store.get("00 - Mobile/.notex/settings.json")!!.bytes.decodeToString().contains("dark"))
    }

    @Test
    fun s3Vault012DoesNotMoveForeignAttachments() {
        val store = MemoryObjectStore()
        store.put(
            "00 - Mobile/Чужая заметка.md",
            "# Чужая\n\n![](../assets/shared.png)\n![](media/local.jpg)\n".toByteArray(),
            70,
        )
        store.put("assets/shared.png", byteArrayOf(9, 9), 70)
        store.put("00 - Mobile/media/local.jpg", byteArrayOf(8, 8), 70)
        store.put("00 - Mobile/Другая.md", "# Другая\n\n![](../assets/shared.png)\n".toByteArray(), 70)
        val baseline = store.snapshot()
        val app = tempDir()
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        assertTrue(store.get("assets/shared.png")!!.bytes.contentEquals(baseline.getValue("assets/shared.png")))
        assertTrue(store.get("00 - Mobile/media/local.jpg")!!.bytes.contentEquals(baseline.getValue("00 - Mobile/media/local.jpg")))
        assertTrue(store.get("00 - Mobile/Чужая заметка.md")!!.bytes.contentEquals(baseline.getValue("00 - Mobile/Чужая заметка.md")))
        assertFalse(store.keys().any { it.startsWith("00 - Mobile/attachments/") })
    }

    @Test
    fun s3Safe001NeverWritesIcloudVault() {
        val app = tempDir()
        val tmpRoot = checkNotNull(System.getProperty("java.io.tmpdir"))
        val tmp = File(tmpRoot).canonicalFile
        assertTrue(app.canonicalFile.toPath().startsWith(tmp.toPath()))
        val store = seededVault()
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(note("x", "Тест", "ok"))))
        store.writtenKeys().forEach { key ->
            assertTrue(key, S3Paths.inPrefix(key, "00 - Mobile"))
        }
    }

    private fun seededVault(): MemoryObjectStore {
        val store = MemoryObjectStore()
        store.put("Daily/secret.md", "# Daily\n\nSECRET-DAILY не должно попасть\n".toByteArray(), 1)
        store.put(".obsidian/app.json", """{"theme":"obsidian"}""".toByteArray(), 1)
        store.put(".trash/old.md", "trash".toByteArray(), 1)
        store.put(".makemd/cache.bin", byteArrayOf(1), 1)
        store.put("Other/canary.md", "tasks".toByteArray(), 1)
        store.put("Archive/canary.bin", byteArrayOf(3, 3, 3), 1)
        store.put("root-canary.md", "apps".toByteArray(), 1)
        store.put("assets/private.png", byteArrayOf(11, 12), 1)
        store.put("00 - Mobile/Блокнот.md", "# Блокнот\n\nпервая строка с телефона\n".toByteArray(), 2)
        store.put("00 - Mobile/Список.md", "# Список\n\nсинтетический список\n".toByteArray(), 3)
        store.resetTracking()
        return store
    }

    private fun archiveConfig() = S3Config(
        endpoint = "http://127.0.0.1",
        region = "us-east-1",
        bucket = "mindspace-clean",
        accessKey = "x",
        secretKey = "y",
        pathStyle = true,
        prefix = "",
        mode = S3Mode.ARCHIVE,
    )

    private fun vaultConfig(syncDeletions: Boolean = true) = S3Config(
        endpoint = "http://127.0.0.1",
        region = "us-east-1",
        bucket = "obsidian-main",
        accessKey = "x",
        secretKey = "y",
        pathStyle = true,
        prefix = "00 - Mobile",
        mode = S3Mode.VAULT_FOLDER,
        syncDeletions = syncDeletions,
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

    private fun tempDir(): File = File.createTempFile("s3sc", "dir").apply {
        delete()
        mkdirs()
    }
}
