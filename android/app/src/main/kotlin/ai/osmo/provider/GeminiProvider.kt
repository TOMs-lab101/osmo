package ai.osmo.provider

import ai.osmo.provider.WireJson.arrayField
import ai.osmo.provider.WireJson.asObject
import ai.osmo.provider.WireJson.longField
import ai.osmo.provider.WireJson.objectField
import ai.osmo.provider.WireJson.stringField
import android.util.Log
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
 * Google Gemini native adapter (`:generateContent`, `:streamGenerateContent`,
 * `GET /v1beta/models`).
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
 * - API-key auth via `x-goog-api-key`; no request-id echo header.
 * - Base URL without a path (or with only `/`) gets `/v1beta` appended;
 *   a user-supplied path is respected as-is (custom Gemini-compatible
 *   endpoints may proxy a versioned root).
 * - Messages travel as `contents` with roles `user`/`model`; aggregated
 *   SYSTEM text goes to the top-level `systemInstruction`.
 * - Tool results travel as `{role:"user", parts:[{functionResponse}]}` with
 *   the function name resolved from the preceding assistant `toolCalls`
 *   (Gemini has no call ids of its own; ids are synthesized `call-$index`).
 * - Streaming consumes the server-sent-event body incrementally with a hard
 *   byte cap. Gemini chunks carry COMPLETE functionCall objects (never
 *   fragmented), so the index counter only synthesizes ids. The end signal
 *   is any chunk carrying `finishReason`; there is no `[DONE]` sentinel.
 *
 * This class is intentionally reusable for custom Gemini-native endpoints:
 * pass a different [apiBaseUrl] and [providerId].
 *
 * Credential exposure: the secret is loaded per call and the returned
 * [CharArray] copy is zeroized immediately; a `String` copy for the
 * `x-goog-api-key` header is unavoidable on the JVM and lives only until GC
 * (bounded exposure, never logged).
 */
class GeminiProvider(
    private val transport: HttpTransport,
    private val credentials: CredentialStore,
    apiBaseUrl: String,
    providerId: String,
    displayName: String,
) : LlmProvider {

    private val base: String = apiBaseUrl.trimEnd('/')
    /** Gemini versioned root: `/v1beta` appended when the base has no path. */
    private val apiRoot: String = run {
        val path = runCatching { URI(base).path }.getOrNull()
        if (path.isNullOrEmpty() || path == "/") "$base/v1beta" else base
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
                val body = WireJson.write(buildRequestBody(request))
                withEnrichment(request.requestId) {
                    val response = transport.execute(
                        HttpRequest(
                            url =
                                "$apiRoot/models/${request.options.model.modelId.value}:generateContent",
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
            val body = WireJson.write(buildRequestBody(request))
            // The Started event is emitted BEFORE any network I/O so listeners
            // observe the attempt even when the connection fails immediately.
            emit(ProviderStreamEvent.Started(requestId))
            withEnrichment(requestId, ioContext = "stream") {
                val response = transport.execute(
                    HttpRequest(
                        url =
                            "$apiRoot/models/${request.options.model.modelId.value}" +
                                ":streamGenerateContent?alt=sse",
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
                // models is read via fields[] (NOT arrayField): a well-behaved
                // endpoint may omit or null the field entirely.
                when (val modelsValue = root.fields["models"]) {
                    is JsonValue.ArrayValue -> modelsValue.values
                        .mapNotNull { entry ->
                            val id = (entry as? JsonValue.ObjectValue)?.stringField("name")
                                ?.takeUnless { it.isBlank() }
                                ?.removePrefix("models/")
                                ?: return@mapNotNull null
                            ModelInfo(identity = ModelIdentity(providerTag, ModelId(id)))
                        }
                        .distinctBy { it.identity.modelId.value }
                        .sortedBy { it.identity.modelId.value }
                    null, JsonValue.NullValue -> emptyList()
                    else -> failBadResponse("Provider models field is not an array.")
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
        put("x-goog-api-key", token.concatToString())
        put("Content-Type", "application/json")
    }

    private fun listModelsHeaders(token: CharArray?): Map<String, String> = buildMap {
        if (token != null) put("x-goog-api-key", token.concatToString())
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
        val candidate = when (val candidatesValue = root.fields["candidates"]) {
            is JsonValue.ArrayValue ->
                candidatesValue.values.firstOrNull() as? JsonValue.ObjectValue
                    ?: failBadResponse("Provider returned no usable candidates.")
            null, JsonValue.NullValue ->
                failBadResponse("Provider returned no candidates.")
            else -> failBadResponse("Provider candidates field is not an array.")
        }
        val contentObject = candidate.objectField("content")
        // parts is read via fields[] (NOT arrayField): a text-only candidate
        // arrives with a parts array, but defensive shape checks belong here
        // rather than relying on arrayField's stricter throw path.
        val parts: List<JsonValue> = when (val partsValue = contentObject?.fields?.get("parts")) {
            is JsonValue.ArrayValue -> partsValue.values
            null, JsonValue.NullValue -> emptyList()
            else -> failBadResponse("Provider content parts field is not an array.")
        }

        var callIndex = 0
        val toolCalls = ArrayList<ToolCallRequest>()
        val textParts = ArrayList<String>()
        parts.forEachIndexed { partIndex, partValue ->
            val partObject = partValue as? JsonValue.ObjectValue
                ?: failBadResponse("Provider content part #$partIndex is not an object.")
            // text and functionCall are read via fields[] so unknown part
            // shapes are skipped rather than rejected.
            (partObject.fields["functionCall"] as? JsonValue.ObjectValue)?.let { callObject ->
                val name = callObject.stringField("name")?.takeUnless { it.isBlank() }
                    ?: failBadResponse("Non-streaming tool call #$partIndex has no function name.")
                val arguments = callObject.objectField("args")
                    ?: JsonValue.ObjectValue(LinkedHashMap())
                toolCalls += ToolCallRequest(
                    ToolCallId("call-$callIndex"),
                    name,
                    arguments,
                )
                callIndex++
            } ?: partObject.stringField("text")?.takeUnless { it.isEmpty() }
                ?.let(textParts::add)
            // Unknown part types (e.g. inlineData) are skipped, mirroring the
            // wire-tolerant posture of the OpenAI adapter.
        }

        val contentText = textParts.joinToString("\n")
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
        val usage = root.objectField("usageMetadata")?.let(::parseUsage)
        val rawFinishReason = candidate.stringField("finishReason")?.let(::mapFinishReason)
            ?: FinishReason.UNKNOWN
        // Gemini reports `STOP` as the finish reason even when the candidate
        // carries `functionCall` parts. Osmo's ConversationRuntime contract
        // requires tool calls to be accompanied by `TOOL_CALLS` (or `UNKNOWN`),
        // so map the Gemini `STOP`-with-tool-calls case accordingly. Genuine
        // `STOP` (no tool calls), `MAX_TOKENS`, safety blocks and errors keep
        // their own finish reasons.
        val finishReason = if (toolCalls.isNotEmpty() && rawFinishReason == FinishReason.STOP) {
            FinishReason.TOOL_CALLS
        } else {
            rawFinishReason
        }
        return ProviderResponse(request.requestId, message, usage, finishReason)
    }

    private fun parseUsage(usageObject: JsonValue.ObjectValue): TokenUsage? {
        val input = usageObject.longField("promptTokenCount")
        val output = usageObject.longField("candidatesTokenCount")
        val cached = usageObject.longField("cachedContentTokenCount")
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
        "STOP" -> FinishReason.STOP
        "MAX_TOKENS" -> FinishReason.LENGTH
        "SAFETY", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "RECITATION" ->
            FinishReason.CONTENT_FILTER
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
            val assemblies = LinkedHashMap<Int, ToolCallRequest>()
            var callIndex = 0
            var finishReason: FinishReason? = null
            var sawEnd = false
            var usage: TokenUsage? = null

            while (true) {
                val line = reader.readLine() ?: break
                if (!line.startsWith(SSE_DATA_PREFIX)) continue // skip SSE field lines, comments, blanks
                var data = line.substring(SSE_DATA_PREFIX.length)
                if (data.startsWith(" ")) data = data.substring(1)
                if (data.isBlank()) continue

                val chunk = parseStreamChunk(data)
                chunk.objectField("usageMetadata")?.let(::parseUsage)?.let { reported ->
                    usage = reported
                    emit(ProviderStreamEvent.UsageReported(requestId, reported))
                }
                val candidate = when (val candidatesValue = chunk.fields["candidates"]) {
                    is JsonValue.ArrayValue ->
                        candidatesValue.values.firstOrNull() as? JsonValue.ObjectValue
                    null, JsonValue.NullValue -> continue
                    else -> failBadResponse("Stream chunk candidates field is not an array.")
                } ?: continue
                candidate.fields["finishReason"]?.let { value ->
                    when (value) {
                        is JsonValue.StringValue -> {
                            finishReason = mapFinishReason(value.value)
                            sawEnd = true
                        }
                        is JsonValue.NullValue -> Unit
                        else -> failBadResponse("Stream finishReason is not a string.")
                    }
                }

                val contentObject = candidate.objectField("content") ?: continue
                val parts: List<JsonValue> = when (val partsValue = contentObject.fields["parts"]) {
                    is JsonValue.ArrayValue -> partsValue.values
                    null, JsonValue.NullValue -> continue
                    else -> failBadResponse("Stream chunk content parts field is not an array.")
                }
                parts.forEachIndexed { partIndex, partValue ->
                    val partObject = partValue as? JsonValue.ObjectValue
                        ?: failBadResponse("Stream content part #$partIndex is not an object.")
                    // Gemini stream chunks carry COMPLETE functionCall objects;
                    // no arguments assembly, only synthesized call ids.
                    (partObject.fields["functionCall"] as? JsonValue.ObjectValue)?.let { callObject ->
                        val name = callObject.stringField("name")?.takeUnless { it.isBlank() }
                            ?: failBadResponse("Streaming tool call #$partIndex has no function name.")
                        val arguments = callObject.objectField("args")
                            ?: JsonValue.ObjectValue(LinkedHashMap())
                        val call = ToolCallRequest(
                            ToolCallId("call-$callIndex"),
                            name,
                            arguments,
                        )
                        assemblies[callIndex] = call
                        emit(
                            ProviderStreamEvent.ToolCallDelta(
                                requestId,
                                ToolCallId("call-$callIndex"),
                                name,
                                "",
                            ),
                        )
                        callIndex++
                    } ?: partObject.stringField("text")
                        ?.takeUnless { it.isEmpty() }
                        ?.let { text ->
                            emit(ProviderStreamEvent.ContentDelta(requestId, MessageContent.Text(text)))
                        }
                }
            }

            if (!sawEnd) failBadResponse("Provider stream ended without finishReason.")

            val calls: List<ToolCallRequest> = assemblies.entries
                .sortedBy { it.key }
                .map { (_, call) -> call }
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
            // Gemini reports `STOP` even when function calls are present; map to
            // TOOL_CALLS to satisfy the ConversationRuntime contract (see the
            // non-streaming path for rationale).
            val finalFinishReason = if (calls.isNotEmpty() && (finishReason ?: FinishReason.UNKNOWN) == FinishReason.STOP) {
                FinishReason.TOOL_CALLS
            } else {
                finishReason ?: FinishReason.UNKNOWN
            }
            emit(
                ProviderStreamEvent.Completed(
                    ProviderResponse(requestId, message, usage, finalFinishReason),
                ),
            )
        }
    }

    // ------------------------------------------------------------------
    // Wire request building
    // ------------------------------------------------------------------

    private fun buildRequestBody(request: ProviderRequest): JsonValue.ObjectValue {
        val modelId = request.options.model.modelId.value
        if (modelId.isBlank()) failBadResponse("No model configured for this request.")
        val fields = LinkedHashMap<String, JsonValue>()

        // SYSTEM messages aggregate to the top-level systemInstruction.
        val systemText = request.messages
            .filter { it.role == MessageRole.SYSTEM }
            .joinToString("\n") { renderContent(it) }
        if (systemText.isNotEmpty()) {
            fields["systemInstruction"] = buildJson {
                put(
                    "parts",
                    JsonValue.ArrayValue(listOf<JsonValue>(buildJson {
                        put("text", JsonValue.StringValue(systemText))
                    })),
                )
            }
        }

        // Tool results need the function name carried by the preceding
        // assistant toolCalls; Gemini itself has no ids to key on.
        val callIdToName = LinkedHashMap<String, String>()
        val contents = ArrayList<JsonValue>()
        request.messages.forEach { message ->
            when (message.role) {
                MessageRole.SYSTEM -> Unit // aggregated into systemInstruction
                MessageRole.USER, MessageRole.ASSISTANT -> {
                    if (message.role == MessageRole.ASSISTANT) {
                        message.toolCalls.forEach { call ->
                            callIdToName[call.id.value] = call.name
                        }
                    }
                    contents += buildJson {
                        put(
                            "role",
                            JsonValue.StringValue(
                                if (message.role == MessageRole.USER) "user" else "model",
                            ),
                        )
                        put("parts", renderParts(message))
                    }
                }
                MessageRole.TOOL -> {
                    val result = requireNotNull(message.toolResult) { "TOOL message without a tool result" }
                    val functionName = callIdToName[result.callId.value]
                        ?: failBadResponse(
                            "Tool result ${result.callId.value} has no matching assistant tool call.",
                        )
                    contents += buildJson {
                        put("role", JsonValue.StringValue("user"))
                        put(
                            "parts",
                            JsonValue.ArrayValue(listOf<JsonValue>(buildJson {
                                put(
                                    "functionResponse",
                                    buildJson {
                                        put("name", JsonValue.StringValue(functionName))
                                        put(
                                            "response",
                                            buildJson {
                                                put(
                                                    "result",
                                                    JsonValue.StringValue(renderContent(message)),
                                                )
                                            },
                                        )
                                    },
                                )
                            })),
                        )
                    }
                }
            }
        }
        fields["contents"] = JsonValue.ArrayValue(contents)

        val generationConfig = LinkedHashMap<String, JsonValue>()
        request.options.temperature?.let { temperature ->
            generationConfig["temperature"] = JsonValue.NumberValue(BigDecimal(temperature.toString()))
        }
        request.options.maxOutputTokens?.let { maxOutputTokens ->
            generationConfig["maxOutputTokens"] =
                JsonValue.NumberValue(BigDecimal(maxOutputTokens.toLong()))
        }
        if (generationConfig.isNotEmpty()) {
            fields["generationConfig"] = JsonValue.ObjectValue(generationConfig)
        }

        if (request.tools.isNotEmpty()) {
            fields["tools"] = JsonValue.ArrayValue(
                listOf<JsonValue>(
                    buildJson {
                        put(
                            "functionDeclarations",
                            JsonValue.ArrayValue(
                                request.tools.map { definition ->
                                    buildJson {
                                        put("name", JsonValue.StringValue(definition.name))
                                        put("description", JsonValue.StringValue(definition.description))
                                        put(
                                            "parameters",
                                            // Gemini's functionDeclarations parameters reject the
                                            // JSON-Schema `additionalProperties` keyword (HTTP 400), so the
                                            // Gemini dialect never emits it. Shared schemas stay unmutated.
                                            WireJson.renderGeminiSchema(definition.arguments),
                                        )
                                    }
                                },
                            ),
                        )
                    },
                ),
            )
        }
        val result = JsonValue.ObjectValue(fields)
        // Diagnostic: Gemini rejects `additionalProperties` anywhere in the
        // function-declaration parameters (HTTP 400 "Unknown name additionalProperties").
        // Scan the final serialized request tree and log any occurrence with its
        // exact JSON path so the offending code path can be identified. The request
        // body carries no secrets (API key travels in headers/URL), so logging it
        // on failure is safe.
        val offendingPaths = scanAdditionalPropertiesPaths(result)
        // Logging is best-effort: android.util.Log is a stub in JVM unit tests.
        // Only warn when the unsupported keyword slips through, so production
        // stays quiet on the (expected) clean path while regressions surface.
        if (offendingPaths.isNotEmpty()) {
            try {
                Log.w("GeminiProvider", "Gemini request contains 'additionalProperties' at: $offendingPaths")
                Log.w("GeminiProvider", "Gemini request body: ${WireJson.write(result)}")
            } catch (ignored: RuntimeException) {
                // Unit-test environment has no Android Log implementation; ignore.
            }
        }
        return result
    }

    /** Recursively collects JSON paths of any field named "additionalProperties". */
    private fun scanAdditionalPropertiesPaths(value: JsonValue, path: String = "$"): List<String> {
        val result = mutableListOf<String>()
        when (value) {
            is JsonValue.ObjectValue -> {
                for ((key, child) in value.fields) {
                    if (key == "additionalProperties") result += path
                    result += scanAdditionalPropertiesPaths(child, "$path.$key")
                }
            }
            is JsonValue.ArrayValue -> {
                value.values.forEachIndexed { index, child ->
                    result += scanAdditionalPropertiesPaths(child, "$path[$index]")
                }
            }
            else -> Unit
        }
        return result
    }

    /** Renders one content turn as Gemini parts (text + one part per tool call). */
    private fun renderParts(message: ConversationMessage): JsonValue.ArrayValue {
        val parts = ArrayList<JsonValue>()
        val contentText = renderContent(message)
        if (contentText.isNotEmpty()) {
            parts += buildJson { put("text", JsonValue.StringValue(contentText)) }
        }
        message.content.filterIsInstance<MessageContent.Image>().forEach { image ->
            parts += buildJson {
                put("inlineData", buildJson {
                    put("mimeType", JsonValue.StringValue(image.mimeType))
                    put("data", JsonValue.StringValue(image.base64Data))
                })
            }
        }
        message.toolCalls.forEach { call ->
            parts += buildJson {
                put(
                    "functionCall",
                    buildJson {
                        put("name", JsonValue.StringValue(call.name))
                        put("args", call.arguments)
                    },
                )
            }
        }
        return JsonValue.ArrayValue(parts)
    }

    private fun renderContent(message: ConversationMessage): String =
        message.content.joinToString("\n") { part ->
            when (part) {
                is MessageContent.Text -> part.text
                is MessageContent.Json -> WireJson.write(part.value)
                is MessageContent.Image -> "[image attached]"
            }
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
        /** Default Gemini API root; custom native endpoints may point anywhere. */
        const val DEFAULT_API_BASE_URL = "https://generativelanguage.googleapis.com"

        private const val SSE_DATA_PREFIX = "data:"
        private const val STREAM_BUFFER_CHARS = 8_192
        private const val MAX_RESPONSE_BYTES = 32L * 1024 * 1024
        private const val MAX_STREAM_BYTES = 64L * 1024 * 1024
    }
}


