package ai.anibus.provider

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal HTTP boundary so every provider call goes device-to-provider
 * directly (no developer-owned proxy) while staying testable: provider
 * classes take a [HttpTransport]; JVM tests inject a scripted fake.
 *
 * Streaming needs the raw body stream, so responses hand out [HttpResponse.openBody]
 * rather than pre-read text. Callers MUST consume/close the stream once.
 *
 * Threading: callers run [HttpTransport.execute] inside Dispatchers.IO
 * (the production wiring does this once, in the provider engine); the
 * transport itself performs blocking network I/O on the calling thread.
 */
data class HttpRequest(
    val url: String,
    val method: String = "POST",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val connectTimeoutMs: Int = 10_000,
    val readTimeoutMs: Int = 120_000,
)

data class HttpResponse(
    val statusCode: Int,
    val headers: Map<String, String>,
    val openBody: () -> InputStream,
) {
    /**
     * Convenience for non-streaming reads; closes the stream.
     *
     * Counts RAW BYTES, not decoded chars: the same limit semantics as the
     * provider-side budget. A multibyte UTF-8 body of N chars can be up to
     * 4N bytes, so char counting would silently over-read past [maxBytes].
     */
    fun readBodyText(maxBytes: Long = 8L * 1024 * 1024): String =
        openBody().use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw ProviderException.BadResponse("Response body exceeds $maxBytes bytes.")
                }
                out.write(buf, 0, n)
            }
            String(out.toByteArray(), Charsets.UTF_8)
        }

}

interface HttpTransport {
    suspend fun execute(request: HttpRequest): HttpResponse
}

/**
 * The real transport: direct HttpURLConnection from the device to the provider
 * endpoint. Deliberately dependency-free (no OkHttp) to keep the app light on
 * low-memory devices. All [ProviderException] mapping from HTTP status codes
 * happens here exactly once, so provider adapters stay thread-thin.
 */
class HttpUrlTransport : HttpTransport {

    override suspend fun execute(request: HttpRequest): HttpResponse {
        var connection: HttpURLConnection? = null
        // The UTF-8 body is computed once: its size is the declared
        // Content-Length AND the payload actually written below.
        val bodyBytes = request.body?.toByteArray(Charsets.UTF_8)
        try {
            val conn = (URL(request.url).openConnection() as HttpURLConnection).apply {
                requestMethod = request.method
                connectTimeout = request.connectTimeoutMs
                readTimeout = request.readTimeoutMs
                request.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                bodyBytes?.let {
                    doOutput = true
                    setFixedLengthStreamingMode(it.size)
                }
                setRequestProperty("Connection", "close")
                setRequestProperty("Accept-Encoding", "identity")
            }
            connection = conn

            // Actually transmit the declared body and close the output stream
            // before reading the response. (Previously the body was measured
            // but never written, leaving the provider waiting for its bytes.)
            if (bodyBytes != null) {
                conn.outputStream.use { it.write(bodyBytes) }
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                // The full error taxonomy maps exactly HERE (once). Adapters
                // never re-inspect status codes; they only enrich messages.
                val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                val body: String? = try { conn.errorStream?.let { readCapped(it, ERROR_SNIPPET_BYTES) } } catch (_: IOException) { null }
                throw mapFailure(code, retryAfter, body)
            }
            // headerFields keys the status line under a *null* key — drop it and
            // lowercase the real header names.
            val headers = conn.headerFields.orEmpty().entries
                .mapNotNull { (k, v) -> k?.let { it.lowercase() to v.joinToString(", ") } }
                .toMap()
            // We hand out a live stream over the socket, so we must NOT
            // disconnect() here — that would close the socket under a reader.
            // Consumers close the stream explicitly; Connection: close prevents pooling.
            return HttpResponse(code, headers) { conn.inputStream }
        } catch (e: IOException) {
            // Error paths own the socket until released; disconnect so a
            // timed-out or failed request cannot leak a live connection.
            connection?.disconnect()
            throw ProviderException.Network(
                "Network request failed: ${e.message ?: e.javaClass.simpleName}",
                e,
            )
        } catch (e: ProviderException) {
            // Mapped non-2xx failures too: the success path deliberately
            // keeps the connection (live body stream), failure paths do not.
            connection?.disconnect()
            throw e
        } finally {
            // Request-byte key material lives only as long as this call.
            bodyBytes?.fill(0)
        }
    }

    /** Single place where an HTTP failure status becomes a typed [ProviderException]. */
    private fun mapFailure(statusCode: Int, retryAfterSeconds: Long?, errorBody: String?): ProviderException {
        val snippet = errorBody?.take(ERROR_SNIPPET_CHARS)?.trim()
        val detail = if (snippet.isNullOrEmpty()) "" else ": $snippet"
        return when {
            statusCode == 401 || statusCode == 403 ->
                ProviderException.Auth("Provider rejected credentials (HTTP $statusCode)$detail.")
            statusCode == 429 ->
                ProviderException.RateLimited(
                    retryAfterSeconds,
                    "Provider rate limit hit (HTTP 429${retryIfPresent(retryAfterSeconds)})$detail.",
                )
            statusCode == 400 || statusCode == 422 ->
                ProviderException.InvalidRequest(
                    statusCode,
                    "Provider rejected the request as invalid (HTTP $statusCode)$detail.",
                )
            statusCode in 400..499 ->
                ProviderException.Api(statusCode, "Provider returned HTTP $statusCode$detail.")
            else ->
                ProviderException.Api(statusCode, "Provider server error (HTTP $statusCode)$detail.")
        }
    }

    private fun retryIfPresent(retryAfterSeconds: Long?): String =
        if (retryAfterSeconds != null) ", Retry-After=${retryAfterSeconds}s" else ""

    /** Reads at most [maxBytes] of [input] (used for error bodies only). */
    private fun readCapped(input: InputStream, maxBytes: Int): String =
        input.use {
            val buf = ByteArray(maxBytes + 1)
            val n = it.read(buf, 0, buf.size)
            if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
        }

    private companion object {
        const val ERROR_SNIPPET_BYTES = 16_384
        const val ERROR_SNIPPET_CHARS = 2_000
    }
}
