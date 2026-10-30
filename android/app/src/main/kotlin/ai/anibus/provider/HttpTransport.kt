package ai.anibus.provider

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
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
    /** Convenience for non-streaming reads; closes the stream. */
    fun readBodyText(maxBytes: Long = 8L * 1024 * 1024): String =
        openBody().use { input ->
            val reader = InputStreamReader(input, Charsets.UTF_8)
            val buf = StringBuilder()
            val chunk = CharArray(8192)
            var total = 0L
            while (true) {
                val n = reader.read(chunk)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw ProviderException.BadResponse("Response body exceeds $maxBytes bytes.")
                }
                buf.append(chunk, 0, n)
            }
            buf.toString()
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
        lateinit var connection: HttpURLConnection
        try {
            connection = (URL(request.url).openConnection() as HttpURLConnection).apply {
                requestMethod = request.method
                connectTimeout = request.connectTimeoutMs
                readTimeout = request.readTimeoutMs
                request.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                request.body?.let {
                    doOutput = true
                    setFixedLengthStreamingMode(it.toByteArray(Charsets.UTF_8).size)
                }
                setRequestProperty("Connection", "close")
                setRequestProperty("Accept-Encoding", "identity")
            }

            val code = connection.responseCode
            if (code !in 200..299) {
                // The full error taxonomy maps exactly HERE (once). Adapters
                // never re-inspect status codes; they only enrich messages.
                val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                val body: String? = try { connection.errorStream?.let { readCapped(it, ERROR_SNIPPET_BYTES) } } catch (_: IOException) { null }
                throw mapFailure(code, retryAfter, body)
            }
            val headers = connection.headerFields.orEmpty().entries
                .associate { (k, v) -> k.lowercase() to v.joinToString(", ") }
            // We hand out a live stream over the socket, so we must NOT
            // disconnect() here — that would close the socket under a reader.
            // Consumers close the stream explicitly; Connection: close prevents pooling.
            return HttpResponse(code, headers) { connection.inputStream }
        } catch (e: IOException) {
            throw ProviderException.Network(
                "Network request failed: ${e.message ?: e.javaClass.simpleName}",
                e,
            )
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
