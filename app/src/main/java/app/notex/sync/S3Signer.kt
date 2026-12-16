package app.notex.sync

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal object S3Signer {
    private val amzDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
        .withZone(ZoneOffset.UTC)
    private val dateStampFmt = DateTimeFormatter.ofPattern("yyyyMMdd")
        .withZone(ZoneOffset.UTC)

    data class Signed(
        val amzDate: String,
        val authorization: String,
        val payloadHash: String,
        val signedHeaders: String,
        val canonicalRequest: String,
        val stringToSign: String,
        val signature: String,
    )

    fun amzDate(now: Instant): String = amzDateFmt.format(now)

    fun dateStamp(now: Instant): String = dateStampFmt.format(now)

    fun sign(
        method: String,
        canonicalUri: String,
        query: Map<String, String>,
        headers: Map<String, String>,
        payload: ByteArray,
        region: String,
        accessKey: String,
        secretKey: String,
        now: Instant,
    ): Signed {
        val payloadHash = sha256Hex(payload)
        val date = amzDate(now)
        val stamp = dateStamp(now)
        val merged = headers.mapKeys { it.key.lowercase() }.toMutableMap()
        merged["x-amz-date"] = date
        merged["x-amz-content-sha256"] = payloadHash
        val signedNames = merged.keys.sorted()
        val canonicalHeaders = signedNames.joinToString("") { name ->
            "$name:${merged.getValue(name).trim()}\n"
        }
        val signedHeaders = signedNames.joinToString(";")
        val canonicalQuery = query.entries
            .sortedBy { it.key }
            .joinToString("&") { (key, value) ->
                "${uriEncode(key, encodeSlash = true)}=${uriEncode(value, encodeSlash = true)}"
            }
        val canonicalRequest = buildString {
            append(method.uppercase())
            append('\n')
            append(canonicalUri)
            append('\n')
            append(canonicalQuery)
            append('\n')
            append(canonicalHeaders)
            append('\n')
            append(signedHeaders)
            append('\n')
            append(payloadHash)
        }
        val scope = "$stamp/$region/s3/aws4_request"
        val stringToSign = buildString {
            append("AWS4-HMAC-SHA256\n")
            append(date)
            append('\n')
            append(scope)
            append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8)))
        }
        val signingKey = signingKey(secretKey, stamp, region)
        val signature = hmacSha256(signingKey, stringToSign).toHex()
        val authorization =
            "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, SignedHeaders=$signedHeaders, Signature=$signature"
        return Signed(
            amzDate = date,
            authorization = authorization,
            payloadHash = payloadHash,
            signedHeaders = signedHeaders,
            canonicalRequest = canonicalRequest,
            stringToSign = stringToSign,
            signature = signature,
        )
    }

    fun uriEncode(raw: String, encodeSlash: Boolean): String {
        val bytes = raw.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size * 3)
        for (byte in bytes) {
            val code = byte.toInt() and 0xff
            val ch = code.toChar()
            val unreserved = ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
                ch == '-' || ch == '_' || ch == '.' || ch == '~'
            when {
                unreserved -> out.append(ch)
                ch == '/' && !encodeSlash -> out.append('/')
                else -> out.append('%').append("%02X".format(code))
            }
        }
        return out.toString()
    }

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).toHex()

    fun signingKey(secret: String, dateStamp: String, region: String): ByteArray {
        val kDate = hmacSha256("AWS4$secret".toByteArray(Charsets.UTF_8), dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, "s3")
        return hmacSha256(kService, "aws4_request")
    }

    fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
