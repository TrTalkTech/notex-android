package app.notex.sync

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.RecordedRequest
import java.net.URLDecoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class FakeS3Dispatcher(
    private val bucket: String,
    private val memory: MemoryObjectStore = MemoryObjectStore(),
) : Dispatcher() {
    fun store(): MemoryObjectStore = memory

    override fun dispatch(request: RecordedRequest): MockResponse {
        val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
        val path = url.encodedPath
        val decoded = path.split('/').filter { it.isNotEmpty() }.joinToString("/") {
            URLDecoder.decode(it, Charsets.UTF_8)
        }
        val key = when {
            decoded == bucket || decoded.isEmpty() -> ""
            decoded.startsWith("$bucket/") -> decoded.removePrefix("$bucket/")
            else -> decoded
        }
        if (request.method == "GET" && url.queryParameter("list-type") == "2") {
            val prefix = url.queryParameter("prefix").orEmpty()
            return list(prefix)
        }
        return when (request.method) {
            "PUT" -> {
                val bytes = request.body.readByteArray()
                val mtime = request.getHeader("x-amz-meta-mtime")?.toLongOrNull()
                    ?: (System.currentTimeMillis() / 1000)
                val meta = memory.put(key, bytes, mtime)
                MockResponse()
                    .setResponseCode(200)
                    .setHeader("ETag", "\"${meta.etag}\"")
                    .setHeader("x-amz-meta-mtime", mtime.toString())
            }
            "GET" -> {
                val got = memory.get(key) ?: return MockResponse().setResponseCode(404)
                objectResponse(got, body = true)
            }
            "HEAD" -> {
                val got = memory.get(key) ?: return MockResponse().setResponseCode(404)
                objectResponse(got, body = false)
            }
            "DELETE" -> {
                memory.delete(key)
                MockResponse().setResponseCode(204)
            }
            else -> MockResponse().setResponseCode(405)
        }
    }

    private fun list(prefix: String): MockResponse {
        val objects = memory.list(prefix)
        val xml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?><ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">""")
            append("<Name>").append(bucket).append("</Name>")
            append("<Prefix>").append(xmlEscape(prefix)).append("</Prefix>")
            append("<IsTruncated>false</IsTruncated>")
            objects.forEach { obj ->
                append("<Contents>")
                append("<Key>").append(xmlEscape(obj.key)).append("</Key>")
                append("<LastModified>").append(Instant.ofEpochMilli(obj.lastModifiedMillis.coerceAtLeast(0)).toString()).append("</LastModified>")
                append("<ETag>&#34;").append(obj.etag).append("&#34;</ETag>")
                append("<Size>").append(obj.size).append("</Size>")
                append("</Contents>")
            }
            append("</ListBucketResult>")
        }
        return MockResponse().setResponseCode(200).setBody(xml).setHeader("Content-Type", "application/xml")
    }

    private fun objectResponse(got: RemoteBytes, body: Boolean): MockResponse {
        val httpDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.ofEpochMilli(got.meta.lastModifiedMillis.coerceAtLeast(0)).atZone(ZoneOffset.UTC),
        )
        val response = MockResponse()
            .setResponseCode(200)
            .setHeader("ETag", "\"${got.meta.etag}\"")
            .setHeader("Content-Type", got.meta.contentType)
            .setHeader("Content-Length", got.bytes.size.toString())
            .setHeader("Last-Modified", httpDate)
        got.meta.mtimeSeconds?.let { response.setHeader("x-amz-meta-mtime", it.toString()) }
        if (body) response.setBody(okio.Buffer().write(got.bytes))
        return response
    }

    private fun xmlEscape(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
