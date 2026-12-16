package app.notex.sync

import app.notex.data.NoteEntity
import app.notex.vault.Vault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class S3EditScenarioTest {
    @Test
    fun s3Edit001TitleThenBodySurvives() {
        val env = synced(note("edit-1", "Пустая сначала", ""))
        val local = env.note.copy(body = "ДОБАВЛЕННЫЙ ТЕКСТ", updatedAt = 80)
        Vault(env.app).writeNote(local)
        env.store.retag(env.key, "etag-drift-001")
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(Vault(env.app).readNote("edit-1")!!.body.contains("ДОБАВЛЕННЫЙ ТЕКСТ"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("ДОБАВЛЕННЫЙ ТЕКСТ"))
        assertFalse(Vault(env.app).readNote("edit-1")!!.body.isBlank())
    }

    @Test
    fun s3Edit002AppendBody() {
        val env = synced(note("edit-2", "Допись", "BASE"))
        val local = env.note.copy(body = "BASE\nвторая строка", updatedAt = 80)
        Vault(env.app).writeNote(local)
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertEquals(0, report.conflicts)
        assertTrue(Vault(env.app).readNote("edit-2")!!.body.contains("вторая строка"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("вторая строка"))
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
    }

    @Test
    fun s3Edit003ReplaceBody() {
        val env = synced(note("edit-3", "Замена", "OLD"))
        val local = env.note.copy(body = "NEW-ONLY", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val remote = env.store.get(env.key)!!.bytes.decodeToString()
        assertTrue(remote.contains("NEW-ONLY"))
        assertFalse(remote.contains("OLD"))
        assertEquals("NEW-ONLY", Vault(env.app).readNote("edit-3")!!.body)
    }

    @Test
    fun s3Edit004TitleChangeKeepsBody() {
        val env = synced(note("edit-4", "Старое имя", "ТЕЛО-4"))
        val local = env.note.copy(title = "Новое имя", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertEquals("ТЕЛО-4", Vault(env.app).readNote("edit-4")!!.body)
        val dest = "00 - Mobile/Новое имя.md"
        assertTrue(env.store.get(dest)!!.bytes.decodeToString().contains("ТЕЛО-4"))
        assertEquals(null, env.store.get(env.key))
        assertEquals("edit-4", SyncIndex(File(env.app, "sync/s3-index.tsv")).load().ofKey(dest)?.noteId)
    }

    @Test
    fun s3Edit005IntentionalEmpty() {
        val env = synced(note("edit-5", "Очистка", "было"))
        val local = env.note.copy(body = "", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(Vault(env.app).readNote("edit-5")!!.body.isBlank())
        assertFalse(env.store.get(env.key)!!.bytes.decodeToString().contains("было"))
    }

    @Test
    fun s3Edit006UnchangedSkip() {
        val env = synced(note("edit-6", "Стабильная", "STABLE"))
        val sha = S3Signer.sha256Hex(env.store.get(env.key)!!.bytes)
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        assertEquals(sha, S3Signer.sha256Hex(env.store.get(env.key)!!.bytes))
        assertEquals("STABLE", Vault(env.app).readNote("edit-6")!!.body)
        assertTrue(report.uploaded == 0 || report.skipped >= 1)
    }

    @Test
    fun s3Edit007EtagDriftKeepsLocalEdit() {
        val env = synced(note("edit-7", "Дрифт", "база"))
        val local = env.note.copy(body = "ЛОКАЛЬНАЯ-7", updatedAt = 80)
        Vault(env.app).writeNote(local)
        env.store.retag(env.key, "etag-drift-007")
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertEquals(0, report.conflicts)
        assertTrue(Vault(env.app).readNote("edit-7")!!.body.contains("ЛОКАЛЬНАЯ-7"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("ЛОКАЛЬНАЯ-7"))
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
    }

    @Test
    fun s3Edit008EtagDriftNoLocalSkip() {
        val env = synced(note("edit-8", "Держать", "ДЕРЖАТЬ"))
        val bytes = env.store.get(env.key)!!.bytes.copyOf()
        env.store.retag(env.key, "etag-drift-008")
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        assertEquals(0, report.conflicts)
        assertEquals("ДЕРЖАТЬ", Vault(env.app).readNote("edit-8")!!.body)
        assertTrue(env.store.get(env.key)!!.bytes.contentEquals(bytes))
    }

    @Test
    fun s3Edit009BothEditedKeepsPhoneStashesObsidian() {
        val env = synced(note("edit-9", "Конфликт", "PHONE-V1"))
        env.store.put(env.key, "REMOTE-V2\n".toByteArray(), 9_999_999)
        val local = env.note.copy(body = "PHONE-V2", updatedAt = 80)
        Vault(env.app).writeNote(local)
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(report.conflicts >= 1)
        assertTrue(Vault(env.app).readNote("edit-9")!!.body.contains("PHONE-V2"))
        assertFalse(Vault(env.app).readNote("edit-9")!!.body.contains("REMOTE-V2"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("PHONE-V2"))
        val copy = env.store.keys().first { it.contains("(obsidian)") }
        assertTrue(env.store.get(copy)!!.bytes.decodeToString().contains("REMOTE-V2"))
    }

    @Test
    fun s3Edit010RemoteOnlyDownloads() {
        val env = synced(note("edit-10", "С облака правка", "PHONE-ONLY"))
        env.store.put(env.key, "# С облака правка\n\nС OBSIDIAN\n".toByteArray(), 9_999_999)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        assertTrue(Vault(env.app).readNote("edit-10")!!.body.contains("С OBSIDIAN"))
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
    }

    @Test
    fun s3Edit011PhoneOnlyUploads() {
        val env = synced(note("edit-11", "Только телефон", "A"))
        val local = env.note.copy(body = "B", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("B"))
        assertEquals("B", Vault(env.app).readNote("edit-11")!!.body)
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
    }

    @Test
    fun s3Edit012FrontmatterHeadingDoesNotStripBody() {
        val env = synced(note("edit-12", "Заголовок", "абзац после заголовка"))
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        assertTrue(Vault(env.app).readNote("edit-12")!!.body.contains("абзац после заголовка"))
        val local = env.note.copy(body = "абзац после заголовка\nхвост", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val body = Vault(env.app).readNote("edit-12")!!.body
        assertTrue(body.contains("абзац после заголовка"))
        assertTrue(body.contains("хвост"))
    }

    @Test
    fun s3Edit013BodyEqualsTitleNotWiped() {
        val named = synced(note("edit-13a", "Имя", "Имя"))
        val edited = named.note.copy(body = "Имя ещё", updatedAt = 80)
        Vault(named.app).writeNote(edited)
        S3Sync(named.store, named.app).sync(named.config, S3PushPayload(listOf(edited)))
        assertTrue(Vault(named.app).readNote("edit-13a")!!.body.contains("ещё"))
        val heading = synced(note("edit-13b", "Имя", "## Подзаголовок"))
        S3Sync(heading.store, heading.app).sync(heading.config, S3PushPayload(listOf(heading.note)))
        assertTrue(Vault(heading.app).readNote("edit-13b")!!.body.contains("Подзаголовок"))
    }

    @Test
    fun s3Edit014MultilineListsCheckboxes() {
        val env = synced(note("edit-14", "Список", "- один\n- два\n- [ ] чек"))
        val local = env.note.copy(body = "- один\n- два\n- [ ] чек\n- три", updatedAt = 80)
        Vault(env.app).writeNote(local)
        env.store.retag(env.key, "etag-drift-014")
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val body = Vault(env.app).readNote("edit-14")!!.body
        assertTrue(body.contains("три"))
        assertTrue(body.contains("- [ ] чек"))
        val remote = env.store.get(env.key)!!.bytes.decodeToString()
        assertTrue(remote.contains("три"))
        assertTrue(remote.contains("- [ ] чек"))
    }

    @Test
    fun s3Edit015ImageAttachmentRefs() {
        val item = note("edit-15", "Снимок", "снимок\n\n![](pic.bin)\n")
        val app = tempDir()
        Vault(app).writeNote(item)
        File(Vault(app).noteDir(item.id), "pic.bin").writeBytes(byteArrayOf(0xAA.toByte(), 0xBB.toByte()))
        val store = MemoryObjectStore()
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val local = item.copy(body = "подпись\n\n![](pic.bin)\n", updatedAt = 80)
        Vault(app).writeNote(local)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(local)))
        val md = store.keys().first { it.endsWith("Снимок.md") }
        assertTrue(store.get(md)!!.bytes.decodeToString().contains("подпись"))
        val pic = store.keys().first { it.contains("/attachments/") && it.endsWith("pic.bin") }
        assertEquals(listOf(0xAA, 0xBB), store.get(pic)!!.bytes.map { it.toInt() and 0xFF })
        assertTrue(File(Vault(app).noteDir("edit-15"), "pic.bin").isFile)
    }

    @Test
    fun s3Edit016QuotesCodeTrailingWs() {
        val env = synced(note("edit-16", "Разметка", "> цитата\n\n```\ncode\n```\nстрока  "))
        val local = env.note.copy(body = env.note.body + "\nконец", updatedAt = 80)
        Vault(env.app).writeNote(local)
        env.store.retag(env.key, "etag-drift-016")
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val body = Vault(env.app).readNote("edit-16")!!.body
        assertTrue(body.contains("цитата"))
        assertTrue(body.contains("code"))
        assertTrue(body.contains("конец"))
    }

    @Test
    fun s3Edit017TwoSequentialPhoneEdits() {
        val env = synced(note("edit-17", "Две правки", "v0"))
        val v1 = env.note.copy(body = "v1", updatedAt = 80)
        Vault(env.app).writeNote(v1)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(v1)))
        val v2 = v1.copy(body = "v2", updatedAt = 90)
        Vault(env.app).writeNote(v2)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(v2)))
        assertEquals("v2", Vault(env.app).readNote("edit-17")!!.body)
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("v2"))
        assertFalse(Vault(env.app).readNote("edit-17")!!.body.contains("v0"))
    }

    @Test
    fun s3Edit018ImmediateSecondSyncSkip() {
        val env = synced(note("edit-18", "Сразу", "СРАЗУ"))
        val sha = S3Signer.sha256Hex(env.store.get(env.key)!!.bytes)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        assertEquals("СРАЗУ", Vault(env.app).readNote("edit-18")!!.body)
        assertEquals(sha, S3Signer.sha256Hex(env.store.get(env.key)!!.bytes))
    }

    @Test
    fun s3Edit019ImportThenPhoneEdit() {
        val store = MemoryObjectStore()
        store.put("00 - Mobile/С облака.md", "# С облака\n\nCLOUD\n".toByteArray(), 2)
        val app = tempDir()
        val config = vaultConfig()
        val pulled = S3Sync(store, app).sync(config, S3PushPayload(emptyList()))
        val imported = pulled.notes.first { it.title == "С облака" }
        val local = imported.copy(body = "CLOUD + PHONE", updatedAt = imported.updatedAt + 10)
        Vault(app).writeNote(local)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(local)))
        assertTrue(Vault(app).readNote(imported.id)!!.body.contains("PHONE"))
        assertTrue(store.get("00 - Mobile/С облака.md")!!.bytes.decodeToString().contains("PHONE"))
    }

    @Test
    fun s3Edit020TrashDoesNotWipeUnrelated() {
        val live = note("edit-20a", "Живая", "ЖИВАЯ")
        val doomed = note("edit-20b", "В корзину", "В КОРЗИНУ")
        val app = tempDir()
        Vault(app).writeNote(live)
        Vault(app).writeNote(doomed)
        val store = MemoryObjectStore()
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(live, doomed)))
        val trashed = doomed.copy(trashed = true, updatedAt = 80)
        Vault(app).writeNote(trashed)
        S3Sync(store, app).sync(config, S3PushPayload(listOf(live, trashed)))
        assertEquals("ЖИВАЯ", Vault(app).readNote("edit-20a")!!.body)
        assertTrue(store.keys().any { it.endsWith("Живая.md") })
        assertFalse(store.keys().any { it == "00 - Mobile/В корзину.md" })
        val trashedKey = store.keys().first { it.startsWith("00 - Mobile/Trash/") && it.contains("В корзину") && it.endsWith(".md") }
        assertTrue(store.get(trashedKey)!!.bytes.decodeToString().contains("В КОРЗИНУ"))
    }

    @Test
    fun s3Edit021RestoreBeforeDelete() {
        val env = synced(note("edit-21", "Вернуть", "ВЕРНУТЬ"))
        val trashed = env.note.copy(trashed = true, updatedAt = 80)
        Vault(env.app).writeNote(trashed)
        val restored = trashed.copy(trashed = false, updatedAt = 90)
        Vault(env.app).writeNote(restored)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(restored)))
        assertEquals("ВЕРНУТЬ", Vault(env.app).readNote("edit-21")!!.body)
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("ВЕРНУТЬ"))
    }

    @Test
    fun s3Edit022StalePayloadKeepsNewerDisk() {
        val app = tempDir()
        val disk = note("edit-22", "С диска", "С ДИСКА").copy(updatedAt = 200)
        Vault(app).writeNote(disk)
        val stale = disk.copy(body = "", updatedAt = 100)
        val store = MemoryObjectStore()
        S3Sync(store, app).sync(vaultConfig(), S3PushPayload(listOf(stale)))
        assertTrue(Vault(app).readNote("edit-22")!!.body.contains("С ДИСКА"))
        val remote = store.keys().first { it.endsWith(".md") && it.contains("С диска") }
        assertTrue(store.get(remote)!!.bytes.decodeToString().contains("С ДИСКА"))
    }

    @Test
    fun s3Edit023RemoteNewlineVsPhoneBody() {
        val env = synced(note("edit-23", "Пустая сначала", ""))
        env.store.put(env.key, "# Пустая сначала\n".toByteArray(), 9_999_999)
        val local = env.note.copy(body = "АБЗАЦ-23", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(Vault(env.app).readNote("edit-23")!!.body.contains("АБЗАЦ-23"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("АБЗАЦ-23"))
    }

    @Test
    fun s3Edit024CyrillicBody() {
        val env = synced(note("edit-24", "Юникод", "Привет"))
        val local = env.note.copy(body = "Привет 🎉 ещё", updatedAt = 80)
        Vault(env.app).writeNote(local)
        env.store.retag(env.key, "etag-drift-024")
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val body = Vault(env.app).readNote("edit-24")!!.body
        assertTrue(body.contains("🎉"))
        assertTrue(body.contains("ещё"))
        val remote = env.store.get(env.key)!!.bytes.decodeToString()
        assertTrue(remote.contains("🎉"))
        assertTrue(remote.contains("ещё"))
    }

    @Test
    fun s3Edit025ConflictCopyUnique() {
        val env = synced(note("edit-25", "Конфликт", "PHONE-V1"))
        env.store.put("00 - Mobile/Конфликт (obsidian).md", "ЗАНЯТО\n".toByteArray(), 3)
        env.store.put(env.key, "REMOTE-V2\n".toByteArray(), 9_999_999)
        val local = env.note.copy(body = "PHONE-V2", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertEquals("ЗАНЯТО\n", env.store.get("00 - Mobile/Конфликт (obsidian).md")!!.bytes.decodeToString())
        assertTrue(env.store.get("00 - Mobile/Конфликт (obsidian 2).md")!!.bytes.decodeToString().contains("REMOTE-V2"))
        assertTrue(Vault(env.app).readNote("edit-25")!!.body.contains("PHONE-V2"))
    }

    @Test
    fun s3Edit026EmptyPayloadDoesNotWipeDiskBody() {
        val env = synced(note("edit-26", "Диск", "С ДИСКА"))
        env.store.put(env.key, "# Диск\n".toByteArray(), 9_999_999)
        val stale = env.note.copy(body = "", updatedAt = 1)
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(stale)))
        assertTrue(Vault(env.app).readNote("edit-26")!!.body.contains("С ДИСКА"))
        assertTrue(report.notes.first { it.id == "edit-26" }.body.contains("С ДИСКА"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("С ДИСКА"))
    }

    @Test
    fun s3Edit027OldIndexEtagDriftKeepsLocalEdit() {
        val env = synced(note("edit-27", "Старый индекс", "база"))
        val indexFile = File(env.app, "sync/s3-index.tsv")
        indexFile.writeText(
            indexFile.readLines().joinToString("\n") { line ->
                line.split('\t').take(5).joinToString("\t")
            } + "\n",
        )
        val local = env.note.copy(body = "ПРАВКА-27", updatedAt = 80)
        Vault(env.app).writeNote(local)
        env.store.retag(env.key, "quoted-etag-27")
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(Vault(env.app).readNote("edit-27")!!.body.contains("ПРАВКА-27"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("ПРАВКА-27"))
    }

    @Test
    fun s3Edit028HeadingOnlyRemoteDoesNotWipeLocalBody() {
        val env = synced(note("edit-28", "Живая", "АБЗАЦ-28"))
        env.store.put(env.key, "# Живая\n".toByteArray(), 9_999_999)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        assertTrue(Vault(env.app).readNote("edit-28")!!.body.contains("АБЗАЦ-28"))
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("АБЗАЦ-28"))
    }

    @Test
    fun s3Edit041YamlRewriteDuringLocalEditNoCopy() {
        val env = synced(note("edit-41", "Дрифт YAML", "база"))
        val local = env.note.copy(body = "ЛОКАЛЬНАЯ-41", updatedAt = 80)
        Vault(env.app).writeNote(local)
        val remote = env.store.get(env.key)!!.bytes.decodeToString()
        val tweaked = remote.replace(Regex("updated: \\d+"), "updated: 999999999")
        assertTrue(tweaked != remote)
        env.store.put(env.key, tweaked.toByteArray(), 9_999_999)
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertEquals(0, report.conflicts)
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("ЛОКАЛЬНАЯ-41"))
        assertTrue(Vault(env.app).readNote("edit-41")!!.body.contains("ЛОКАЛЬНАЯ-41"))
    }

    @Test
    fun s3Edit042HeadingOnlyRemoteWithLocalEditNoCopy() {
        val env = synced(note("edit-42", "Живая", "АБЗАЦ-42"))
        env.store.put(env.key, "# Живая\n".toByteArray(), 9_999_999)
        val local = env.note.copy(body = "АБЗАЦ-42 и ещё", updatedAt = 80)
        Vault(env.app).writeNote(local)
        val report = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertEquals(0, report.conflicts)
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
        assertTrue(env.store.get(env.key)!!.bytes.decodeToString().contains("ещё"))
        assertTrue(Vault(env.app).readNote("edit-42")!!.body.contains("ещё"))
    }

    @Test
    fun s3Edit043ConflictCopyNotImportedAsNote() {
        val env = synced(note("edit-43", "Конфликт", "PHONE-V1"))
        env.store.put(env.key, "REMOTE-V2\n".toByteArray(), 9_999_999)
        val local = env.note.copy(body = "PHONE-V2", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        assertTrue(env.store.keys().any { it.contains("(obsidian)") })
        val again = S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(Vault(env.app).readNote("edit-43")!!)))
        val live = Vault(env.app).readAllNotes().filter { !it.trashed }
        assertEquals(1, live.size)
        assertTrue(live.single().body.contains("PHONE-V2"))
        assertFalse(live.any { it.body.contains("REMOTE-V2") })
        assertTrue(again.notes.none { it.body.contains("REMOTE-V2") && it.id != "edit-43" })
    }

    @Test
    fun s3Edit044RenameOldKeyLeftoverDeleted() {
        val env = synced(note("edit-44", "Старое имя", "ТЕЛО-44"))
        val local = env.note.copy(title = "Новое имя", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val dest = "00 - Mobile/Новое имя.md"
        val old = "00 - Mobile/Старое имя.md"
        assertTrue(env.store.get(dest) != null)
        assertEquals(null, env.store.get(old))
        env.store.put(old, env.store.get(dest)!!.bytes.copyOf(), 9_999_999)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local.copy(title = "Новое имя"))))
        assertEquals(null, env.store.get(old))
        assertTrue(env.store.get(dest)!!.bytes.decodeToString().contains("ТЕЛО-44"))
        assertEquals(1, Vault(env.app).readAllNotes().count { !it.trashed })
        assertFalse(env.store.keys().any { it.contains("(obsidian)") })
    }

    @Test
    fun s3Edit045RenameOldKeyWithDriftDoesNotCreateNote() {
        val env = synced(note("edit-45", "Старое имя", "ТЕЛО-45"))
        val local = env.note.copy(title = "Новое имя", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val dest = "00 - Mobile/Новое имя.md"
        val old = "00 - Mobile/Старое имя.md"
        val drifted = env.store.get(dest)!!.bytes.decodeToString()
            .replace("ТЕЛО-45", "ТЕЛО-45\nправка Obsidian")
        env.store.put(old, drifted.toByteArray(), 9_999_999)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local.copy(title = "Новое имя"))))
        val live = Vault(env.app).readAllNotes().filter { !it.trashed }
        assertEquals(1, live.size)
        assertEquals("edit-45", live.single().id)
        assertEquals("ТЕЛО-45", live.single().body.trim())
        assertEquals(null, env.store.get(old))
        assertTrue(env.store.get(dest)!!.bytes.decodeToString().contains("ТЕЛО-45"))
        assertFalse(live.single().body.contains("правка Obsidian"))
    }

    @Test
    fun s3Edit046RenameTombstoneKeepsRemoteHash() {
        val env = synced(note("edit-46", "Старое имя", "ТЕЛО-46"))
        val local = env.note.copy(title = "Новое имя", updatedAt = 80)
        Vault(env.app).writeNote(local)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(local)))
        val index = File(env.app, "sync/s3-index.tsv").readText()
        val oldRow = index.lineSequence().first { it.contains("Старое имя.md") }
        val cols = oldRow.split('\t')
        assertTrue(cols.size >= 6)
        assertTrue(cols[4].toLong() > 0L)
        assertTrue(cols[5].isNotBlank())
    }

    @Test
    fun s3Edit047SameYamlIdExtraFileNotImported() {
        val env = synced(note("edit-47", "Оригинал", "ТЕЛО-47"))
        val copy = env.store.get(env.key)!!.bytes.decodeToString()
            .replace("ТЕЛО-47", "ЧУЖОЙ ТЕКСТ")
        env.store.put("00 - Mobile/Копия имени.md", copy.toByteArray(), 9_999_999)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        val live = Vault(env.app).readAllNotes().filter { !it.trashed }
        assertEquals(1, live.size)
        assertEquals("edit-47", live.single().id)
        assertEquals("ТЕЛО-47", live.single().body.trim())
        assertEquals(null, env.store.get("00 - Mobile/Копия имени.md"))
    }

    @Test
    fun s3Edit048NewRemoteFileWithoutIdStillImports() {
        val env = synced(note("edit-48", "Уже была", "СТАРАЯ"))
        env.store.put("00 - Mobile/Совсем новая.md", "# Совсем новая\n\nОБЛАКО-48\n".toByteArray(), 9)
        S3Sync(env.store, env.app).sync(env.config, S3PushPayload(listOf(env.note)))
        val live = Vault(env.app).readAllNotes().filter { !it.trashed }
        assertEquals(2, live.size)
        assertTrue(live.any { it.id == "edit-48" && it.body.contains("СТАРАЯ") })
        assertTrue(live.any { it.title == "Совсем новая" && it.body.contains("ОБЛАКО-48") })
    }

    @Test
    fun s3Edit040TitleNotDuplicatedInObsidianBody() {
        val env = synced(note("edit-40", "Заголовок с телефона", "только абзац"))
        val remote = env.store.get(env.key)!!.bytes.decodeToString()
        assertTrue(remote.contains("title:"))
        assertTrue(remote.contains("только абзац"))
        assertFalse(Regex("""(?m)^# Заголовок с телефона""").containsMatchIn(remote))
        val parsed = Vault(env.app).readNote("edit-40")!!
        assertEquals("Заголовок с телефона", parsed.title)
        assertEquals("только абзац", parsed.body.trim())
    }

    private data class Env(
        val store: MemoryObjectStore,
        val app: File,
        val config: S3Config,
        val note: NoteEntity,
        val key: String,
    )

    private fun synced(item: NoteEntity): Env {
        val store = MemoryObjectStore()
        val app = tempDir()
        Vault(app).writeNote(item)
        val config = vaultConfig()
        S3Sync(store, app).sync(config, S3PushPayload(listOf(item)))
        val key = store.keys().first { S3Paths.isMarkdown(it) && S3Paths.inPrefix(it, "00 - Mobile") && !it.contains("(") }
        return Env(store, app, config, item, key)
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
        pinned = false,
    )

    private fun tempDir(): File = File.createTempFile("s3edit", "dir").apply {
        delete()
        mkdirs()
    }
}
