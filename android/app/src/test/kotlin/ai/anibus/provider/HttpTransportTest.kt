package ai.anibus.provider

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.SocketTimeoutException
import kotlin.use

/**
 * JVM regression tests for [HttpUrlTransport] against a scripted raw-socket
 * fake ([FakeHttpServer]). Covers: correct UTF-8 body transmission based on
 * the byte-count Content-Length, header forwarding + transport overrides,
 * empty body, GET, the full error taxonomy mapping, byte-counted
 * [HttpResponse.readBodyText] limits, and the client teardown discipline.
 */
class HttpTransportTest {

    private val transport = HttpUrlTransport()

    /** Runs [request]; when no [ProviderException] surfaces, the test fails. */
    private suspend fun expectFailure(request: HttpRequest, server: FakeHttpServer): ProviderException =
        try {
            transport.execute(request).readBodyText()
            fail("Expected a ProviderException but the request succeeded.")
            error("unreachable")
        } catch (e: ProviderException) {
            e
        }

    /** Starts the fake with the given script and runs [block] while it is alive. */
    private inline fun <T> scriptServer(
        statusLine: String = "HTTP/1.1 200 OK",
        responseHeaders: Map<String, String> = mapOf("Content-Type" to "application/json"),
        body: String = """{"ok":true}""",
        respond: Boolean = true,
        block: (FakeHttpServer) -> T,
    ): T = FakeHttpServer().also {
        it.statusLine = statusLine
        it.responseHeaders = responseHeaders
        it.responseBody = body.toByteArray(Charsets.UTF_8)
        it.respond = respond
        it.start()
    }.use { server -> block(server) }

    // ---------------------------------------------------- happy path

    @Test
    fun `post sends exact UTF-8 bytes and declares byte-based content length`() = runBlocking {
        scriptServer { server ->
            val request = HttpRequest(
                url = server.url("/v1/chat"),
                headers = mapOf("Content-Type" to "application/json"),
                body = "café🚀", // 2 + 2 + 1 + 4 = 9 bytes in UTF-8
            )
            val response = transport.execute(request)
            assertEquals(200, response.statusCode)
            assertEquals("""{"ok":true}""", response.readBodyText())

            val recorded = server.awaitRequest() ?: throw AssertionError("request not recorded")
            assertEquals("POST", recorded.method)
            assertArrayEquals("café🚀".toByteArray(Charsets.UTF_8), recorded.body)
            assertEquals("9", recorded.headers["content-length"])
            assertTrue(server.awaitClientClosed())
        }
    }

    @Test
    fun `headers are forwarded and transport overrides connection and encoding`() = runBlocking {
        scriptServer { server ->
            val request = HttpRequest(
                url = server.url("/v1/chat"),
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "Authorization" to "Bearer test-token",
                    "X-Test" to "t1",
                ),
                body = "{}",
            )
            transport.execute(request).also { response ->
                // The transport hands back a live stream without disconnecting;
                // the body must be consumed (readBodyText closes the stream)
                // before the socket can close.
                assertEquals("""{"ok":true}""", response.readBodyText())
            }
            val recorded = server.awaitRequest() ?: throw AssertionError("request not recorded")
            assertEquals("t1", recorded.headers["x-test"])
            assertEquals("Bearer test-token", recorded.headers["authorization"])
            // Transport-level overrides must always win:
            assertEquals("close", recorded.headers["connection"])
            assertEquals("identity", recorded.headers["accept-encoding"])
            assertTrue(server.awaitClientClosed())
        }
    }

    @Test
    fun `empty-bodied post is a POST with content-length 0`() = runBlocking {
        scriptServer { server ->
            val request = HttpRequest(
                url = server.url("/v1/chat"),
                body = "",
            )
            transport.execute(request)
            val recorded = server.awaitRequest() ?: throw AssertionError("request not recorded")
            assertEquals("POST", recorded.method)
            assertArrayEquals(ByteArray(0), recorded.body)
            assertEquals("0", recorded.headers["content-length"])
        }
    }

    @Test
    fun `get without body sends GET and no content-length`() = runBlocking {
        scriptServer { server ->
            val request = HttpRequest(
                url = server.url("/v1/models"),
                method = "GET",
            )
            transport.execute(request)
            val recorded = server.awaitRequest() ?: throw AssertionError("request not recorded")
            assertEquals("GET", recorded.method)
            assertNull(recorded.headers["content-length"])
        }
    }

    // ---------------------------------------------------- error taxonomy

    @Test
    fun `http 400 maps to InvalidRequest with error-body snippet`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 400 Bad Request",
            body = """{"error":"bad_schema: field 'model' missing"}""",
        ) { server ->
            val request = HttpRequest(url = server.url("/v1/chat"), body = "{}")
            val e = expectFailure(request, server)
            assertTrue("Unexpected error type: $e", e is ProviderException.InvalidRequest)
            assertEquals(400, (e as ProviderException.InvalidRequest).statusCode)
            assertTrue(e.message.orEmpty().contains("bad_schema"))
            assertTrue(server.awaitClientClosed())
        }
    }

    @Test
    fun `http 429 maps to RateLimited with Retry-After`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 429 Too Many Requests",
            responseHeaders = mapOf("Content-Type" to "application/json", "Retry-After" to "30"),
            body = """{"error":"rate limited"}""",
        ) { server ->
            val request = HttpRequest(url = server.url("/v1/chat"), body = "{}")
            val e = expectFailure(request, server)
            assertTrue("Unexpected error type: $e", e is ProviderException.RateLimited)
            assertEquals(30L, (e as ProviderException.RateLimited).retryAfterSeconds)
            assertTrue(server.awaitClientClosed())
        }
    }

    @Test
    fun `http 401 maps to Auth`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 401 Unauthorized",
            body = """{"error":"invalid key"}""",
        ) { server ->
            val request = HttpRequest(url = server.url("/v1/chat"), body = "{}")
            val e = expectFailure(request, server)
            assertTrue("Unexpected error type: $e", e is ProviderException.Auth)
            assertTrue(server.awaitClientClosed())
        }
    }

    // ---------------------------------------------------- readBodyText limits

    @Test
    fun `oversized body is rejected by BYTE count not char count`() = runBlocking {
        // "🚀🚀🚀🚀" is 4 chars but 16 UTF-8 bytes; an 8-byte limit must reject it.
        scriptServer(body = "🚀🚀🚀🚀") { server ->
            val request = HttpRequest(url = server.url("/v1/chat"), body = "{}")
            val response = transport.execute(request)
            assertEquals(200, response.statusCode)
            try {
                response.readBodyText(maxBytes = 8L)
                fail("Expected BadResponse for an oversized multibyte body.")
            } catch (_: ProviderException.BadResponse) {
                // Expected: the byte counter fired before the full 16 bytes were read.
            }
            assertTrue(server.awaitClientClosed())
        }
    }

    @Test
    fun `body within the byte limit is returned in full`() = runBlocking {
        scriptServer(body = "🚀🚀🚀🚀") { server ->
            val request = HttpRequest(url = server.url("/v1/chat"), body = "{}")
            val response = transport.execute(request)
            assertEquals("🚀🚀🚀🚀", response.readBodyText(maxBytes = 16L))
            assertTrue(server.awaitClientClosed())
        }
    }

    // ---------------------------------------------------- timeouts

    @Test
    fun `read timeout surfaces as Network failure caused by SocketTimeout`() = runBlocking {
        scriptServer(respond = false) { server ->
            val request = HttpRequest(
                url = server.url("/v1/chat"),
                body = "{}",
                connectTimeoutMs = 1_000,
                readTimeoutMs = 300,
            )
            val e = expectFailure(request, server)
            assertTrue("Unexpected error type: $e", e is ProviderException.Network)
            assertTrue(
                "Expected a SocketTimeoutException cause, got: ${e.cause}",
                e.cause is SocketTimeoutException,
            )
            assertTrue(server.awaitClientClosed())
        }
    }
}
