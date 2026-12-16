package app.notex.sync

import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class S3ClientTest {
    @Test
    fun putGetListThroughSignedHttp() {
        val server = MockWebServer()
        val dispatcher = FakeS3Dispatcher("vault")
        server.dispatcher = dispatcher
        server.start()
        try {
            val config = S3Config(
                endpoint = server.url("/").toString().trimEnd('/'),
                region = "us-east-1",
                bucket = "vault",
                accessKey = "minio",
                secretKey = "minio-secret",
                pathStyle = true,
                prefix = "00 - Mobile",
                mode = S3Mode.VAULT_FOLDER,
            )
            val client = S3Client(config)
            client.put("00 - Mobile/Блокнот.md", "# hi\n".toByteArray(), 1_700_000_000)
            val got = client.get("00 - Mobile/Блокнот.md")
            assertEquals("# hi\n", got!!.bytes.decodeToString())
            val listed = client.list("00 - Mobile/")
            assertEquals(1, listed.size)
            assertEquals("00 - Mobile/Блокнот.md", listed[0].key)
            client.delete("00 - Mobile/Блокнот.md")
            assertEquals(null, client.get("00 - Mobile/Блокнот.md"))
            val recorded = server.takeRequest()
            assertTrue(recorded.getHeader("Authorization")!!.startsWith("AWS4-HMAC-SHA256"))
            assertTrue(recorded.getHeader("x-amz-content-sha256")!!.isNotBlank())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun syncOverHttpMatchesMemoryStoreRoundTrip() {
        val server = MockWebServer()
        server.dispatcher = FakeS3Dispatcher("clean")
        server.start()
        try {
            val config = S3Config(
                endpoint = server.url("/").toString().trimEnd('/'),
                region = "us-east-1",
                bucket = "clean",
                accessKey = "k",
                secretKey = "s",
                pathStyle = true,
                mode = S3Mode.ARCHIVE,
            )
            val phone = File.createTempFile("http-a", "dir").apply { delete(); mkdirs() }
            val note = app.notex.data.NoteEntity("id-http", 1, 2, "HTTP", "тело", false, false)
            app.notex.vault.Vault(phone).writeNote(note)
            S3Sync(S3Client(config), phone).sync(config, S3PushPayload(listOf(note)))
            val clean = File.createTempFile("http-b", "dir").apply { delete(); mkdirs() }
            S3Sync(S3Client(config), clean).sync(config, S3PushPayload(emptyList()))
            val restored = app.notex.vault.Vault(clean).readNote("id-http")
            assertEquals("HTTP", restored?.title)
            assertTrue(restored!!.body.contains("тело"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun s3Etag001NumericEntityEtagStripsToHash() {
        val xml = """
            <ListBucketResult>
              <Contents>
                <Key>00 - Mobile/a.md</Key>
                <ETag>&#34;abc123&#34;</ETag>
                <Size>1</Size>
                <LastModified>2026-01-01T00:00:00.000Z</LastModified>
              </Contents>
              <IsTruncated>false</IsTruncated>
            </ListBucketResult>
        """.trimIndent()
        val page = S3Client.parseListBucket(xml)
        assertEquals(1, page.objects.size)
        assertEquals("abc123", page.objects[0].etag)
        assertEquals("00 - Mobile/a.md", page.objects[0].key)
    }

    @Test
    fun s3Etag002NamedQuoteEntityStripsToHash() {
        val xml = """
            <ListBucketResult>
              <Contents>
                <Key>00 - Mobile/b.md</Key>
                <ETag>&quot;deadbeef&quot;</ETag>
                <Size>1</Size>
                <LastModified>2026-01-01T00:00:00.000Z</LastModified>
              </Contents>
              <IsTruncated>false</IsTruncated>
            </ListBucketResult>
        """.trimIndent()
        val page = S3Client.parseListBucket(xml)
        assertEquals("deadbeef", page.objects[0].etag)
        assertEquals("deadbeef", S3Client.stripEtag("&#x22;deadbeef&#x22;"))
    }
}
