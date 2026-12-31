package ai.osmo.provider

import ai.osmo.provider.WireJson.asObject
import ai.osmo.provider.WireJson.longField
import ai.osmo.provider.WireJson.objectField
import ai.osmo.provider.WireJson.stringField
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.math.BigDecimal
import java.net.URI
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Anthropic Messages adapter (`/v1/messages`, `/v1/models`).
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
 * - Key auth via `x-api-key` plus a required `anthropic-version` header;
 *   no request-id echo header.
 * - Base URL without a path (or with only `/`) gets `/v1` appended;
 *   a user-supplied path is respected as-is.
 * - `max_tokens` is REQUIRED on every request, defaulting to 1024 when the
 *   chat options omit it.
 * - Aggregated SYSTEM text goes to the top-level `system` string.
 * - Anthropic requires strict role alternation, so consecutive TOOL messages
 *   are grouped into ONE user message whose content carries one
 *   `tool_result` block per result (keyed by the real `tool_use_id`).
 * - Streaming consumes the server-sent-event body incrementally with a hard
 *   byte cap. `data:` payloads are discriminated by their `type` field;
 *   tool arguments arrive fragmented via `input_json_delta.partial_json`
 *   and are assembled per block `index`. The end signal is `message_stop`;
 *   there is no `[DONE]` sentinel.
 *
 * This class is intentionally reusable for custom Anthropic-native endpoints:
 * pass a different [apiBaseUrl] and [providerId].
 *
 * Credential exposure: the secret is loaded per call and the returned
 * [CharArray] copy is zeroized immediately; a `String` copy for the
 * `x-api-key` header is unavoidable on the JVM and lives only until GC
 * (bounded exposure, never logged).
 */
class AnthropicProvider(
    private val transport: HttpTransport,
    private val credentials: CredentialStore,
    apiBaseUrl: String,
    providerId: String,
    displayName: String,
) : LlmProvider {

    private val base: String = apiBaseUrl.trimEnd('/')
    /** Anthropic versioned root: `/v1` appended when the base has no path. */
    private val apiRoot: String = run {
        val path = runCatching { URI(base).path }.getOrNull()
        if (path.isNullOrEmpty() || path == "/") "$base/v1" else base
    }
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
                            url = "$apiRoot/messages",
                            method = "POST",
                            headers = completeHeaders(token),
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
                        url = "$apiRoot/messages",
                        method = "POST",
                        headers = completeHeaders(token),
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
                        url = "$apiRoot/models",
                        method = "GET",
                        headers = listModelsHeaders(token),
                    ),
                )
                val payload = response.readBodyText(MAX_RESPONSE_BYTES)
                val root = parsePayloadObject(payload, "model list response")
                // data is read via fields[] (NOT arrayField): a well-behaved
                // endpoint may omit or null the field entirely.
                when (val dataValue = root.fields["data"]) {
                    is JsonValue.ArrayValue -> dataValue.values
                        .mapNotNull { entry ->
                            val id = (entry as? JsonValue.ObjectValue)?.stringField("id")
                                ?.takeUnless { it.isBlank() }
                                ?: return@mapNotNull null
                            ModelInfo(identity = ModelIdentity(providerTag, ModelId(id)))
                        }
                        .distinctBy { it.identity.modelId.value }
                        .sortedBy { it.identity.modelId.value }
                    null, JsonValue.NullValue -> emptyList()
                    else -> failBadResponse("Provider data field is not an array.")
                }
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

    private fun completeHeaders(token: CharArray): Map<String, String> = buildMap {
        put("x-api-key", token.concatToString())
        put(ANTHROPIC_VERSION_HEADER, ANTHROPIC_VERSION)
        put("Content-Type", "application/json")
    }

    private fun listModelsHeaders(token: CharArray?): Map<String, String> = buildMap {
        if (token != null) put("x-api-key", token.concatToString())
        put(ANTHROPIC_VERSION_HEADER, ANTHROPIC_VERSION)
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
        val blocks: List<JsonValue> = when (val contentValue = root.fields["content"]) {
            is JsonValue.ArrayValue -> contentValue.values
            null, JsonValue.NullValue ->
                failBadResponse("Provider returned no content.")
            else -> failBadResponse("Provider content field is not an array.")
        }

        val textBlocks = ArrayList<String>()
        val toolCalls = ArrayList<ToolCallRequest>()
        blocks.forEachIndexed { blockIndex, blockValue ->
            val blockObject = blockValue as? JsonValue.ObjectValue
                ?: failBadResponse("Provider content block #$blockIndex is not an object.")
            // type, text, id, name, and input are read via fields[] so unknown
            // block shapes (e.g. thinking, tool_use containers) are skipped
            // rather than rejected.
            when (blockObject.stringField("type")) {
                "text" -> blockObject.stringField("text")?.takeUnless { it.isEmpty() }
                    ?.let(textBlocks::add)
                "tool_use" -> {
                    val id = blockObject.stringField("id")?.takeUnless { it.isBlank() }
                        ?: failBadResponse("Non-streaming tool call #$blockIndex has no tool_use id.")
                    val name = blockObject.stringField("name")?.takeUnless { it.isBlank() }
                        ?: failBadResponse("Non-streaming tool call #$blockIndex has no function name.")
                    val arguments = blockObject.objectField("input")
                        ?: JsonValue.ObjectValue(LinkedHashMap())
                    toolCalls += ToolCallRequest(ToolCallId(id), name, arguments)
                }
                else -> Unit
            }
        }

        val contentText = textBlocks.joinToString("\n")
        val content: List<MessageContent> = when {
            toolCalls.isNotEmpty() -> emptyList()
            contentText.isEmpty() -> listOf(MessageContent.Text(""))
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
        val finishReason = root.stringField("stop_reason")?.let(::mapFinishReason)
            ?: FinishReason.UNKNOWN
        return ProviderResponse(request.requestId, message, usage, finishReason)
    }

    private fun parseUsage(usageObject: JsonValue.ObjectValue): TokenUsage? {
        val input = usageObject.longField("input_tokens")
        val output = usageObject.longField("output_tokens")
        val cached = usageObject.longField("cache_read_input_tokens")
            ?.takeUnless { it == 0L }
        if ((input != null && input < 0) || (output != null && output < 0) || (cached != null && cached < 0)) {
            failBadResponse("Provider usage contains negative token counts.")
        }
        if (input != null && cached != null && cached > input) {
            failBadResponse("Provider usage reports cached tokens ($cached) greater than input tokens ($input).")
        }
        if (input == null && output == null && cached == null) return null
        return TokenUsage(inputTokens = input, outputTokens = output, cachedInputTokens = cached)
    }

    private fun mapFinishReason(raw: String): FinishReason = when (raw) {
        "end_turn", "stop_sequence" -> FinishReason.STOP
        "tool_use" -> FinishReason.TOOL_CALLS
        "max_tokens" -> FinishReason.LENGTH
        "refusal" -> FinishReason.CONTENT_FILTER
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
            var finishSeen = false
            var finishReason: FinishReason? = null
            var usage: TokenUsage? = null

            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith(SSE_DATA_PREFIX)) continue // skip `event:` lines, comments, blanks
                var data = line.substring(SSE_DATA_PREFIX.length)
                if (data.startsWith(" ")) data = data.substring(1)
                if (data.isBlank()) continue

                val chunk = parseStreamChunk(data)
                when (chunk.stringField("type")) {
                    "message_start" -> {
                        chunk.objectField("message")?.objectField("usage")?.let(::parseUsage)?.let { reported ->
                            usage = reported
                            emit(ProviderStreamEvent.UsageReported(requestId, reported))
                        }
                    }
                    "content_block_start" -> {
                        val index = (chunk.longField("index") ?: 0L).toInt()
                        val block = chunk.objectField("content_block") ?: continue
                        if (block.stringField("type") == "tool_use") {
                            val assembly = assemblies.getOrPut(index) { ToolAssembly() }
                            block.stringField("id")?.takeUnless { it.isBlank() }?.let { id ->
                                if (assembly.id == null) assembly.id = id
                            }
                            val name = block.stringField("name")?.takeUnless { it.isBlank() }
                            if (name != null) {
                                if (assembly.name == null) assembly.name = name
                                else if (assembly.name != name) {
                                    failBadResponse(
                                        "Conflicting tool call names at block index $index " +
                                            "('${assembly.name}' vs '$name').",
                                    )
                                }
                            }
                        }
                        // `text` start blocks carry the (empty) block metadata;
                        // actual text arrives via content_block_delta.
                    }
                    "content_block_delta" -> {
                        val index = (chunk.longField("index") ?: 0L).toInt()
                        val delta = chunk.objectField("delta") ?: continue
                        when (delta.stringField("type")) {
                            "text_delta" -> delta.stringField("text")
                                ?.takeUnless { it.isEmpty() }
                                ?.let { text ->
                                    emit(ProviderStreamEvent.ContentDelta(requestId, MessageContent.Text(text)))
                                }
                            "input_json_delta" -> {
                                val assembly = assemblies[index]
                                    ?: failBadResponse("Stream partial JSON has no matching tool_use block $($index).")
                                val fragment = delta.stringField("partial_json")
                                fragment?.let(assembly.arguments::append)
                                emit(
                                    ProviderStreamEvent.ToolCallDelta(
                                        requestId,
                                        ToolCallId(assembly.id ?: "index-$index"),
                                        assembly.name,
                                        fragment ?: "",
                                    ),
                                )
                            }
                            else -> Unit // thinking_delta, signature_delta, etc.
                        }
                    }
                    "content_block_stop" -> Unit
                    "message_delta" -> {
                        chunk.objectField("delta")?.stringField("stop_reason")?.let { raw ->
                            finishSeen = true
                            finishReason = mapFinishReason(raw)
                        }
                        chunk.objectField("usage")?.let(::parseUsage)?.let { reportedDelta ->
                            // Anthropic reports input tokens in message_start
                            // and the final output count in message_delta;
                            // merge so each UsageReported carries the totals
                            // known at that point.
                            val merged = TokenUsage(
                                inputTokens = usage?.inputTokens,
                                outputTokens = reportedDelta.outputTokens ?: usage?.outputTokens,
                                cachedInputTokens = reportedDelta.cachedInputTokens ?: usage?.cachedInputTokens,
                            )
                            usage = merged
                            emit(ProviderStreamEvent.UsageReported(requestId, merged))
                        }
                    }
                    "message_stop" -> finishSeen = true
                    "ping" -> Unit
                    "error" -> {
                        val message = chunk.objectField("error")?.stringField("message")
                        failBadResponse(
                            "Provider stream error event: ${message ?: "(no message)"}",
                        )
                    }
                    else -> Unit // unknown event types are skipped, wire-tolerantly
                }
            }

            if (!finishSeen) failBadResponse("Provider stream ended without message_stop.")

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
        val modelId = request.options.model.modelId.value
        if (modelId.isBlank()) failBadResponse("No model configured for this request.")
        val fields = LinkedHashMap<String, JsonValue>()
        fields["model"] = JsonValue.StringValue(modelId)
        // max_tokens is REQUIRED by the Messages API; default 1024 when unset.
        fields["max_tokens"] = JsonValue.NumberValue(
            BigDecimal((request.options.maxOutputTokens ?: DEFAULT_MAX_TOKENS).toLong()),
        )

        // SYSTEM messages aggregate to the top-level `system` string; TOOL
        // messages group into ONE user message (Anthropic requires role
        // alternation).
        val systemText = request.messages
            .filter { it.role == MessageRole.SYSTEM }
            .joinToString("\n") { renderContent(it) }
        if (systemText.isNotEmpty()) {
            fields["system"] = JsonValue.StringValue(systemText)
        }

        val renderedMessages = ArrayList<JsonValue>()
        val pendingToolResults = ArrayList<JsonValue>()
        request.messages.forEach { message ->
            when (message.role) {
                MessageRole.SYSTEM -> Unit // aggregated into `system`
                MessageRole.USER -> {
                    flushPendingToolResults(renderedMessages, pendingToolResults)
                    renderedMessages += buildJson {
                        put("role", JsonValue.StringValue("user"))
                        put("content", JsonValue.ArrayValue(renderUserBlocks(message)))
                    }
                }
                MessageRole.TOOL -> {
                    val result = requireNotNull(message.toolResult) { "TOOL message without a tool result" }
                    pendingToolResults += buildJson {
                        put("type", JsonValue.StringValue("tool_result"))
                        put("tool_use_id", JsonValue.StringValue(result.callId.value))
                        put("content", JsonValue.StringValue(renderContent(message)))
                    }
                }
                MessageRole.ASSISTANT -> {
                    flushPendingToolResults(renderedMessages, pendingToolResults)
                    renderedMessages += renderAssistantMessage(message)
                }
            }
        }
        flushPendingToolResults(renderedMessages, pendingToolResults)
        fields["messages"] = JsonValue.ArrayValue(renderedMessages)

        request.options.temperature?.let { temperature ->
            fields["temperature"] = JsonValue.NumberValue(BigDecimal(temperature.toString()))
        }

        if (request.tools.isNotEmpty()) {
            fields["tools"] = JsonValue.ArrayValue(
                request.tools.map { definition ->
                    buildJson {
                        put("name", JsonValue.StringValue(definition.name))
                        put("description", JsonValue.StringValue(definition.description))
                        put("input_schema", WireJson.renderSchema(definition.arguments))
                    }
                },
            )
        }
        if (streaming) fields["stream"] = JsonValue.BooleanValue(true)
        return JsonValue.ObjectValue(fields)
    }

    private fun flushPendingToolResults(
        renderedMessages: MutableList<JsonValue>,
        pendingToolResults: MutableList<JsonValue>,
    ) {
        if (pendingToolResults.isEmpty()) return
        renderedMessages += buildJson {
            put("role", JsonValue.StringValue("user"))
            put("content", JsonValue.ArrayValue(pendingToolResults.toList()))
        }
        pendingToolResults.clear()
    }

    /** Assistant turns render as content blocks: text (when non-empty) + one tool_use per call. */
    private fun renderAssistantMessage(message: ConversationMessage): JsonValue.ObjectValue {
        val contentText = renderContent(message)
        return buildJson {
            put("role", JsonValue.StringValue("assistant"))
            put(
                "content",
                JsonValue.ArrayValue(
                    buildList<JsonValue> {
                        if (contentText.isNotEmpty()) {
                            add(
                                buildJson {
                                    put("type", JsonValue.StringValue("text"))
                                    put("text", JsonValue.StringValue(contentText))
                                },
                            )
                        }
                        message.toolCalls.forEach { call ->
                            add(
                                buildJson {
                                    put("type", JsonValue.StringValue("tool_use"))
                                    put("id", JsonValue.StringValue(call.id.value))
                                    put("name", JsonValue.StringValue(call.name))
                                    put("input", call.arguments)
                                },
                            )
                        }
                        if (isEmpty()) {
                            // A bare empty assistant turn is a wire violation;
                            // emit a single empty text block as fallback.
                            add(
                                buildJson {
                                    put("type", JsonValue.StringValue("text"))
                                    put("text", JsonValue.StringValue(""))
                                },
                            )
                        }
                    },
                ),
            )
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

    private fun renderUserBlocks(message: ConversationMessage): List<JsonValue> {
        val blocks = ArrayList<JsonValue>()
        message.content.filterIsInstance<MessageContent.Image>().forEach { image ->
            blocks += buildJson {
                put("type", JsonValue.StringValue("image"))
                put("source", buildJson {
                    put("type", JsonValue.StringValue("base64"))
                    put("media_type", JsonValue.StringValue(image.mimeType))
                    put("data", JsonValue.StringValue(image.base64Data))
                })
            }
        }
        blocks += buildJson {
            put("type", JsonValue.StringValue("text"))
            put("text", JsonValue.StringValue(renderContent(message)))
        }
        return blocks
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
        /** Default Anthropic API root; custom native endpoints may point anywhere. */
        const val DEFAULT_API_BASE_URL = "https://api.anthropic.com"

        private const val DEFAULT_MAX_TOKENS = 1024
        private const val ANTHROPIC_VERSION_HEADER = "anthropic-version"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val SSE_DATA_PREFIX = "data:"
        private const val STREAM_BUFFER_CHARS = 8_192
        private const val MAX_RESPONSE_BYTES = 32L * 1024 * 1024
        private const val MAX_STREAM_BYTES = 64L * 1024 * 1024
    }
}


