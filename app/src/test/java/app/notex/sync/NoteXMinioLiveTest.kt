package app.notex.sync

import app.notex.data.NoteEntity
import app.notex.data.showsInNoteList
import app.notex.notes.ChecklistSortResult
import app.notex.notes.NoteBlock
import app.notex.notes.NoteChecklistSort
import app.notex.notes.NoteMarkup
import app.notex.vault.Vault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant

/**
 * Live suite against real MinIO in Docker (`tools/minio/notex-minio.sh up`).
 * Scenario ids NX-MINIO-001…008 in docs/notex/notex-test-registry.md.
 * Each run uses fresh bucket names / prefixes so runs never mix.
 */
class NoteXMinioLiveTest {
    companion object {
        private val endpoint = System.getenv("NOTEX_MINIO_ENDPOINT") ?: "http://127.0.0.1:19100"
        private val key = System.getenv("NOTEX_MINIO_KEY") ?: "notex"
        private val secret = System.getenv("NOTEX_MINIO_SECRET").orEmpty()
        private val run = System.currentTimeMillis().toString(36)
        private val proof = File("build/notex-minio-proof.txt")

        @BeforeClass
        @JvmStatic
        fun header() {
            if (!reachable()) return
            proof.parentFile?.mkdirs()
            proof.appendText("\n=== NoteX MinIO live run $run at ${Instant.now()} endpoint=$endpoint ===\n")
        }

        private fun reachable(): Boolean = runCatching {
            val conn = URI("$endpoint/minio/health/live").toURL().openConnection() as HttpURLConnection
            conn.connectTimeout = 800
            conn.readTimeout = 800
            conn.responseCode in 200..299
        }.getOrDefault(false)
    }

    private fun config(bucket: String, prefix: String = "", mode: S3Mode = S3Mode.ARCHIVE) = S3Config(
        endpoint = endpoint,
        region = "us-east-1",
        bucket = bucket,
        accessKey = key,
        secretKey = secret,
        pathStyle = true,
        prefix = prefix,
        mode = mode,
    )

    private fun live() {
        Assume.assumeTrue("задайте NOTEX_MINIO_SECRET", secret.isNotBlank())
        Assume.assumeTrue("MinIO не запущен на $endpoint", reachable())
    }

    private fun phone(name: String): File = File.createTempFile("notex-$name", "dir").apply { delete(); mkdirs() }

    private fun note(id: String, title: String, body: String, at: Long = 1_765_000_000_000) =
        NoteEntity(id, at, at, title, body, false)

    private fun record(label: String, client: S3Client, prefix: String) {
        val keys = client.list(prefix).map { "  ${it.key}  (${it.size} B)" }
        proof.appendText("[$label] list '${prefix.ifEmpty { "<bucket root>" }}' → ${keys.size} objects\n")
        keys.forEach { proof.appendText(it + "\n") }
    }

    @Test
    fun nxMinio001CheckPassesOnRealBucketAndLeavesNoProbe() {
        live()
        val cfg = config("notex-check-$run", prefix = "phone")
        val client = S3Client(cfg)
        client.ensureBucket()
        val result = S3Check.run(client, cfg, "live1", Instant.now().epochSecond)
        assertTrue(result.message, result.ok)
        assertTrue(client.list("").none { it.key.contains("probe-") })
        proof.appendText("[NX-MINIO-001] check ok: ${result.steps.joinToString { it.label + "=" + it.ok }}\n")
    }

    @Test
    fun nxMinio002WrongSecretFailsCheck() {
        live()
        val good = config("notex-check-$run")
        S3Client(good).ensureBucket()
        val bad = good.copy(secretKey = "wrong-secret")
        val result = S3Check.run(S3Client(bad), bad, "live2", Instant.now().epochSecond)
        assertFalse(result.ok)
        assertEquals("Список объектов", result.steps.last().label)
        assertTrue(result.message, result.message.contains("403"))
        proof.appendText("[NX-MINIO-002] wrong secret → ${result.message}\n")
    }

    @Test
    fun nxMinio003ArchiveAtBucketRootRoundTripsToSecondPhone() {
        live()
        val cfg = config("notex-root-$run")
        val client = S3Client(cfg)
        client.ensureBucket()
        val a = phone("a")
        val list = note("root-1", "Покупки", "- [ ] хлеб\n- [x] молоко")
        val plain = note("root-2", "Идеи", "**жирно** и обычный текст")
        Vault(a).writeNote(list)
        Vault(a).writeNote(plain)
        File(Vault(a).noteDir(plain.id), "0.png").writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
        Vault(a).writeNote(plain.copy(body = plain.body + "\n\n![](0.png)"))
        val pushed = S3Sync(client, a).sync(cfg, S3PushPayload(Vault(a).readAllNotes()))
        assertTrue(pushed.message, pushed.uploaded >= 3)
        val keys = client.list("").map { it.key }
        assertTrue(keys.toString(), keys.any { it == "notes/root-1/index.md" })
        assertTrue(keys.toString(), keys.any { it == "notes/root-2/0.png" })
        val b = phone("b")
        S3Sync(client, b).sync(cfg, S3PushPayload(emptyList()))
        val got = Vault(b).readAllNotes().associateBy { it.id }
        assertEquals("Покупки", got["root-1"]?.title)
        assertTrue(got["root-1"]!!.body.contains("- [x] молоко"))
        assertTrue(File(Vault(b).noteDir("root-2"), "0.png").isFile)
        record("NX-MINIO-003 bucket root", client, "")
    }

    @Test
    fun nxMinio004ArchiveInsidePrefixStaysInsidePrefix() {
        live()
        val bucket = "notex-shared-$run"
        val cfg = config(bucket, prefix = "devices/pixel")
        val client = S3Client(cfg)
        client.ensureBucket()
        client.put("outside/canary.md", "CANARY\n".toByteArray(), 1_700_000_000)
        val a = phone("p")
        Vault(a).writeNote(note("pref-1", "В префиксе", "текст"))
        S3Sync(client, a).sync(cfg, S3PushPayload(Vault(a).readAllNotes()))
        val all = client.list("").map { it.key }
        assertTrue(all.toString(), all.contains("devices/pixel/notes/pref-1/index.md"))
        assertTrue(all.toString(), all.filter { it != "outside/canary.md" }.all { it.startsWith("devices/pixel/") })
        assertEquals("CANARY\n", client.get("outside/canary.md")!!.bytes.decodeToString())
        val b = phone("p2")
        S3Sync(client, b).sync(cfg, S3PushPayload(emptyList()))
        assertEquals("В префиксе", Vault(b).readNote("pref-1")?.title)
        record("NX-MINIO-004 archive in prefix", client, "")
    }

    @Test
    fun nxMinio005FolderModeWritesReadableMarkdownAndPullsRemoteEdit() {
        live()
        val bucket = "notex-shared-$run"
        val cfg = config(bucket, prefix = "00 - Mobile", mode = S3Mode.VAULT_FOLDER)
        val client = S3Client(cfg)
        client.ensureBucket()
        client.put("Daily/не трогать.md", "# Daily\n".toByteArray(), 1_700_000_000)
        val a = phone("f")
        val item = note("fold-1", "Список дел", "- [ ] позвонить\n- [x] купить")
        Vault(a).writeNote(item)
        S3Sync(client, a).sync(cfg, S3PushPayload(listOf(item)))
        val md = client.list("00 - Mobile/").firstOrNull { it.key.endsWith("Список дел.md") }
        assertNotNull(client.list("00 - Mobile/").map { it.key }.toString(), md)
        val text = client.get(md!!.key)!!.bytes.decodeToString()
        assertTrue(text, text.contains("- [ ] позвонить"))
        client.put(md.key, (text.trimEnd() + "\n- [ ] из Obsidian\n").toByteArray(), Instant.now().epochSecond + 60)
        S3Sync(client, a).sync(cfg, S3PushPayload(Vault(a).readAllNotes()))
        assertTrue(Vault(a).readNote("fold-1")!!.body.contains("из Obsidian"))
        assertEquals("# Daily\n", client.get("Daily/не трогать.md")!!.bytes.decodeToString())
        record("NX-MINIO-005 folder mode", client, "00 - Mobile/")
    }

    @Test
    fun nxMinio006FolderModeDeletesOnlyOwnPrefixKeys() {
        live()
        val bucket = "notex-shared-$run"
        val cfg = config(bucket, prefix = "del-$run", mode = S3Mode.VAULT_FOLDER).copy(syncDeletions = true)
        val client = S3Client(cfg)
        client.ensureBucket()
        client.put("outside-del-canary.md", "KEEP\n".toByteArray(), 1_700_000_000)
        val a = phone("d")
        val item = note("del-1", "Удалить меня", "временно")
        Vault(a).writeNote(item)
        S3Sync(client, a).sync(cfg, S3PushPayload(listOf(item)))
        assertTrue(client.list("del-$run/").any { it.key.endsWith("Удалить меня.md") })
        Vault(a).deleteNote(item.id)
        S3Sync(client, a).sync(cfg, S3PushPayload(emptyList()))
        val keys = client.list("del-$run/").map { it.key }
        assertTrue(keys.none { it.endsWith("Удалить меня.md") && !it.contains("/Trash/") })
        assertTrue(keys.any { it.contains("/Trash/") && it.contains("Удалить меня") && it.endsWith(".md") })
        assertTrue(Vault(a).readAllNotes().none { it.showsInNoteList() && it.id == item.id })
        assertEquals("KEEP\n", client.get("outside-del-canary.md")!!.bytes.decodeToString())
        record("NX-MINIO-006 folder deletions", client, "del-$run/")
    }

    @Test
    fun nxMinio007SortedChecklistArrivesSortedOnSecondPhone() {
        live()
        val cfg = config("notex-root-$run", prefix = "sorted")
        val client = S3Client(cfg)
        client.ensureBucket()
        val body = "- [x] молоко\n- [ ] хлеб\n- [x] сыр\n- [ ] чай"
        val doc = (NoteMarkup.parse(body).blocks.first() as NoteBlock.Text).doc
        val sorted = NoteChecklistSort.sort(doc, 0) as ChecklistSortResult.Sorted
        val sortedBody = NoteMarkup.serialize(sorted.doc).trim()
        assertEquals("- [ ] хлеб\n- [ ] чай\n- [x] молоко\n- [x] сыр", sortedBody)
        val a = phone("s")
        Vault(a).writeNote(note("sort-1", "Сортировка", sortedBody))
        S3Sync(client, a).sync(cfg, S3PushPayload(Vault(a).readAllNotes()))
        val b = phone("s2")
        S3Sync(client, b).sync(cfg, S3PushPayload(emptyList()))
        assertEquals(sortedBody, Vault(b).readNote("sort-1")!!.body.trim())
        record("NX-MINIO-007 sorted checklist", client, "sorted/")
    }

    @Test
    fun nxMinio008SecondSyncIsNoOp() {
        live()
        val cfg = config("notex-root-$run", prefix = "idem")
        val client = S3Client(cfg)
        client.ensureBucket()
        val a = phone("i")
        Vault(a).writeNote(note("idem-1", "Повтор", "один раз"))
        S3Sync(client, a).sync(cfg, S3PushPayload(Vault(a).readAllNotes()))
        val again = S3Sync(client, a).sync(cfg, S3PushPayload(Vault(a).readAllNotes()))
        assertEquals(again.message, 0, again.uploaded)
        assertEquals(again.message, 0, again.downloaded)
        proof.appendText("[NX-MINIO-008] second sync: ${again.message}\n")
    }
}
