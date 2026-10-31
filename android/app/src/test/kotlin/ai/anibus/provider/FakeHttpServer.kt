package ai.anibus.provider

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Raw [ServerSocket]-based fake HTTP server for JVM tests. No dependencies;
 * the head is parsed BYTE BY BYTE until "\r\n\r\n" (no BufferedReader: it
 * could swallow request body bytes that [HttpUrlTransport] streams after
 * the head).
 *
 * Serves exactly one connection/request per [start] — behaves like a
 * single-shot server, so `Connection: close` is always sent. Real servers
 * outlive pooled connections; the transport always sends `Connection: close`
 * anyway, so the fake matches what the transport actually observes.
 *
 * Threading: one daemon serve thread; errors from it surface via
 * [serveError] (rethrown by [awaitRequest]).
 */
class FakeHttpServer : AutoCloseable {

    /** First response line, e.g. "HTTP/1.1 429 Too Many Requests". */
    var statusLine: String = "HTTP/1.1 200 OK"

    /** Scripted response headers.
     * Content-Length: <responseBody.size> and Connection: close are always
     * appended automatically. */
    var responseHeaders: Map<String, String> = mapOf("Content-Type" to "application/json")

    /** Scripted response body as RAW OCTETS (multibyte UTF-8 intentional). */
    var responseBody: ByteArray = """{"ok":true}""".toByteArray(Charsets.ISO_8859_1)

    /**
     * When false: accept + parse the request, then never answer — the
     * client must hit its own read timeout (read-timeout regression test).
     */
    var respond: Boolean = true

    private var serverSocket: ServerSocket? = null
    private var connection: Socket? = null
    private var serveThread: Thread? = null
    private val requestRecord = AtomicReference<RecordedRequest?>(null)
    private val requestSeen = CountDownLatch(1)
    private val clientClosed = CountDownLatch(1)

    @Volatile
    var serveError: Throwable? = null
        private set

    val port: Int
        get() = serverSocket?.localPort ?: error("FakeHttpServer not started")

    fun start() {
        check(serverSocket == null) { "FakeHttpServer already started" }
        val ss = ServerSocket(0)
        serverSocket = ss
        serveThread = Thread {
            try {
                ss.soTimeout = 5_000
                val socket = ss.accept()
                connection = socket
                socket.soTimeout = 5_000
                serveOne(socket)
            } catch (e: Throwable) {
                // Timed-out accepts and teardown exceptions land here too;
                // real serve failures surface via awaitRequest().
                serveError = e
            }
        }.apply {
            isDaemon = true
            name = "FakeHttpServer-serve"
            start()
        }
    }

    /** Base URL for pointing [HttpRequest] at this fake. */
    fun url(path: String = "/"): String = "http://127.0.0.1:$port$path"

    /** The recorded request, or null if it never arrived within the window. */
    fun awaitRequest(timeoutMillis: Long = 5_000): RecordedRequest? {
        requestSeen.await(timeoutMillis, TimeUnit.MILLISECONDS)
        serveError?.let { throw IllegalStateException("Fake HTTP server serve thread failed.", it) }
        return requestRecord.get()
    }

    /** True when the client closed/tore down the connection in time (EOF or socket exception). */
    fun awaitClientClosed(timeoutMillis: Long = 5_000): Boolean =
        clientClosed.await(timeoutMillis, TimeUnit.MILLISECONDS)

    override fun close() {
        runCatching { serverSocket?.close() }
        runCatching { connection?.close() }
        serveThread?.join(5_000)
    }

    private fun serveOne(socket: Socket) {
        val input = socket.getInputStream()
        val output = socket.getOutputStream()

        // ---- request head, byte by byte (ISO-8859-1 chars == bytes for ASCII heads)
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0) return
            head.append(b.toChar())
        }
        val headText = head.toString()
        val headEnd = headText.indexOf("\r\n\r\n")
        val headLines = headText.substring(0, headEnd).split("\r\n")
        val requestLine = headLines.first()
        val headers = headLines.drop(1)
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) {
                    null
                } else {
                    line.substring(0, idx).trim().lowercase() to line.substring(idx + 1).trim()
                }
            }
            .toMap()

        // ---- exactly Content-Length body bytes, straight from the raw stream
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(contentLength)
        var read = 0
        while (read < contentLength) {
            val n = input.read(body, read, contentLength - read)
            if (n < 0) break
            read += n
        }
        requestRecord.set(RecordedRequest(requestLine, headers, body.copyOf(read)))
        requestSeen.countDown()

        // ---- scripted response (head in ISO-8859-1; body written as-is)
        if (respond) {
            val headBuilder = StringBuilder()
            headBuilder.append(statusLine).append("\r\n")
            for ((k, v) in responseHeaders) headBuilder.append(k).append(": ").append(v).append("\r\n")
            headBuilder.append("Content-Length: ").append(responseBody.size).append("\r\n")
            headBuilder.append("Connection: close\r\n\r\n")
            output.write(headBuilder.toString().toByteArray(Charsets.ISO_8859_1))
            output.write(responseBody)
            output.flush()
        }

        // ---- probe for client teardown: EOF (close) or an exception
        // ---- (disconnect/abort) both prove the connection was released.
        while (true) {
            try {
                if (input.read() == -1) {
                    clientClosed.countDown()
                    return
                }
            } catch (ignored: Exception) {
                clientClosed.countDown()
                return
            }
        }
    }
}

/** Everything a test needs to verify what [HttpUrlTransport] sent. */
data class RecordedRequest(
    val requestLine: String,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    val method: String get() = requestLine.substringBefore(' ')
    val path: String get() = requestLine.substringAfter(' ').substringBefore(' ')
}
