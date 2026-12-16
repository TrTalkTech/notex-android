package app.notex.sync

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scenario ids NX-S3CHK-001…008 in docs/notex/notex-test-registry.md. */
class S3CheckTest {
    private val base = S3Config(
        endpoint = "http://127.0.0.1:1",
        region = "us-east-1",
        bucket = "notes",
        accessKey = "a",
        secretKey = "s",
        pathStyle = true,
    )

    @Test
    fun nxS3Chk001ProbeWritesReadsDeletesInsidePrefix() {
        val store = MemoryObjectStore()
        store.put("outside.md", "x".toByteArray(), 1)
        val config = base.copy(prefix = "phone/notes", mode = S3Mode.ARCHIVE)
        val result = S3Check.run(store, config, token = "t1", nowSeconds = 10)
        assertTrue(result.message, result.ok)
        assertEquals(listOf("Настройки", "Список объектов", "Запись", "Чтение", "Удаление"), result.steps.map { it.label })
        assertNull(store.get("phone/notes/.notex/probe-t1.txt"))
        assertEquals(setOf("outside.md"), store.keys().toSet())
        assertEquals(S3Check.fingerprint(config), result.fingerprint)
    }

    @Test
    fun nxS3Chk002MissingFieldsStopBeforeNetwork() {
        val result = S3Check.run(MemoryObjectStore(), base.copy(secretKey = ""), "t", 1)
        assertFalse(result.ok)
        assertEquals(1, result.steps.size)
        assertTrue(result.message, result.message.contains("secret key"))
    }

    @Test
    fun nxS3Chk003FolderModeNeedsFolder() {
        val result = S3Check.run(MemoryObjectStore(), base.copy(mode = S3Mode.VAULT_FOLDER, prefix = " / "), "t", 1)
        assertFalse(result.ok)
        assertTrue(result.message, result.message.contains("папка"))
    }

    @Test
    fun nxS3Chk004AnyChangedFieldDropsVerification() {
        val config = base.copy(prefix = "a")
        val print = S3Check.fingerprint(config)
        assertTrue(S3Check.isVerified(config, print))
        listOf(
            config.copy(endpoint = "http://other"),
            config.copy(bucket = "other"),
            config.copy(secretKey = "other"),
            config.copy(prefix = "b"),
            config.copy(mode = S3Mode.VAULT_FOLDER),
            config.copy(pathStyle = false),
        ).forEach { assertFalse(it.toString(), S3Check.isVerified(it, print)) }
        assertTrue(S3Check.isVerified(config.copy(prefix = "/a/"), print))
        assertFalse(S3Check.isVerified(config, ""))
    }

    @Test
    fun nxS3Chk005WrongSecretFailsAtList() {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setResponseCode(403)
                    .setBody("<Error><Code>SignatureDoesNotMatch</Code></Error>"),
            )
            server.start()
            val config = base.copy(endpoint = server.url("/").toString())
            val result = S3Check.run(S3Client(config), config, "t", 1)
            assertFalse(result.ok)
            assertEquals("Список объектов", result.steps.last().label)
            assertTrue(result.message, result.message.contains("403"))
        }
    }

    @Test
    fun nxS3Chk006ReadOnlyKeyFailsAtWrite() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("<ListBucketResult><IsTruncated>false</IsTruncated></ListBucketResult>"))
            server.enqueue(MockResponse().setResponseCode(403).setBody("<Error><Code>AccessDenied</Code></Error>"))
            server.start()
            val config = base.copy(endpoint = server.url("/").toString())
            val result = S3Check.run(S3Client(config), config, "t", 1)
            assertFalse(result.ok)
            assertEquals("Запись", result.steps.last().label)
        }
    }

    @Test
    fun nxS3Chk007UnreachableHostFailsCleanly() {
        val config = base.copy(endpoint = "http://127.0.0.1:9")
        val result = S3Check.run(S3Client(config), config, "t", 1)
        assertFalse(result.ok)
        assertEquals("Список объектов", result.steps.last().label)
    }

    @Test
    fun nxS3Chk008ProbeCountIgnoresOwnProbeDir() {
        val store = MemoryObjectStore()
        store.put("p/a.md", "a".toByteArray(), 1)
        store.put("p/.notex/probe-old.txt", "x".toByteArray(), 1)
        val result = S3Check.run(store, base.copy(prefix = "p"), "t", 1)
        assertTrue(result.ok)
        assertEquals(1, result.objects)
    }
}
