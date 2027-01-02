package ai.osmo.provider

import ai.osmo.provider.WireJson.arrayField
import ai.osmo.provider.WireJson.asObject
import ai.osmo.provider.WireJson.longField
import ai.osmo.provider.WireJson.objectField
import ai.osmo.provider.WireJson.stringField
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * OpenAI Chat Completions adapter (`/v1/chat/completions`, `/v1/models`).
 *
 * Runs device-to-provider directly: credentials come from [CredentialStore]
 * and wire traffic from the injected [HttpTransport] (in production the
 * engine runs transport.execute inside Dispatchers.IO; the transport itself
 * performs blocking I/O on the calling thread). No status-code remapping
 * happens here — the transport maps HTTP to [ProviderException] exactly once
 * and this adapter merely enriches thrown errors with its provider id and
 * the runtime request id before rethrowing.
 *
 * Wire notes:
 * - Bearer token auth via `Authorization` header; the runtime request id is
 *   echoed in `X-Request-Id`.
 * - Tool results travel as `{role:"tool", tool_call_id, content}`; assistant
 *   tool requests as a `tool_calls` array with JSON-encoded arguments.
 * - Streaming consumes the server-sent-event body incrementally with a hard
 *   byte cap, assembling `tool_calls` fragments by index.
 * - `stream_options` is deliberately omitted: some OpenAI-compatible servers
 *   (vLLM, llama.cpp, LM Studio) reject unknown nested fields, so usage is
 *   reported only when the provider includes it anyway.
 * - `max_tokens` (not `max_completion_tokens`) is sent for the same
 *   compatibility reason; reasoning-family models that reject it are handled
 *   in a later routing pass.
 *
 * This class is intentionally reusable for custom OpenAI-compatible endpoints:
 * pass a different [apiBaseUrl] and [providerId].
 *
 * Credential exposure: the secret is loaded per call and the returned
 * [CharArray] copy is zeroized immediately; a `String` copy for the Bearer
 * header is unavoidable on the JVM and lives only until GC (bounded exposure,
 * never logged).
 */
class OpenAiProvider(
    private val transport: HttpTransport,
    private val credentials: CredentialStore,
    apiBaseUrl: String = DEFAULT_API_BASE_URL,
    providerId: String = "openai",
    displayName: String = "OpenAI",
) : LlmProvider {

    private val base: String = apiBaseUrl.trimEnd('/')
    private val providerTag: ProviderId = ProviderId(providerId)

    override val identity: ProviderIdentity = ProviderIdentity(providerTag, displayName)

    override val capabilities: ProviderCapabilities = ProviderCapabilities(
        supportsStreaming = true,
        supportsModelDiscovery = true,
        supportsToolCalling = true,
        supportsUsageReporting = true,
    )

    // ------------------------------------------------------------------
    // Complete (non-streaming)
    // ------------------------------------------------------------------

    override suspend fun complete(request: ProviderRequest): ProviderResponse =
        withContext(Dispatchers.IO) {
            val token = loadRequiredToken()
            try {
                val body = WireJson.write(buildRequestBody(request, streaming = false))
                withEnrichment(request.requestId) {
                    val response = transport.execute(
                        HttpRequest(
                            url = "$base/chat/completions",
                            method = "POST",
                            headers = completeHeaders(token, request.requestId),
                            body = body,
                        ),
                    )
                    val payload = response.readBodyText(MAX_RESPONSE_BYTES)
                    parseCompletionResponse(request, payload)
                }
            } finally {
                token.fill('\u0000')
            }
        }

    // ------------------------------------------------------------------
    // Stream (server-sent events)
    // ------------------------------------------------------------------

    override fun stream(request: ProviderRequest): Flow<ProviderStreamEvent> = flow {
        val token = loadRequiredToken()
        try {
            val requestId = request.requestId
            val body = WireJson.write(buildRequestBody(request, streaming = true))
            // The Started event is emitted BEFORE any network I/O so listeners
            // observe the attempt even when the connection fails immediately.
            emit(ProviderStreamEvent.Started(requestId))
            withEnrichment(requestId, ioContext = "stream") {
                val response = transport.execute(
                    HttpRequest(
                        url = "$base/chat/completions",
                        method = "POST",
                        headers = completeHeaders(token, requestId),
                        body = body,
                    ),
                )
                consumeEventStream(request, response) { emit(it) }
            }
        } finally {
            token.fill('\u0000')
        }
    }.flowOn(Dispatchers.IO)

    // ------------------------------------------------------------------
    // Model discovery
    // ------------------------------------------------------------------

    override suspend fun listModels(): List<ModelInfo> = withContext(Dispatchers.IO) {
        val token = loadOptionalToken()
        try {
            withEnrichment(null) {
                val response = transport.execute(
                    HttpRequest(
                        url = "$base/models",
                        method = "GET",
                        headers = listModelsHeaders(token),
                    ),
                )
                val payload = response.readBodyText(MAX_RESPONSE_BYTES)
                val root = parsePayloadObject(payload, "model list response")
                root.arrayField("data")
                    .mapNotNull { entry ->
                        val id = (entry as? JsonValue.ObjectValue)?.stringField("id")
                            ?.takeUnless { it.isBlank() }
                            ?: return@mapNotNull null
                        ModelInfo(identity = ModelIdentity(providerTag, ModelId(id)))
                    }
                    .distinctBy { it.identity.modelId.value }
                    .sortedBy { it.identity.modelId.value }
            }
        } finally {
            token?.fill('\u0000')
        }
    }

    // ------------------------------------------------------------------
    // Credentials and headers
    // ------------------------------------------------------------------

    /**
     * Completions require a credential. Throws [ProviderException.NotConfigured]
     * unenriched — it is a configuration error, not a provider failure.
     */
    private fun loadRequiredToken(): CharArray = loadOptionalToken()
        ?: throw ProviderException.NotConfigured

    /** Model discovery tolerates the absence of a credential. */
    private fun loadOptionalToken(): CharArray? {
        if (!credentials.has(providerTag.value)) return null
        return credentials.load(providerTag.value)
    }

    private fun completeHeaders(token: CharArray, requestId: RequestId): Map<String, String> =
        buildMap {
            put("Authorization", "Bearer " + token.concatToString())
            put("Content-Type", "application/json")
            put("X-Request-Id", requestId.value)
        }

    private fun listModelsHeaders(token: CharArray?): Map<String, String> = buildMap {
        if (token != null) put("Authorization", "Bearer " + token.concatToString())
    }

    // ------------------------------------------------------------------
    // Error enrichment (same-instance; never re-maps subtypes)
    // ------------------------------------------------------------------

    /**
     * Wraps adapter work so every thrown error leaves this boundary enriched
     * with the provider id and the runtime request id. The original sealed
     * subtype is rethrown unchanged except for [IOException] and wire-shape
     * problems, which become [ProviderException.Network] / [ProviderException.BadResponse].
     */
    private suspend fun <T> withEnrichment(
        requestId: RequestId?,
        ioContext: String = "request",
        block: suspend () -> T,
    ): T {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderException) {
            if (e !== ProviderException.NotConfigured) e.enrich(providerTag, requestId)
            throw e
        } catch (e: IOException) {
            throw ProviderException.Network(
                "Provider $ioContext I/O error: ${e.message ?: e.javaClass.simpleName}",
                cause = e,
                providerId = providerTag,
            ).apply { enrich(null, requestId) }
        } catch (e: WireJsonException) {
            throw ProviderException.BadResponse(
                "Provider returned malformed wire JSON: ${e.message}",
                cause = e,
                providerId = providerTag,
            ).apply { enrich(null, requestId) }
        } catch (e: IllegalStateException) {
            throw ProviderException.BadResponse(
                "Provider adapter violated its own wire contract: ${e.message ?: e.javaClass.simpleName}",
                cause = e,
                providerId = providerTag,
            ).apply { enrich(null, requestId) }
        }
    }

    private fun failBadResponse(message: String, cause: Throwable? = null): Nothing =
        throw ProviderException.BadResponse(message, cause, providerTag)

    // ------------------------------------------------------------------
    // Non-streaming response parsing
    // ------------------------------------------------------------------

    private fun parseCompletionResponse(request: ProviderRequest, payload: String): ProviderResponse {
        val root = parsePayloadObject(payload, "completion response")
        val choices = root.arrayField("choices")
        if (choices.isEmpty()) failBadResponse("Provider returned no choices.")
        val choice = choices.first() as? JsonValue.ObjectValue
            ?: failBadResponse("Provider choice is not an object.")
        val messageObject = choice.objectField("message")
            ?: failBadResponse("Provider choice is missing the message object.")

        val toolCallsValue = messageObject.fields["tool_calls"]
        val toolCallValues: List<JsonValue> = when (toolCallsValue) {
            null, JsonValue.NullValue -> emptyList()
            is JsonValue.ArrayValue -> toolCallsValue.values
            else -> failBadResponse("Provider tool_calls field is not an array.")
        }
        val toolCalls = toolCallValues.mapIndexed { index, entry ->
            val callObject = entry as? JsonValue.ObjectValue
                ?: failBadResponse("Non-streaming tool call #$index is not an object.")
            val callId = callObject.stringField("id")?.takeUnless { it.isBlank() }
                ?: failBadResponse("Non-streaming tool call #$index has no id.")
            val name = callObject.objectField("function")?.stringField("name")?.takeUnless { it.isBlank() }
                ?: failBadResponse("Non-streaming tool call #$index has no function name.")
            val arguments = parseToolArguments(
                callObject.objectField("function")?.stringField("arguments") ?: "",
                index,
            )
            ToolCallRequest(ToolCallId(callId), name, arguments)
        }

        val contentText = messageObject.stringField("content")
        val content: List<MessageContent> = when {
            toolCalls.isNotEmpty() -> emptyList()
            contentText.isNullOrEmpty() -> listOf(MessageContent.Text(""))
            else -> listOf(MessageContent.Text(contentText))
        }
        val message = ConversationMessage(
            id = MessageId("assistant-${request.requestId.value}"),
            conversationId = request.conversationId,
            turnId = request.turnId,
            role = MessageRole.ASSISTANT,
            content = content,
            toolCalls = toolCalls,
            createdAtEpochMillis = System.currentTimeMillis(),
        )
        val usage = root.objectField("usage")?.let(::parseUsage)
        val finishReason = choice.stringField("finish_reason")?.let(::mapFinishReason)
            ?: FinishReason.UNKNOWN
        return ProviderResponse(request.requestId, message, usage, finishReason)
    }

    private fun parseUsage(usageObject: JsonValue.ObjectValue): TokenUsage? {
        val input = usageObject.longField("prompt_tokens")
        val output = usageObject.longField("completion_tokens")
        val cached = usageObject.objectField("prompt_tokens_details")
            ?.longField("cached_tokens")
            ?.takeUnless { it == 0L }
        if ((input != null && input < 0) || (output != null && output < 0) || (cached != null && cached < 0)) {
            failBadResponse("Provider usage contains negative token counts.")
        }
        if (input != null && cached != null && cached > input) {
            failBadResponse("Provider usage reports cached tokens ($cached) greater than prompt tokens ($input).")
        }
        if (input == null && output == null && cached == null) return null
        return TokenUsage(inputTokens = input, outputTokens = output, cachedInputTokens = cached)
    }

    private fun mapFinishReason(raw: String): FinishReason = when (raw) {
        "stop" -> FinishReason.STOP
        "tool_calls", "function_call" -> FinishReason.TOOL_CALLS
        "length" -> FinishReason.LENGTH
        "content_filter" -> FinishReason.CONTENT_FILTER
        else -> FinishReason.UNKNOWN
    }

    // ------------------------------------------------------------------
    // Streaming response parsing
    // ------------------------------------------------------------------

    private suspend fun consumeEventStream(
        request: ProviderRequest,
        response: HttpResponse,
        emit: suspend (ProviderStreamEvent) -> Unit,
    ) {
        val requestId = request.requestId
        // openBody() is handed out exactly once; the live stream must not be
        // prematurely disconnected, and closes exactly once via the reader.
        val counting = CountingInputStream(response.openBody(), MAX_STREAM_BYTES)
        BufferedReader(InputStreamReader(counting, Charsets.UTF_8), STREAM_BUFFER_CHARS).use { reader ->
            val assemblies = LinkedHashMap<Int, ToolAssembly>()
            var finishReason: FinishReason? = null
            var finishSeen = false
            var usage: TokenUsage? = null

            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith(SSE_DATA_PREFIX)) continue // skip SSE field lines, comments, blanks
                var data = line.substring(SSE_DATA_PREFIX.length)
                if (data.startsWith(" ")) data = data.substring(1)
                if (data == SSE_DONE) break
                if (data.isBlank()) continue

                val chunk = parseStreamChunk(data)
                chunk.objectField("usage")?.let(::parseUsage)?.let { reported ->
                    usage = reported
                    emit(ProviderStreamEvent.UsageReported(requestId, reported))
                }
                val choices = chunk.arrayField("choices")
                if (choices.isEmpty()) continue
                val first = choices.first()
                if (first !is JsonValue.ObjectValue) {
                    if (first is JsonValue.NullValue) continue
                    failBadResponse("Stream chunk choice is not an object.")
                }
                val choice = first as JsonValue.ObjectValue

                choice.fields["finish_reason"]?.let { value ->
                    finishSeen = true
                    when (value) {
                        is JsonValue.StringValue -> finishReason = mapFinishReason(value.value)
                        is JsonValue.NullValue -> finishReason = null
                        else -> failBadResponse("Stream finish_reason is not a string.")
                    }
                }

                val delta = choice.objectField("delta") ?: continue
                delta.stringField("content")
                    ?.takeUnless { it.isEmpty() }
                    ?.let { text ->
                        emit(ProviderStreamEvent.ContentDelta(requestId, MessageContent.Text(text)))
                    }
                // delta.tool_calls is read via fields[] (NOT arrayField):
                // deltas legitimately carry `"tool_calls": null` between
                // fragments, which must be skipped rather than thrown on.
                when (val toolCallsValue = delta.fields["tool_calls"]) {
                    is JsonValue.ArrayValue -> toolCallsValue.values.forEach { fragmentValue ->
                        val fragment = fragmentValue as? JsonValue.ObjectValue
                            ?: failBadResponse("Streaming tool call fragment is not an object.")
                        val index = ingestToolFragment(fragment, assemblies)
                        val assembly = assemblies.getValue(index)
                        emit(
                            ProviderStreamEvent.ToolCallDelta(
                                requestId,
                                ToolCallId(assembly.id ?: "index-$index"),
                                assembly.name,
                                fragment.objectField("function")?.stringField("arguments") ?: "",
                            ),
                        )
                    }
                    null, JsonValue.NullValue -> Unit
                    else -> Unit
                }
            }

            if (!finishSeen) failBadResponse("Provider stream ended without finish_reason.")

            val calls: List<ToolCallRequest> = assemblies.entries
                .sortedBy { it.key }
                .map { (index, assembly) ->
                    val name = assembly.name
                        ?: failBadResponse("Streaming tool call #$index has no function name.")
                    val id = assembly.id ?: "index-$index"
                    val arguments = parseToolArguments(assembly.arguments.toString(), index)
                    ToolCallRequest(ToolCallId(id), name, arguments)
                }
            val message = ConversationMessage(
                id = MessageId("assistant-${requestId.value}"),
                conversationId = request.conversationId,
                turnId = request.turnId,
                role = MessageRole.ASSISTANT,
                content = if (calls.isEmpty()) listOf(MessageContent.Text("")) else emptyList(),
                toolCalls = calls,
                createdAtEpochMillis = System.currentTimeMillis(),
            )
            calls.forEach { call -> emit(ProviderStreamEvent.ToolCallReady(requestId, call)) }
            // The single completed response shares the SAME ToolCallRequest
            // instances and list as the ToolCallReady events above.
            emit(
                ProviderStreamEvent.Completed(
                    ProviderResponse(requestId, message, usage, finishReason ?: FinishReason.UNKNOWN),
                ),
            )
        }
    }

    /**
     * Ingests one streaming `tool_calls` fragment into [assemblies] keyed by
     * tool-call index. First non-blank id wins; a second, different name for
     * the same index is a wire violation. Returns the tool-call index.
     */
    private fun ingestToolFragment(
        fragment: JsonValue.ObjectValue,
        assemblies: LinkedHashMap<Int, ToolAssembly>,
    ): Int {
        val index = (fragment.longField("index") ?: 0L).toInt()
        val assembly = assemblies.getOrPut(index) { ToolAssembly() }
        fragment.stringField("id")?.takeUnless { it.isBlank() }?.let { id ->
            if (assembly.id == null) assembly.id = id
        }
        val name = fragment.objectField("function")?.stringField("name")?.takeUnless { it.isBlank() }
        if (name != null) {
            if (assembly.name == null) assembly.name = name
            else if (assembly.name != name) {
                failBadResponse("Conflicting tool call names at index $index ('${assembly.name}' vs '$name').")
            }
        }
        fragment.objectField("function")?.stringField("arguments")?.let(assembly.arguments::append)
        return index
    }

    private fun parseToolArguments(raw: String, index: Int): JsonValue.ObjectValue {
        if (raw.isBlank() || raw == "null") return JsonValue.ObjectValue(LinkedHashMap())
        return try {
            WireJson.parse(raw).asObject()
        } catch (e: WireJsonException) {
            failBadResponse("Tool call #$index arguments are not a valid JSON object: ${e.message}", e)
        }
    }

    // ------------------------------------------------------------------
    // Wire request building
    // ------------------------------------------------------------------

    private fun buildRequestBody(request: ProviderRequest, streaming: Boolean): JsonValue.ObjectValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields["model"] = JsonValue.StringValue(request.options.model.modelId.value)
        fields["messages"] = JsonValue.ArrayValue(request.messages.map(::renderMessage))
        request.options.temperature?.let { temperature ->
            fields["temperature"] = JsonValue.NumberValue(BigDecimal(temperature.toString()))
        }
        request.options.maxOutputTokens?.let { maxOutputTokens ->
            fields["max_tokens"] = JsonValue.NumberValue(BigDecimal(maxOutputTokens.toLong()))
        }
        if (request.tools.isNotEmpty()) {
            fields["tools"] = JsonValue.ArrayValue(
                request.tools.map { definition ->
                    JsonValue.ObjectValue(
                        buildMap<String, JsonValue> {
                            put("type", JsonValue.StringValue("function"))
                            put(
                                "function",
                                JsonValue.ObjectValue(
                                    buildMap<String, JsonValue> {
                                        put("name", JsonValue.StringValue(definition.name))
                                        put("description", JsonValue.StringValue(definition.description))
                                        put("parameters", WireJson.renderSchema(definition.arguments))
                                    },
                                ),
                            )
                        },
                    )
                },
            )
        }
        if (streaming) fields["stream"] = JsonValue.BooleanValue(true)
        return JsonValue.ObjectValue(fields)
    }

    private fun renderMessage(message: ConversationMessage): JsonValue.ObjectValue =
        when (message.role) {
            MessageRole.SYSTEM, MessageRole.USER -> {
                buildJson {
                    put(
                        "role",
                        JsonValue.StringValue(if (message.role == MessageRole.SYSTEM) "system" else "user"),
                    )
                    put("content", renderContentValue(message))
                }
            }
            MessageRole.TOOL -> {
                val result = requireNotNull(message.toolResult) { "TOOL message without a tool result" }
                buildJson {
                    put("role", JsonValue.StringValue("tool"))
                    put("tool_call_id", JsonValue.StringValue(result.callId.value))
                    put("content", JsonValue.StringValue(renderContent(message)))
                }
            }
            MessageRole.ASSISTANT -> {
                val contentText = renderContent(message)
                buildJson {
                    put("role", JsonValue.StringValue("assistant"))
                    put(
                        "content",
                        if (contentText.isEmpty()) {
                            JsonValue.NullValue
                        } else {
                            JsonValue.StringValue(contentText)
                        },
                    )
                    if (message.toolCalls.isNotEmpty()) {
                        put(
                            "tool_calls",
                            JsonValue.ArrayValue(
                                message.toolCalls.map { call ->
                                    JsonValue.ObjectValue(
                                        buildMap<String, JsonValue> {
                                            put("id", JsonValue.StringValue(call.id.value))
                                            put("type", JsonValue.StringValue("function"))
                                            put(
                                                "function",
                                                JsonValue.ObjectValue(
                                                    buildMap<String, JsonValue> {
                                                        put("name", JsonValue.StringValue(call.name))
                                                        put(
                                                            "arguments",
                                                            JsonValue.StringValue(WireJson.write(call.arguments)),
                                                        )
                                                    },
                                                ),
                                            )
                                        },
                                    )
                                },
                            ),
                        )
                    }
                }
            }
        }

    private fun renderContent(message: ConversationMessage): String =
        message.content.joinToString("\n") { part ->
            when (part) {
                is MessageContent.Text -> part.text
                is MessageContent.Json -> WireJson.write(part.value)
                is MessageContent.Image -> "[image attached]"
            }
        }

    /** OpenAI vision format: content parts array when an image is present. */
    private fun renderContentValue(message: ConversationMessage): JsonValue {
        val images = message.content.filterIsInstance<MessageContent.Image>()
        if (images.isEmpty()) return JsonValue.StringValue(renderContent(message))
        val parts = ArrayList<JsonValue>()
        val text = renderContent(message)
        if (text.isNotBlank()) {
            parts += buildJson {
                put("type", JsonValue.StringValue("text"))
                put("text", JsonValue.StringValue(text))
            }
        }
        images.forEach { image ->
            parts += buildJson {
                put("type", JsonValue.StringValue("image_url"))
                put("image_url", buildJson {
                    put("url", JsonValue.StringValue("data:${image.mimeType};base64,${image.base64Data}"))
                })
            }
        }
        return JsonValue.ArrayValue(parts)
    }

    private fun buildJson(block: LinkedHashMap<String, JsonValue>.() -> Unit): JsonValue.ObjectValue =
        JsonValue.ObjectValue(LinkedHashMap<String, JsonValue>().apply(block))

    // ------------------------------------------------------------------
    // Payload parsing helpers
    // ------------------------------------------------------------------

    private fun parsePayloadObject(payload: String, what: String): JsonValue.ObjectValue =
        try {
            WireJson.parse(payload).asObject()
        } catch (e: WireJsonException) {
            failBadResponse("Malformed JSON in $what: ${e.message}", e)
        }

    private fun parseStreamChunk(data: String): JsonValue.ObjectValue =
        parsePayloadObject(data, "stream chunk")

    private class ToolAssembly {
        var id: String? = null
        var name: String? = null
        val arguments: StringBuilder = StringBuilder()
    }

    /** Caps the streamed body at [limit] RAW bytes; exceeds → BadResponse. */
    private class CountingInputStream(
        private val source: InputStream,
        private val limit: Long,
    ) : InputStream() {
        init { require(limit > 0) { "Stream byte cap must be positive" } }

        private var total = 0L

        override fun read(): Int {
            val b = source.read()
            if (b >= 0) count(1)
            return b
        }

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            val n = source.read(target, offset, length)
            if (n > 0) count(n.toLong())
            return n
        }

        override fun close() = source.close()

        private fun count(bytes: Long) {
            total += bytes
            if (total > limit) {
                throw ProviderException.BadResponse("Provider stream exceeds $limit bytes.")
            }
        }
    }

    companion object {
        /** Default OpenAI API root; custom compatible endpoints may point anywhere. */
        const val DEFAULT_API_BASE_URL = "https://api.openai.com/v1"

        private const val SSE_DATA_PREFIX = "data:"
        private const val SSE_DONE = "[DONE]"
        private const val STREAM_BUFFER_CHARS = 8_192
        private const val MAX_RESPONSE_BYTES = 32L * 1024 * 1024
        private const val MAX_STREAM_BYTES = 64L * 1024 * 1024
    }
}


