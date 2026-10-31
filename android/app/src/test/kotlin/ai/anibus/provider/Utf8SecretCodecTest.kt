package ai.anibus.provider

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * JVM regression tests for [Utf8SecretCodec] (the pure encoding/decoding
 * core extracted from [SecretKeystoreStore] so it can be exercised without
 * an Android runtime). Covers the lossless round trip for plain ASCII,
 * accented text, and supplementary-pair characters, plus strict rejection
 * of malformed/truncated UTF-8 and unpaired surrogate secrets.
 */
class Utf8SecretCodecTest {

    /** Encode/decode must reproduce both the exact UTF-8 bytes and the exact chars. */
    private fun assertRoundTrip(secret: String) {
        val encoded = Utf8SecretCodec.encode(secret.toCharArray())
        assertArrayEquals(
            "encode() must produce the standard UTF-8 bytes",
            secret.toByteArray(Charsets.UTF_8),
            encoded,
        )
        assertArrayEquals(
            "decode() must reproduce the original characters",
            secret.toCharArray(),
            Utf8SecretCodec.decode(encoded),
        )
    }

    // ---------------------------------------------------- round trips

    @Test
    fun `ascii secret round trips unchanged`() {
        assertRoundTrip("sk-abc123")
    }

    @Test
    fun `accented latin and symbols round trip unchanged`() {
        assertRoundTrip("café-✓-benoît")
    }

    @Test
    fun `supplementary-pair chars round trip through surrogate pairs`() {
        // Both emojis encode as 4-byte UTF-8 / two-BMP surrogate pairs in Java;
        // the staged-buffer copy path must not split or corrupt them.
        assertRoundTrip("secret🚀🔑")
    }

    @Test
    fun `empty secret round trips to empty`() {
        assertRoundTrip("")
    }

    // ---------------------------------------------------- strict decode

    @Test
    fun `malformed utf-8 is rejected not silently replaced`() {
        // 0xC3 must start a two-byte sequence, 0x28 ('(') is not a continuation:
        val malformed = byteArrayOf(0xC3.toByte(), 0x28.toByte())
        val e = assertThrows(
            "Malformed sequence must surface as IllegalArgumentException.",
            IllegalArgumentException::class.java,
        ) { Utf8SecretCodec.decode(malformed) }
        assertEquals("Stored credential is not valid UTF-8.", e.message)
    }

    @Test
    fun `truncated utf-8 is rejected at end of input`() {
        // 'a' is fine; 0xE2 announces a three-byte sequence that never arrives:
        val truncated = byteArrayOf('a'.code.toByte(), 0xE2.toByte())
        val e = assertThrows(
            "Truncated sequence must surface as IllegalArgumentException.",
            IllegalArgumentException::class.java,
        ) { Utf8SecretCodec.decode(truncated) }
        assertEquals("Stored credential is not valid UTF-8.", e.message)
    }

    // ---------------------------------------------------- strict encode

    @Test
    fun `unpaired surrogates are rejected on encode`() {
        val secret = charArrayOf('a', 0xD800.toChar(), 'b')
        val e = assertThrows(
            "Unpaired surrogate must surface as IllegalArgumentException.",
            IllegalArgumentException::class.java,
        ) { Utf8SecretCodec.encode(secret) }
        assertEquals("Secret contains characters that are not encodable as UTF-8.", e.message)
    }
}
