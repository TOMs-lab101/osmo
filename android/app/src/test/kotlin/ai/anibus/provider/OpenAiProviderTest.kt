package ai.anibus.provider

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

class OpenAiProviderTest {

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private fun baseRequest(
        model: String = "gpt-4o",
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
                model = ModelIdentity(ProviderId("openai"), ModelId(model)),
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

    /** Builds a provider pointed at [server], with a credential saved. */
    private fun provider(server: FakeHttpServer, apiBaseUrl: String? = null): OpenAiProvider =
        OpenAiProvider(
            transport = HttpUrlTransport(),
            credentials = InMemoryCredentialStore().also { it.save("openai", "sk-test".toCharArray()) },
            apiBaseUrl = apiBaseUrl ?: server.url("/v1"),
        )

    /** Provider with no credential saved (for NotConfigured / no-auth tests). */
    private fun unconfiguredProvider(apiBaseUrl: String): OpenAiProvider =
        OpenAiProvider(
            transport = HttpUrlTransport(),
            credentials = InMemoryCredentialStore(),
            apiBaseUrl = apiBaseUrl,
        )

    /** Redeclared inline scripted fake server (private to this test file). */
    private inline fun <T> scriptServer(
        statusLine: String = "HTTP/1.1 200 OK",
        responseHeaders: Map<String, String> = mapOf("Content-Type" to "application/json"),
        body: String = """{"ok":true}""",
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
        scriptServer(body = """
            |{"id":"chatcmpl-1","object":"chat.completion","created":1,"model":"gpt-4o",
            |"choices":[{"index":0,"message":{"role":"assistant","content":"Hello back"},
            |"finish_reason":"stop"}],
            |"usage":{"prompt_tokens":10,"completion_tokens":5,"prompt_tokens_details":{"cached_tokens":2}}}
        """.trimMargin().replace("\n", "")) { server ->
            val resp = provider(server).complete(baseRequest(maxOutputTokens = 100))

            assertEquals(RequestId("req-1"), resp.requestId)
            assertEquals(MessageRole.ASSISTANT, resp.message.role)
            assertEquals("assistant-req-1", resp.message.id.value)
            assertEquals(listOf(MessageContent.Text("Hello back")), resp.message.content)
            assertTrue(resp.message.toolCalls.isEmpty())
            assertEquals(FinishReason.STOP, resp.finishReason)
            assertEquals(TokenUsage(10, 5, 2), resp.usage)

            // request verification
            val req = recordedRequest(server)
            assertEquals("POST", req.method)
            assertEquals("/v1/chat/completions", req.path)
            assertEquals("Bearer sk-test", req.headers["authorization"])
            assertEquals("application/json", req.headers["content-type"])
            assertEquals("req-1", req.headers["x-request-id"])
            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertEquals(JsonValue.StringValue("gpt-4o"), body.fields["model"])
            assertEquals(JsonValue.NumberValue(BigDecimal("100")), body.fields["max_tokens"])
            assertNull(body.fields["max_completion_tokens"])
            assertFalse(body.fields.containsKey("stream"))
            assertFalse(body.fields.containsKey("stream_options"))
        }
    }

    @Test
    fun `complete maps finish reasons`() = runBlocking {
        val cases = mapOf(
            "stop" to FinishReason.STOP,
            "tool_calls" to FinishReason.TOOL_CALLS,
            "function_call" to FinishReason.TOOL_CALLS,
            "length" to FinishReason.LENGTH,
            "content_filter" to FinishReason.CONTENT_FILTER,
            "weird_value" to FinishReason.UNKNOWN,
        )
        for ((raw, expected) in cases) {
            scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"x"},"finish_reason":"$raw"}]}""") { server ->
                assertEquals(expected, provider(server).complete(baseRequest()).finishReason)
            }
        }

        // missing finish_reason -> UNKNOWN
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"x"}}]}""") { server ->
            assertEquals(FinishReason.UNKNOWN, provider(server).complete(baseRequest()).finishReason)
        }
    }

    @Test
    fun `complete builds tool calls in assistant message`() = runBlocking {
        scriptServer(body = """
            |{"choices":[{"index":0,"message":{"role":"assistant","content":null,"tool_calls":[
            |{"id":"call_1","type":"function","function":{"name":"get_weather","arguments":"{\"city\":\"Seattle\"}"}}
            |]},"finish_reason":"tool_calls"}]}""".trimMargin().replace("\n", "")) { server ->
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
    fun `complete no choices`() = runBlocking {
        scriptServer(body = """{"choices":[]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider returned no choices.", ex.message)
        }
    }

    @Test
    fun `complete choice is not an object`() = runBlocking {
        scriptServer(body = """{"choices":["not an object"]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider choice is not an object.", ex.message)
        }
    }

    @Test
    fun `complete missing message object`() = runBlocking {
        scriptServer(body = """{"choices":[{}]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider choice is missing the message object.", ex.message)
        }
    }

    @Test
    fun `complete tool_calls not an array`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"hi","tool_calls":"not array"},"finish_reason":"stop"}]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider tool_calls field is not an array.", ex.message)
        }
    }

    @Test
    fun `complete tool call missing id`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"hi","tool_calls":[{"type":"function","function":{"name":"get_weather","arguments":"{}"}}]},"finish_reason":"stop"}]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Non-streaming tool call #0 has no id.", ex.message)
        }
    }

    @Test
    fun `complete tool call missing function name`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"hi","tool_calls":[{"id":"call_1","type":"function","function":{}}]},"finish_reason":"stop"}]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Non-streaming tool call #0 has no function name.", ex.message)
        }
    }

    @Test
    fun `complete bad tool call arguments`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"hi","tool_calls":[{"id":"call_1","type":"function","function":{"name":"get_weather","arguments":"{bad json"}}]},"finish_reason":"stop"}]}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").startsWith("Tool call #0 arguments are not a valid JSON object:"))
        }
    }

    @Test
    fun `complete rejects negative token counts`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"x"},"finish_reason":"stop"}],"usage":{"prompt_tokens":-1}}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider usage contains negative token counts.", ex.message)
        }
    }

    @Test
    fun `complete rejects cached tokens greater than prompt`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"x"},"finish_reason":"stop"}],"usage":{"prompt_tokens":5,"prompt_tokens_details":{"cached_tokens":10}}}""") { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertEquals("Provider usage reports cached tokens (10) greater than prompt tokens (5).", ex.message)
        }
    }

    @Test
    fun `complete all-null usage returns null`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"message":{"role":"assistant","content":"x"},"finish_reason":"stop"}]}""") { server ->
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
            body = """{"error":{"message":"Invalid API key"}}""",
        ) { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("401"))
            assertTrue("unexpected: ${ex.message}", ex is ProviderException.Auth)
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("Provider rejected credentials"))
        }
    }

    @Test
    fun `complete 429 becomes RateLimited with retry after`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 429 Too Many Requests",
            responseHeaders = mapOf("Retry-After" to "5", "Content-Type" to "application/json"),
            body = """{"error":{"message":"rate limited"}}""",
        ) { server ->
            val ex = expectProviderException { provider(server).complete(baseRequest()) }
            val rateLimited = ex as? ProviderException.RateLimited
                ?: throw AssertionError("expected RateLimited but got ${ex.javaClass.name}")
            assertEquals(5L, rateLimited.retryAfterSeconds)
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("429"))
            assertTrue("unexpected: ${ex.message}", (ex.message ?: "").contains("Retry-After=5s"))
        }
    }

    @Test
    fun `complete 400 becomes InvalidRequest`() = runBlocking {
        scriptServer(
            statusLine = "HTTP/1.1 400 Bad Request",
            body = """{"error":{"message":"bad request"}}""",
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
        scriptServer(statusLine = "HTTP/1.1 500 Internal Server Error", body = """{"error":{}}""") { server ->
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
        val provider = unconfiguredProvider("http://127.0.0.1:9/v1")
        val ex = expectProviderException { provider.complete(baseRequest()) }
        assertSame(ProviderException.NotConfigured, ex)
    }

    // ------------------------------------------------------------------
    // stream() — happy path content
    // ------------------------------------------------------------------

    @Test
    fun `stream emits Started content deltas then Completed`() = runBlocking {
        scriptServer(body = sse(
            """{"choices":[{"index":0,"delta":{"content":"Hello"},"finish_reason":null}]}""",
            """{"choices":[{"index":0,"delta":{"content":" world"},"finish_reason":"stop"}]}""",
        )) { server ->
            val events = provider(server).stream(baseRequest()).toList()

            assertEquals(1, events.filterIsInstance<ProviderStreamEvent.Started>().size)
            val deltas = events.filterIsInstance<ProviderStreamEvent.ContentDelta>()
            assertEquals(listOf("Hello", " world"), deltas.map { (it.delta as MessageContent.Text).text })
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
        scriptServer(body = sse(
            """{"choices":[{"index":0,"delta":{"tool_calls":[{"index":0,"id":"c1","function":{"name":"f","arguments":"{}"}}]},"finish_reason":"tool_calls"}]}""",
        )) { server ->
            val events = provider(server).stream(baseRequest()).toList()

            val started = events.filterIsInstance<ProviderStreamEvent.Started>()
            assertEquals(1, started.size)
            assertEquals(RequestId("req-1"), started[0].requestId)

            val deltas = events.filterIsInstance<ProviderStreamEvent.ToolCallDelta>()
            assertEquals(1, deltas.size)
            assertEquals(ToolCallId("c1"), deltas[0].toolCallId)
            assertEquals("f", deltas[0].name)
            assertEquals("{}", deltas[0].argumentsFragment)

            val ready = events.filterIsInstance<ProviderStreamEvent.ToolCallReady>()
            assertEquals(1, ready.size)
            assertEquals(ToolCallId("c1"), ready[0].call.id)
            assertEquals("f", ready[0].call.name)
            assertEquals(JsonValue.ObjectValue(emptyMap()), ready[0].call.arguments)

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
    fun `stream without finish_reason fails`() = runBlocking {
        scriptServer(body = """{"choices":[{"index":0,"delta":{"content":"Hello"}}]}""") { server ->
            val ex = expectProviderException { provider(server).stream(baseRequest()).toList() }
            assertTrue("unexpected: ${ex.message}", ex is ProviderException.BadResponse)
            assertEquals("Provider stream ended without finish_reason.", ex.message)
        }
    }

    @Test
    fun `stream reports usage`() = runBlocking {
        scriptServer(body = sse(
            """{"choices":[{"index":0,"delta":{"content":"Hi"}}],"usage":{"prompt_tokens":3,"completion_tokens":2}}""",
            """{"choices":[{"index":0,"delta":{"content":" there"},"finish_reason":"stop"}]}""",
        )) { server ->
            val events = provider(server).stream(baseRequest()).toList()
            val usageEvents = events.filterIsInstance<ProviderStreamEvent.UsageReported>()
            assertEquals(1, usageEvents.size)
            assertEquals(TokenUsage(3, 2, null), usageEvents[0].usage)
        }
    }

    @Test
    fun `stream request body sets stream true and omits stream_options`() = runBlocking {
        scriptServer(body = sse("""{"choices":[{"index":0,"delta":{"content":"x"},"finish_reason":"stop"}]}""")) { server ->
            provider(server).stream(baseRequest()).toList()
            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertEquals(JsonValue.BooleanValue(true), body.fields["stream"])
            assertFalse(body.fields.containsKey("stream_options"))
        }
    }

    @Test
    fun `stream without credential throws NotConfigured`() = runBlocking {
        val provider = unconfiguredProvider("http://127.0.0.1:9/v1")
        val ex = expectProviderException { provider.stream(baseRequest()).toList() }
        assertSame(ProviderException.NotConfigured, ex)
    }

    // ------------------------------------------------------------------
    // listModels()
    // ------------------------------------------------------------------

    @Test
    fun `listModels returns deduped sorted models skipping blank and missing ids`() = runBlocking {
        scriptServer(body = """{"data":[{"id":"gpt-4o"},{"id":"gpt-4o-mini"},{"id":"gpt-4o"},{"id":""},{"id":null},{}]}""") { server ->
            val models = provider(server).listModels()
            assertEquals(listOf("gpt-4o", "gpt-4o-mini"), models.map { it.identity.modelId.value })
            assertTrue(models.all { it.identity.providerId.value == "openai" })
            assertTrue(models.all { it.contextTokens == null })
        }
    }

    @Test
    fun `listModels works without a credential and sends no authorization header`() = runBlocking {
        scriptServer(body = """{"data":[{"id":"gpt-4o"}]}""") { server ->
            val provider = unconfiguredProvider(server.url("/v1"))
            val models = provider.listModels()
            assertEquals(listOf("gpt-4o"), models.map { it.identity.modelId.value })

            val req = recordedRequest(server)
            assertNull(req.headers["authorization"])
            assertEquals("GET", req.method)
            assertEquals("/v1/models", req.path)
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private fun sse(vararg chunks: String): String =
        chunks.joinToString("\n") { "data: $it" } + "\ndata: [DONE]\n"

    private fun streamRequest(): ProviderRequest =
        baseRequest(model = "gpt-4o", messages = listOf(userMessage("stream hello")))

    private fun assertNotNull(value: Any?) {
        if (value == null) fail("expected non-null value")
    }
}
