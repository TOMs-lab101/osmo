package ai.osmo.provider

import ai.osmo.provider.WireJson.arrayField
import ai.osmo.provider.WireJson.asObject
import ai.osmo.provider.WireJson.objectField
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

/**
 * Regression coverage for the Gemini native tool-calling wire contract:
 * `tools[].functionDeclarations[].parameters` must never contain the JSON-Schema
 * keyword `additionalProperties` (Gemini answers HTTP 400 "Unknown name
 * \"additionalProperties\" ..."), while names, descriptions, types, required lists
 * and nested argument structure stay intact.
 */
class GeminiProviderTest {

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private fun baseRequest(
        model: String = "gemini-2.0-flash",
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
                model = ModelIdentity(ProviderId("gemini"), ModelId(model)),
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

    private val volumeTool: ToolDefinition =
        ToolDefinition(
            name = "set_volume",
            description = "Set the device volume",
            arguments = JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf(
                    "volume" to JsonSchema(JsonType.INTEGER),
                    "device" to JsonSchema(
                        type = JsonType.OBJECT,
                        properties = mapOf("index" to JsonSchema(JsonType.INTEGER)),
                        required = setOf("index"),
                    ),
                ),
                required = setOf("volume", "device"),
            ),
        )

    private val arrayTool: ToolDefinition =
        ToolDefinition(
            name = "batch_set_volume",
            description = "Set volume for multiple devices",
            arguments = JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf(
                    "entries" to JsonSchema(
                        type = JsonType.ARRAY,
                        items = JsonSchema(
                            type = JsonType.OBJECT,
                            properties = mapOf(
                                "volume" to JsonSchema(JsonType.INTEGER),
                                "device" to JsonSchema(
                                    type = JsonType.OBJECT,
                                    properties = mapOf("index" to JsonSchema(JsonType.INTEGER)),
                                    required = setOf("index"),
                                ),
                            ),
                            required = setOf("volume", "device"),
                        ),
                    ),
                ),
                required = setOf("entries"),
            ),
        )

    private val helloResponseBody: String =
        """{"candidates":[{"content":{"parts":[{"text":"Hello back"}],"role":"model"},"finishReason":"STOP"}],
        "usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":5,"totalTokenCount":15}}"""

    /** Provider pointed at [server] with a saved Gemini credential. */
    private fun provider(server: FakeHttpServer): GeminiProvider =
        GeminiProvider(
            transport = HttpUrlTransport(),
            credentials = InMemoryCredentialStore().also { it.save("gemini", "gm-test".toCharArray()) },
            apiBaseUrl = server.url("/v1beta"),
            providerId = "gemini",
            displayName = "Gemini",
        )

    /** Redeclared inline scripted fake server (private to this test file). */
    private inline fun <T> scriptServer(
        body: String = helloResponseBody,
        block: (FakeHttpServer) -> T,
    ): T = FakeHttpServer().also {
        it.statusLine = "HTTP/1.1 200 OK"
        it.responseHeaders = mapOf("Content-Type" to "application/json")
        it.responseBody = body.toByteArray(StandardCharsets.UTF_8)
        it.respond = true
        it.start()
    }.use { server -> block(server) }

    private fun recordedBody(server: FakeHttpServer): String =
        String(server.awaitRequest()!!.body, StandardCharsets.UTF_8)

    // ------------------------------------------------------------------
    // complete() — hello with tools enabled (mocked Gemini response)
    // ------------------------------------------------------------------

    @Test
    fun `complete hello with tools enabled uses mocked response without tool schema failure`() = runBlocking {
        scriptServer { server ->
            val response =
                provider(server).complete(
                    baseRequest(
                        messages =
                            listOf(
                                ConversationMessage(
                                    id = MessageId("m-user"),
                                    conversationId = ConversationId("conv-1"),
                                    turnId = TurnId("turn-1"),
                                    role = MessageRole.USER,
                                    content = listOf(MessageContent.Text("hello")),
                                    createdAtEpochMillis = System.currentTimeMillis(),
                                ),
                            ),
                        tools = listOf(weatherTool),
                    ),
                )

            // Plain-text mocked answer -> ordinary chat path, no tool calls involved.
            assertEquals(listOf(MessageContent.Text("Hello back")), response.message.content)
            assertTrue(response.message.toolCalls.isEmpty())
            assertEquals(FinishReason.STOP, response.finishReason)
            assertEquals(TokenUsage(10, 5, null), response.usage)
        }
    }

    // ------------------------------------------------------------------
    // complete() — Gemini tool wire shape
    // ------------------------------------------------------------------

    @Test
    fun `complete sends function declarations without additionalProperties and preserves arguments`() = runBlocking {
        scriptServer { server ->
            val response =
                provider(server).complete(
                    baseRequest(tools = listOf(volumeTool)),
                )

            assertEquals(listOf(MessageContent.Text("Hello back")), response.message.content)

            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertFalse("Gemini request must not carry unsupported schema keys", containsKey(body, "additionalProperties"))

            val toolsValue = (body.fields["tools"] as JsonValue.ArrayValue).values
            assertEquals(1, toolsValue.size)
            val declarations = (toolsValue[0] as JsonValue.ObjectValue).arrayField("functionDeclarations")
            assertEquals(1, declarations.size)
            val declaration = declarations[0] as JsonValue.ObjectValue

            assertEquals(JsonValue.StringValue("set_volume"), declaration.fields["name"])
            assertEquals(JsonValue.StringValue("Set the device volume"), declaration.fields["description"])

            val parameters = (declaration.objectField("parameters") as JsonValue.ObjectValue).asObject()
            assertEquals(JsonValue.StringValue("object"), parameters.fields["type"])
            assertTrue("parameters must not carry additionalProperties", parameters.fields["additionalProperties"] == null)
            val properties = (parameters.fields["properties"] as JsonValue.ObjectValue).fields
            assertEquals(
                JsonValue.StringValue("integer"),
                (properties["volume"] as JsonValue.ObjectValue).fields["type"],
            )
            val device = properties["device"] as JsonValue.ObjectValue
            assertEquals(JsonValue.StringValue("object"), device.fields["type"])
            val deviceProperties = (device.fields["properties"] as JsonValue.ObjectValue).fields
            assertEquals(
                JsonValue.StringValue("integer"),
                (deviceProperties["index"] as JsonValue.ObjectValue).fields["type"],
            )
            assertEquals(
                JsonValue.ArrayValue(listOf(JsonValue.StringValue("volume"), JsonValue.StringValue("device"))),
                parameters.fields["required"],
            )
        }
    }

    @Test
    fun `complete sends multiple function declarations without unsupported schema keys`() = runBlocking {
        scriptServer { server ->
            provider(server).complete(baseRequest(tools = listOf(weatherTool, volumeTool)))

            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertFalse(containsKey(body, "additionalProperties"))

            val toolsValue = (body.fields["tools"] as JsonValue.ArrayValue).values
            val declarations = (toolsValue[0] as JsonValue.ObjectValue).arrayField("functionDeclarations")
            assertEquals(2, declarations.size)

            val weather = declarations[0] as JsonValue.ObjectValue
            val weatherParams = (weather.objectField("parameters") as JsonValue.ObjectValue).asObject()
            assertEquals(JsonValue.StringValue("get_weather"), weather.fields["name"])
            assertEquals(JsonValue.StringValue("Get the weather for a city"), weather.fields["description"])
            assertEquals(
                JsonValue.ArrayValue(listOf(JsonValue.StringValue("city"))),
                weatherParams.fields["required"],
            )
            assertEquals(
                JsonValue.StringValue("string"),
                ((weatherParams.fields["properties"] as JsonValue.ObjectValue).fields["city"] as JsonValue.ObjectValue)
                    .fields["type"],
            )

            val volume = declarations[1] as JsonValue.ObjectValue
            val volumeParams = (volume.objectField("parameters") as JsonValue.ObjectValue).asObject()
            val volumeProperties = (volumeParams.fields["properties"] as JsonValue.ObjectValue).fields
            val device = volumeProperties["device"] as JsonValue.ObjectValue
            val deviceProperties = (device.fields["properties"] as JsonValue.ObjectValue).fields
            assertEquals(
                JsonValue.StringValue("integer"),
                (deviceProperties["index"] as JsonValue.ObjectValue).fields["type"],
            )
            assertEquals(
                JsonValue.ArrayValue(listOf(JsonValue.StringValue("volume"), JsonValue.StringValue("device"))),
                volumeParams.fields["required"],
            )
        }
    }

    @Test
    fun `complete sends array-of-objects parameters without additionalProperties`() = runBlocking {
        scriptServer { server ->
            provider(server).complete(baseRequest(tools = listOf(arrayTool)))

            val body = WireJson.parse(recordedBody(server)) as JsonValue.ObjectValue
            assertFalse("Gemini request must not carry additionalProperties anywhere", containsKey(body, "additionalProperties"))

            val declarations = (body.fields["tools"] as JsonValue.ArrayValue).values[0] as JsonValue.ObjectValue
            val params = ((declarations.arrayField("functionDeclarations")[0]) as JsonValue.ObjectValue).objectField("parameters") as JsonValue.ObjectValue
            val entries = (params.fields["properties"] as JsonValue.ObjectValue).fields["entries"] as JsonValue.ObjectValue
            assertEquals(JsonValue.StringValue("array"), entries.fields["type"])
            val item = entries.fields["items"] as JsonValue.ObjectValue
            assertEquals(JsonValue.StringValue("object"), item.fields["type"])
            val itemProps = (item.fields["properties"] as JsonValue.ObjectValue).fields
            assertEquals(JsonValue.StringValue("integer"), (itemProps["volume"] as JsonValue.ObjectValue).fields["type"])
            val device = itemProps["device"] as JsonValue.ObjectValue
            assertEquals(JsonValue.StringValue("object"), device.fields["type"])
            val deviceProps = (device.fields["properties"] as JsonValue.ObjectValue).fields
            assertEquals(JsonValue.StringValue("integer"), (deviceProps["index"] as JsonValue.ObjectValue).fields["type"])
        }
    }

    @Test
    fun `complete maps Gemini STOP finish reason to TOOL_CALLS when functionCall present`() = runBlocking {
        val geminiBody = """{"candidates":[{"content":{"parts":[{"functionCall":{"name":"get_weather","args":{"city":"Paris"}}}],"role":"model"},"finishReason":"STOP"}],
        "usageMetadata":{"promptTokenCount":10,"candidatesTokenCount":5,"totalTokenCount":15}}"""
        FakeHttpServer().apply {
            statusLine = "HTTP/1.1 200 OK"
            responseHeaders = mapOf("Content-Type" to "application/json")
            responseBody = geminiBody.toByteArray(StandardCharsets.UTF_8)
            respond = true
            start()
        }.use { server ->
            val response = provider(server).complete(baseRequest(tools = listOf(weatherTool)))
            assertEquals(FinishReason.TOOL_CALLS, response.finishReason)
            assertEquals(1, response.message.toolCalls.size)
            assertEquals("get_weather", response.message.toolCalls[0].name)
        }
    }

    @Test
    fun `complete preserves STOP finish reason for plain text responses`() = runBlocking {
        scriptServer { server ->
            val response = provider(server).complete(baseRequest())
            assertEquals(FinishReason.STOP, response.finishReason)
        }
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    /** True when the parsed JSON tree contains the key anywhere (keys or nested). */
    private fun containsKey(value: JsonValue, key: String): Boolean = when (value) {
        is JsonValue.ObjectValue -> value.fields.any { it.key == key || containsKey(it.value, key) }
        is JsonValue.ArrayValue -> value.values.any { containsKey(it, key) }
        else -> false
    }
}

