package app.notex.sync

import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.net.URI
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class S3Client(
    private val config: S3Config,
    private val http: OkHttpClient = defaultHttp(),
    private val clock: () -> Instant = { Instant.now() },
) : ObjectStore {
    override fun list(prefix: String): List<RemoteObject> {
        val collected = mutableListOf<RemoteObject>()
        var token: String? = null
        do {
            val query = linkedMapOf(
                "list-type" to "2",
                "prefix" to prefix,
            )
            if (token != null) query["continuation-token"] = token
            val response = execute("GET", "", query, ByteArray(0), emptyMap())
            val xml = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error(s3Error("Список объектов", response.code, xml))
            }
            val page = parseListBucket(xml)
            collected += page.objects
            token = if (page.truncated) page.nextToken else null
        } while (!token.isNullOrBlank())
        return collected
    }

    override fun get(key: String): RemoteBytes? {
        val response = execute("GET", key, emptyMap(), ByteArray(0), emptyMap())
        if (response.code == 404) {
            response.close()
            return null
        }
        val bytes = response.body?.bytes() ?: ByteArray(0)
        if (!response.isSuccessful) {
            error(s3Error("Чтение $key", response.code, bytes.decodeToString().take(400)))
        }
        return RemoteBytes(metaFrom(response, key, bytes.size.toLong()), bytes)
    }

    override fun put(
        key: String,
        bytes: ByteArray,
        mtimeSeconds: Long,
        contentType: String,
    ): RemoteObject {
        val headers = mapOf(
            "content-type" to contentType,
            "x-amz-meta-mtime" to mtimeSeconds.toString(),
        )
        val response = execute("PUT", key, emptyMap(), bytes, headers)
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            error(s3Error("Запись $key", response.code, body))
        }
        val etag = stripEtag(response.header("ETag")).ifBlank { S3Signer.sha256Hex(bytes) }
        return RemoteObject(
            key = key,
            size = bytes.size.toLong(),
            etag = etag,
            lastModifiedMillis = mtimeSeconds * 1000L,
            mtimeSeconds = mtimeSeconds,
            contentType = contentType,
        )
    }

    override fun head(key: String): RemoteObject? {
        val response = execute("HEAD", key, emptyMap(), ByteArray(0), emptyMap())
        response.close()
        if (response.code == 404) return null
        if (!response.isSuccessful) {
            error(s3Error("Проверка $key", response.code, ""))
        }
        return metaFrom(response, key, response.header("Content-Length")?.toLongOrNull() ?: 0L)
    }

    override fun delete(key: String) {
        val response = execute("DELETE", key, emptyMap(), ByteArray(0), emptyMap())
        response.close()
        if (response.code == 404) return
        if (!response.isSuccessful) {
            error(s3Error("Удаление $key", response.code, ""))
        }
    }

    fun ping(): Int = list(config.normalizedPrefix()).size

    fun ensureBucket() {
        val response = execute("PUT", "", emptyMap(), ByteArray(0), emptyMap())
        val body = response.body?.string().orEmpty()
        if (response.code in 200..299 || response.code == 409) return
        error(s3Error("Создание бакета", response.code, body))
    }

    private fun execute(
        method: String,
        key: String,
        query: Map<String, String>,
        payload: ByteArray,
        extraHeaders: Map<String, String>,
    ): Response {
        val target = targetUrl(key, query)
        val now = clock()
        val headers = mutableMapOf(
            "host" to hostHeader(target),
        )
        extraHeaders.forEach { (name, value) -> headers[name.lowercase()] = value }
        val signed = S3Signer.sign(
            method = method,
            canonicalUri = canonicalUri(target),
            query = query,
            headers = headers,
            payload = payload,
            region = config.region,
            accessKey = config.accessKey,
            secretKey = config.secretKey,
            now = now,
        )
        val builder = Request.Builder().url(target)
            .header("Authorization", signed.authorization)
            .header("x-amz-date", signed.amzDate)
            .header("x-amz-content-sha256", signed.payloadHash)
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        val body = if (method == "GET" || method == "HEAD" || method == "DELETE") {
            null
        } else {
            val media = extraHeaders["content-type"] ?: "application/octet-stream"
            payload.toRequestBody(media.toMediaType())
        }
        builder.method(method, body)
        return http.newCall(builder.build()).execute()
    }

    private fun targetUrl(key: String, query: Map<String, String>): HttpUrl {
        val endpoint = parseEndpoint(config.endpoint)
        val builder = HttpUrl.Builder()
            .scheme(endpoint.scheme)
            .host(if (config.pathStyle) endpoint.host else "${config.bucket}.${endpoint.host}")
        if (endpoint.port != null) builder.port(endpoint.port)
        val segments = buildList {
            if (config.pathStyle) add(config.bucket)
            if (key.isNotEmpty()) addAll(key.split('/').filter { it.isNotEmpty() })
        }
        val path = if (segments.isEmpty()) {
            "/"
        } else {
            "/" + segments.joinToString("/") { S3Signer.uriEncode(it, encodeSlash = true) }
        }
        builder.encodedPath(path)
        val canonicalQuery = query.entries
            .sortedBy { it.key }
            .joinToString("&") { (name, value) ->
                "${S3Signer.uriEncode(name, encodeSlash = true)}=${S3Signer.uriEncode(value, encodeSlash = true)}"
            }
        if (canonicalQuery.isNotEmpty()) builder.encodedQuery(canonicalQuery)
        return builder.build()
    }

    private fun canonicalUri(url: HttpUrl): String {
        val encoded = url.encodedPath.ifBlank { "/" }
        return if (encoded.startsWith("/")) encoded else "/$encoded"
    }

    private fun hostHeader(url: HttpUrl): String {
        val defaultPort = if (url.scheme == "https") 443 else 80
        return if (url.port == defaultPort) url.host else "${url.host}:${url.port}"
    }

    private fun metaFrom(response: Response, key: String, size: Long): RemoteObject {
        val mtime = response.header("x-amz-meta-mtime")?.toLongOrNull()
        val lastModified = response.header("Last-Modified")?.let { parseHttpDate(it) } ?: 0L
        return RemoteObject(
            key = key,
            size = size,
            etag = stripEtag(response.header("ETag")),
            lastModifiedMillis = lastModified,
            mtimeSeconds = mtime,
            contentType = response.header("Content-Type") ?: "application/octet-stream",
        )
    }

    companion object {
        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        internal data class Endpoint(val scheme: String, val host: String, val port: Int?)

        internal fun parseEndpoint(raw: String): Endpoint {
            val trimmed = raw.trim()
            require(trimmed.isNotBlank()) { "Адрес S3 пустой" }
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val uri = URI(withScheme)
            val host = uri.host ?: error("Не удалось разобрать адрес S3")
            val port = if (uri.port > 0) uri.port else null
            val scheme = (uri.scheme ?: "https").lowercase()
            return Endpoint(scheme, host, port)
        }

        internal fun stripEtag(raw: String?): String {
            var value = xmlUnescape(raw.orEmpty().trim())
            if (value.startsWith("W/", ignoreCase = true)) {
                value = value.substring(2).trim()
            }
            return value.trim().trim('"')
        }

        internal fun parseHttpDate(raw: String): Long = runCatching {
            ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
        }.getOrDefault(0L)

        internal fun s3Error(action: String, code: Int, body: String): String {
            val snippet = body.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().take(180)
            return if (snippet.isBlank()) "$action: HTTP $code" else "$action: HTTP $code, $snippet"
        }

        internal data class ListPage(
            val objects: List<RemoteObject>,
            val truncated: Boolean,
            val nextToken: String?,
        )

        internal fun parseListBucket(xml: String): ListPage {
            val objects = Regex(
                "<(?:[A-Za-z0-9]+:)?Contents>(.*?)</(?:[A-Za-z0-9]+:)?Contents>",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            ).findAll(xml).mapNotNull { match ->
                val chunk = match.groupValues[1]
                val key = xmlUnescape(xmlTag(chunk, "Key") ?: return@mapNotNull null)
                if (key.isBlank() || key.endsWith("/")) return@mapNotNull null
                val etag = stripEtag(xmlUnescape(xmlTag(chunk, "ETag").orEmpty()))
                val size = xmlTag(chunk, "Size")?.toLongOrNull() ?: 0L
                val modified = xmlTag(chunk, "LastModified")?.let { parseIso(it) } ?: 0L
                RemoteObject(
                    key = key,
                    size = size,
                    etag = etag,
                    lastModifiedMillis = modified,
                )
            }.toList()
            val truncated = xmlTag(xml, "IsTruncated").equals("true", ignoreCase = true)
            val token = xmlTag(xml, "NextContinuationToken")?.let { xmlUnescape(it) }
            return ListPage(objects, truncated, token)
        }

        private fun xmlTag(xml: String, name: String): String? {
            val regex = Regex(
                "<(?:[A-Za-z0-9]+:)?$name>(.*?)</(?:[A-Za-z0-9]+:)?$name>",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
            )
            return regex.find(xml)?.groupValues?.get(1)
        }

        internal fun xmlUnescape(raw: String): String {
            val named = raw
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
            return named.replace(Regex("&#(x?[0-9a-fA-F]+);", RegexOption.IGNORE_CASE)) { match ->
                val body = match.groupValues[1]
                val code = if (body.startsWith("x", ignoreCase = true)) {
                    body.substring(1).toIntOrNull(16)
                } else {
                    body.toIntOrNull(10)
                } ?: return@replace match.value
                if (code !in 1..0x10FFFF) return@replace match.value
                String(Character.toChars(code))
            }
        }

        private fun parseIso(raw: String): Long = runCatching {
            Instant.parse(raw).toEpochMilli()
        }.getOrDefault(0L)
    }
}
