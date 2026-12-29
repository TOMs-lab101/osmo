package ai.osmo.provider

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.nio.charset.StandardCharsets

/**
 * Regression coverage for the Anthropic Messages wire contract:
 * `x-api-key` + `anthropic-version` auth, required `max_tokens`, top-level
 * `system` aggregation, strict role alternation (TOOL messages grouped into
 * ONE user `tool_result` message), SSE `data:` frames discriminated by
 * `type`, `input_json_delta` argument assembly, and `message_stop` as the
 * end signal (no `[DONE]`).
 */
class AnthropicProviderTest {

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private fun baseRequest(
        model: String = "claude-3-haiku",
        messages: List<ConversationMessage> = listOf(userMessage("Hello")),
        tools: List<ToolDefinition> = emptyList(),
        maxOutputTokens: Int? = null,
    ): ProviderRequest =
        ProviderRequest(
            requestId = RequestId("req-1"),
            conversationId = ConversationId("conv-1"),
            turnId = TurnId("turn-1"),
            messages = messages,
            options = ChatOptions(
                model = ModelIdentity(ProviderId("anthropic"), ModelId(model)),
                maxOutputTokens = maxOutputTokens,
            ),
            tools = tools,
        )

    private fun userMessage(text: String): ConversationMessage =
        ConversationMessage(
            id = MessageId("m-user"),
            conversationId = ConversationId("conv-1"),
            turnId = TurnId("turn-1"),
            role = MessageRole.USER,
            content = listOf(MessageContent.Text(text)),
            createdAtEpochMillis = System.currentTimeMillis(),
        )

    private val weatherTool: ToolDefinition =
        ToolDefinition(
            name = "get_weather",
            description = "Get the weather for a city",
            arguments = JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf("city" to JsonSchema(JsonType.STRING)),
                required = setOf("city"),
            ),
        )

    /** Provider pointed at [server], with a credential saved. */
    private fun provider(server: FakeHttpServer, apiBaseUrl: String? = null): AnthropicProvider =
        AnthropicProvider(
            transport = HttpUrlTransport(),
            credentials = InMemoryCredentialStore().also { it.save("anthropic", "sk-ant-test".toCharArray()) },
            apiBaseUrl = apiBaseUrl ?: server.url("/v1beta"),
            providerId = "anthropic",
            displayName = "Anthropic",
        )

    /** Provider with no credential saved (for NotConfigured / no-auth tests). */
    private fun unconfiguredProvider(apiBaseUrl: String): AnthropicProvider =
        AnthropicProvider(
            transport = HttpUrlTransport(),
            credentials = InMemoryCredentialStore(),
            apiBaseUrl = apiBaseUrl,
            providerId = "anthropic",
            displayName = "Anthropic",
        )

    /** Redeclared inline scripted fake server (private to this test file). */
    private inline fun <T> scriptServer(
        statusLine: String = "HTTP/1.1 200 OK",
        responseHeaders: Map<String, String> = mapOf("Content-Type" to "application/json"),
        body: String = """{"id":"msg_1","type":"message","role":"assistant","content":[{"type":"text","text":"Hello back"}],"model":"claude-3-haiku","stop_reason":"end_turn","usage":{"input_tokens":10,"output_tokens":5}}""",
        respond: Boolean = true,
        block: (FakeHttpServer) -> T,
    ): T = FakeHttpServer().also {
        it.statusLine = statusLine
        it.responseHeaders = responseHeaders
        it.responseBody = body.toByteArray(StandardCharsets.UTF_8)
        it.respond = respond
        it.start()
    }.use { server -> block(server) }

    private fun recordedBody(server: FakeHttpServer): String =
        String(server.awaitRequest()!!.body, StandardCharsets.UTF_8)

    private fun recordedRequest(server: FakeHttpServer): RecordedRequest = server.awaitRequest()!!

    // ------------------------------------------------------------------
    // expectFailure helper
    // ------------------------------------------------------------------

    private suspend fun expectProviderException(block: suspend () -> Unit): ProviderException =
        try {
            block()
            throw AssertionError("expected ProviderException")
        } catch (e: ProviderException) {
            e
        } catch (e: Throwable) {
            throw AssertionError("expected ProviderException but got ${e.javaClass.name}: ${e.message ?: ""}", e)
        }

    // ------------------------------------------------------------------
    // complete() — happy path
    // ------------------------------------------------------------------

    @Test
    fun `complete returns content usage and finish reason`() = runBlocking {
        scriptServer { server ->
            val resp = provider(server).complete(baseRequest(maxOutputTokens = 100))

            assertEquals(RequestId("req-1"), resp.requestId)
            assertEquals(MessageRole.ASSISTANT, resp.message.role)
            assertEquals("assistant-req-1", resp.message.id.value)
            assertEquals(listOf(MessageContent.Text("Hello back")), resp.message.content)
            assertTrue(resp.message.toolCalls.isEmpty())
            assertEquals(FinishReason.STOP, resp.finishReason)
            assertEquals(TokenUsage(10, 5, null), resp.usage)

            // request verification
            val req = recordedRequest(server)
            assertEquals("POST", req.method)
            assertEquals("/v1beta/messages", req.path)
            assertEquals("sk-ant-test", req.headers["x-api-key"])
            assertEquals("2023-06-01", req.headers["anthropic-version"])
            assertEquals("application/json", req.headers["content-type"])
            assertNull(req.headers["x-request-id"]) // Anthropic does not echo a request id
            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertEquals(JsonValue.StringValue("claude-3-haiku"), body.fields["model"])
            assertEquals(JsonValue.NumberValue(BigDecimal("100")), body.fields["max_tokens"])
            assertNull(body.fields["stream"])
        }
    }

    @Test
    fun `complete uses default max_tokens 1024 when unset`() = runBlocking {
        scriptServer { server ->
            provider(server).complete(baseRequest())
            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertEquals(JsonValue.NumberValue(BigDecimal("1024")), body.fields["max_tokens"])
        }
    }

    @Test
    fun `complete maps finish reasons`() = runBlocking {
        val cases = mapOf(
            "end_turn" to FinishReason.STOP,
            "stop_sequence" to FinishReason.STOP,
            "tool_use" to FinishReason.TOOL_CALLS,
            "max_tokens" to FinishReason.LENGTH,
            "refusal" to FinishReason.CONTENT_FILTER,
            "completion" to FinishReason.UNKNOWN,
        )
        for ((raw, expected) in cases) {
            scriptServer(body = """{"content":[{"type":"text","text":"x"}],"stop_reason":"$raw"}""") { server ->
                assertEquals(expected, provider(server).complete(baseRequest()).finishReason)
            }
        }

        // missing stop_reason -> UNKNOWN
        scriptServer(body = """{"content":[{"type":"text","text":"x"}]}""") { server ->
            assertEquals(FinishReason.UNKNOWN, provider(server).complete(baseRequest()).finishReason)
        }
    }

    @Test
    fun `complete builds tool calls in assistant message`() = runBlocking {
        scriptServer(body = """
            |{"content":[
            | {"type":"tool_use","id":"call_1","name":"get_weather","input":{"city":"Seattle"}}
            |],"stop_reason":"tool_use","usage":{"input_tokens":7,"output_tokens":3}}
        """.trimMargin().replace("\n", "")) { server ->
            val resp = provider(server).complete(baseRequest(tools = listOf(weatherTool)))

            assertEquals(FinishReason.TOOL_CALLS, resp.finishReason)
            assertTrue(resp.message.content.isEmpty()) // tool calls present -> empty content
            val calls = resp.message.toolCalls
            assertEquals(1, calls.size)
            assertEquals(ToolCallId("call_1"), calls[0].id)
            assertEquals("get_weather", calls[0].name)
            assertEquals(JsonValue.ObjectValue(mapOf("city" to JsonValue.StringValue("Seattle"))), calls[0].arguments)
        }
    }

    // ------------------------------------------------------------------
    // complete() — wire shape failures
    // ------------------------------------------------------------------

    @Test
    fun `complete rejects malformed JSON`() = runBlocking {
        scriptServer(body = "{not valid json") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").startsWith("Malformed JSON in completion response:"))
        }
    }

    @Test
    fun `complete empty content array yields empty text`() = runBlocking {
        scriptServer(body = """{"content":[],"stop_reason":"end_turn"}""") { server ->
            val resp = provider(server).complete(baseRequest())
            assertEquals(listOf(MessageContent.Text("")), resp.message.content)
            assertTrue(resp.message.toolCalls.isEmpty())
            assertEquals(FinishReason.STOP, resp.finishReason)
        }
    }

    @Test
    fun `complete content block not an object`() = runBlocking {
        scriptServer(body = """{"content":["not an object"]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider content block #0 is not an object.", ex.message)
        }
    }

    @Test
    fun `complete tool_use missing id`() = runBlocking {
        scriptServer(body = """{"content":[{"type":"tool_use","name":"get_weather","input":{}}],"stop_reason":"tool_use"}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest(tools = listOf(weatherTool))) }
            assertEquals("Non-streaming tool call #0 has no tool_use id.", ex.message)
        }
    }

    @Test
    fun `complete tool_use missing function name`() = runBlocking {
        scriptServer(body = """{"content":[{"type":"tool_use","id":"call_1","input":{}}],"stop_reason":"tool_use"}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest(tools = listOf(weatherTool))) }
            assertEquals("Non-streaming tool call #0 has no function name.", ex.message)
        }
    }

    @Test
    fun `complete rejects negative token counts`() = runBlocking {
        scriptServer(body = """{"content":[{"type":"text","text":"x"}],"stop_reason":"end_turn","usage":{"input_tokens":-1}}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider usage contains negative token counts.", ex.message)
        }
    }

    @Test
    fun `complete rejects cached tokens greater than input`() = runBlocking {
        scriptServer(body = """{"content":[{"type":"text","text":"x"}],"stop_reason":"end_turn","usage":{"input_tokens":5,"cache_read_input_tokens":10}}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider usage reports cached tokens (10) greater than input tokens (5).", ex.message)
        }
    }

    @Test
    fun `complete all-null usage returns null`() = runBlocking {
        scriptServer(body = """{"content":[{"type":"text","text":"x"}],"stop_reason":"end_turn"}""") { server ->
            assertNull(provider(server).complete(baseRequest()).usage)
        }
    }

    // ------------------------------------------------------------------
    // complete() — HTTP error taxonomy (mapped once by the transport)
    // ------------------------------------------------------------------

    @Test
    fun `complete 401 becomes Auth`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 401 Unauthorized",
            body = """{"error":{"type":"authentication_error","message":"Invalid API key"}}""",
        ) { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            val auth = ex as? ProviderException.Auth
                ?: throw AssertionError("expected Auth but got ${ex.javaClass.name}")
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("401"))
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("Provider rejected credentials"))
        }
    }

    @Test
    fun `complete 429 becomes RateLimited with retry after`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 429 Too Many Requests",
            responseHeaders = mapOf("Retry-After" to "8", "Content-Type" to "application/json"),
            body = """{"error":{"type":"rate_limit_error","message":"rate limited"}}""",
        ) { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            val rateLimited = ex as? ProviderException.RateLimited
                ?: throw AssertionError("expected RateLimited but got ${ex.javaClass.name}")
            assertEquals(8L, rateLimited.retryAfterSeconds)
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("429"))
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("Retry-After=8s"))
        }
    }

    @Test
    fun `complete 400 becomes InvalidRequest`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 400 Bad Request",
            body = """{"error":{"type":"invalid_request_error","message":"bad request"}}""",
        ) { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            val invalid = ex as? ProviderException.InvalidRequest
                ?: throw AssertionError("expected InvalidRequest but got ${ex.javaClass.name}")
            assertEquals(400, invalid.statusCode)
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("400"))
        }
    }

    @Test
    fun `complete 500 becomes server error Api`() = runBlocking {
        scriptServer(statusLine = "HTTP/1.1 500 Internal Server Error", body = """{"error":{"type":"api_error"}}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            val api = ex as? ProviderException.Api
                ?: throw AssertionError("expected Api but got ${ex.javaClass.name}")
            assertEquals(500, api.statusCode)
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("Provider server error (HTTP 500)"))
        }
    }

    // ------------------------------------------------------------------
    // complete() — credentials
    // ------------------------------------------------------------------

    @Test
    fun `complete without credential throws NotConfigured unenriched`() = runBlocking {
        val provider = unconfiguredProvider("http://127.0.0.1:9/v1beta")
        val ex = expectProviderException { provider.complete(baseRequest()) }
        assertSame(ProviderException.NotConfigured, ex)
    }

    // ------------------------------------------------------------------
    // stream() — happy path content
    // ------------------------------------------------------------------

    @Test
    fun `stream emits Started content deltas then Completed on message_stop`() = runBlocking {
        scriptServer(body = anthropicSse(
            """{"type":"message_start","message":{"usage":{"input_tokens":3,"output_tokens":2}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hello"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":" world"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":5}}""",
            """{"type":"message_stop"}""",
        )) { server ->
            val events = provider(server).stream(baseRequest()).toList()

            assertEquals(1, events.filterIsInstance<ProviderStreamEvent.Started>().size)
            val deltas = events.filterIsInstance<ProviderStreamEvent.ContentDelta>()
            assertEquals(listOf("Hello", " world"), deltas.map { (it.delta as MessageContent.Text).text })
            val usageEvents = events.filterIsInstance<ProviderStreamEvent.UsageReported>()
            assertEquals(2, usageEvents.size)
            assertEquals(TokenUsage(3, 2, null), usageEvents[0].usage)
            assertEquals(TokenUsage(3, 5, null), usageEvents[1].usage)
            val completed = events.filterIsInstance<ProviderStreamEvent.Completed>().singleOrNull()
                ?: throw AssertionError("expected Completed event")
            assertEquals(FinishReason.STOP, completed.response.finishReason)
            assertEquals(listOf(MessageContent.Text("")), completed.response.message.content) // no tool calls
        }
    }

    // ------------------------------------------------------------------
    // stream() — tool call assembly across fragments
    // ------------------------------------------------------------------

    @Test
    fun `stream assembles tool calls across fragments and shares instances`() = runBlocking {
        scriptServer(body = anthropicSse(
            """{"type":"message_start","message":{"usage":{"input_tokens":4,"output_tokens":0}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"c1","name":"get_weather"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"city\":\"Sea"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"ttle\"}"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"tool_use"}}""",
            """{"type":"message_stop"}""",
        )) { server ->
            val events = provider(server).stream(baseRequest()).toList()

            val started = events.filterIsInstance<ProviderStreamEvent.Started>()
            assertEquals(1, started.size)
            assertEquals(RequestId("req-1"), started[0].requestId)

            val deltas = events.filterIsInstance<ProviderStreamEvent.ToolCallDelta>()
            assertEquals(2, deltas.size)
            assertEquals(ToolCallId("c1"), deltas[0].toolCallId)
            assertEquals("get_weather", deltas[0].name)
            assertEquals("{\"city\":\"Sea", deltas[0].argumentsFragment)
            assertEquals("ttle\"}", deltas[1].argumentsFragment)

            val ready = events.filterIsInstance<ProviderStreamEvent.ToolCallReady>()
            assertEquals(1, ready.size)
            assertEquals(ToolCallId("c1"), ready[0].call.id)
            assertEquals("get_weather", ready[0].call.name)
            assertEquals(JsonValue.ObjectValue(mapOf("city" to JsonValue.StringValue("Seattle"))), ready[0].call.arguments)

            val completed = events.filterIsInstance<ProviderStreamEvent.Completed>().singleOrNull()
                ?: throw AssertionError("expected Completed event")
            assertEquals(FinishReason.TOOL_CALLS, completed.response.finishReason)
            val completedCalls = completed.response.message.toolCalls
            assertEquals(1, completedCalls.size)
            assertTrue(ready.indices.all { i -> ready[i].call === completedCalls[i] })
        }
    }

    // ------------------------------------------------------------------
    // stream() — failures
    // ------------------------------------------------------------------

    @Test
    fun `stream without message_stop fails`() = runBlocking {
        scriptServer(body = anthropicSse(
            """{"type":"content_block_start","index":0,"content_block":{"type":"text"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hello"}}""",
        )) { server ->
            val ex = expectProviderException { provider(server).stream(baseRequest()).toList() }
            assertTrue("unexpected: ${ex.message}", ex is ProviderException.BadResponse)
            assertEquals("Provider stream ended without message_stop.", ex.message)
        }
    }

    @Test
    fun `stream reports usage`() = runBlocking {
        scriptServer(body = anthropicSse(
            """{"type":"message_start","message":{"usage":{"input_tokens":3,"output_tokens":2}}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hi"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":5}}""",
            """{"type":"message_stop"}""",
        )) { server ->
            val events = provider(server).stream(baseRequest()).toList()
            val usageEvents = events.filterIsInstance<ProviderStreamEvent.UsageReported>()
            assertEquals(2, usageEvents.size)
            assertEquals(TokenUsage(3, 2, null), usageEvents[0].usage)
            assertEquals(TokenUsage(3, 5, null), usageEvents[1].usage)
        }
    }

    @Test
    fun `stream request body sets stream true and max_tokens`() = runBlocking {
        scriptServer(body = anthropicSse(
            """{"type":"content_block_start","index":0,"content_block":{"type":"text"}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"x"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"}}""",
            """{"type":"message_stop"}""",
        )) { server ->
            provider(server).stream(baseRequest(maxOutputTokens = 250)).toList()
            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertEquals(JsonValue.BooleanValue(true), body.fields["stream"])
            assertEquals(JsonValue.NumberValue(BigDecimal("250")), body.fields["max_tokens"])
        }
    }

    @Test
    fun `stream without credential throws NotConfigured`() = runBlocking {
        val provider = unconfiguredProvider("http://127.0.0.1:9/v1beta")
        val ex = expectProviderException { provider.stream(baseRequest()).toList() }
        assertSame(ProviderException.NotConfigured, ex)
    }

    // ------------------------------------------------------------------
    // listModels()
    // ------------------------------------------------------------------

    @Test
    fun `listModels returns deduped sorted models skipping blank and missing ids`() = runBlocking {
        scriptServer(body = """{"data":[{"id":"claude-3-haiku"},{"id":"claude-3-opus"},{"id":"claude-3-haiku"},{"id":""},{"id":null},{}]}""") { server ->
            val models = provider(server).listModels()
            assertEquals(listOf("claude-3-haiku", "claude-3-opus"), models.map { it.identity.modelId.value })
            assertTrue(models.all { it.identity.providerId.value == "anthropic" })
            assertTrue(models.all { it.contextTokens == null })
        }
    }

    @Test
    fun `listModels works without a credential and sends no authorization header`() = runBlocking {
        scriptServer(body = """{"data":[{"id":"claude-3-haiku"}]}""") { server ->
            val provider = unconfiguredProvider(server.url("/v1beta"))
            val models = provider.listModels()
            assertEquals(listOf("claude-3-haiku"), models.map { it.identity.modelId.value })

            val req = recordedRequest(server)
            assertNull(req.headers["x-api-key"])
            assertEquals("GET", req.method)
            assertEquals("/v1beta/models", req.path)
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private fun anthropicSse(vararg chunks: String): String =
        chunks.joinToString("\n") { "data: $it" } + "\n"

    private fun streamRequest(): ProviderRequest =
        baseRequest(model = "claude-3-haiku", messages = listOf(userMessage("stream hello")))

    private fun assertNotNull(value: Any?) {
        if (value == null) fail("expected non-null value")
    }
}
