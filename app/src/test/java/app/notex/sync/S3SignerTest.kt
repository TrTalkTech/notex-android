package app.notex.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class S3SignerTest {
    @Test
    fun awsGetObjectExampleSignature() {
        val now = Instant.parse("2013-05-24T00:00:00Z")
        val signed = S3Signer.sign(
            method = "GET",
            canonicalUri = "/test.txt",
            query = emptyMap(),
            headers = mapOf(
                "host" to "examplebucket.s3.amazonaws.com",
                "range" to "bytes=0-9",
            ),
            payload = ByteArray(0),
            region = "us-east-1",
            // Public AWS SigV4 example keys from the AWS documentation, not a credential.
            accessKey = "AKIAIOSFODNN7EXAMPLE",
            secretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
            now = now,
        )
        assertEquals("20130524T000000Z", signed.amzDate)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", signed.payloadHash)
        assertEquals("f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41", signed.signature)
    }

    @Test
    fun encodesSpaceAsPercentTwenty() {
        assertEquals("00%20-%20Mobile", S3Signer.uriEncode("00 - Mobile", encodeSlash = true))
        assertEquals("00%20-%20Mobile/a.md", S3Signer.uriEncode("00 - Mobile/a.md", encodeSlash = false))
    }
}
