package ai.osmo.provider

import java.math.BigDecimal

/**
 * Thrown when [WireJson] encounters malformed JSON. Provider adapters must
 * wrap this into their own exception taxonomy at the adapter boundary; it
 * never crosses into the neutral runtime unchanged.
 */
class WireJsonException(message: String) : RuntimeException(message)

/**
 * Dependency-free JSON codec shared by all provider adapters: parses provider
 * wire payload text into [JsonValue] trees and serializes requests, tool
 * arguments, and schemas back to compact JSON. Implemented by hand (no external
 * JSON library) to keep the APK small and fully offline-buildable.
 *
 * Strictness: RFC 8259-compliant number grammar (leading zeros, "1.", ".5",
 * bare '+' are rejected); duplicate object keys are accepted with last-wins,
 * matching common JSON library behavior seen on real streams.
 *
 * Safety: the parser enforces a maximum nesting depth and a total node
 * budget so a malicious or broken provider payload cannot blow the stack or
 * allocate unbounded memory. Unpaired UTF-16 surrogates are tolerated on
 * input but normalized to U+FFFD, since lone surrogates cannot be
 * represented in valid JSON output.
 */
object WireJson {

    /** Matches the global parser depth plan; small enough to keep recursion bounded. */
    const val MAX_DEPTH = 512

    /** Default cap on total JSON nodes parsed from a single payload. */
    const val DEFAULT_MAX_NODES = 100_000

    /** Parses the complete [text] as a single JSON value; trailing content is an error. */
    fun parse(text: String, maxNodes: Int = DEFAULT_MAX_NODES): JsonValue {
        val reader = Reader(text, maxNodes)
        val value = reader.parseValue(0)
        reader.skipWhitespace()
        if (!reader.atEnd()) throw WireJsonException("Trailing content after top-level value at offset ${reader.index}")
        return value
    }

    /** Serializes [value] as compact JSON (no whitespace). */
    fun write(value: JsonValue): String {
        val sb = StringBuilder()
        writeValue(sb, value, 0)
        return sb.toString()
    }

    /**
     * Maps a provider-neutral [JsonSchema] to its lowercase JSON Schema form
     * (the dialect OpenAI function-calling and Gemini's OpenAPI subset both
     * accept). Object schemas render `additionalProperties: false` unless the
     * schema explicitly allows them, so providers stay in spec-compliant mode.
     *
     * @param allowAdditionalProperties when false the `additionalProperties`
     * key is never emitted. The OpenAI-compatible dialect uses this to stay in
     * spec-compliant mode; the Gemini dialect passes false because Gemini's
     * `functionDeclarations` parameters reject the keyword outright.
     */
    fun renderSchema(schema: JsonSchema, allowAdditionalProperties: Boolean = true): JsonValue.ObjectValue {
        val fields = LinkedHashMap<String, JsonValue>()
        fields["type"] = JsonValue.StringValue(schema.type.wireName())
        if (schema.properties.isNotEmpty()) {
            val properties = LinkedHashMap<String, JsonValue>()
            for ((name, sub) in schema.properties) properties[name] = renderSchema(sub, allowAdditionalProperties)
            fields["properties"] = JsonValue.ObjectValue(properties)
        }
        if (schema.required.isNotEmpty()) {
            fields["required"] = JsonValue.ArrayValue(schema.required.map { JsonValue.StringValue(it) })
        }
        schema.items?.let { fields["items"] = renderSchema(it, allowAdditionalProperties) }
        schema.enumValues?.takeIf { it.isNotEmpty() }?.let { fields["enum"] = JsonValue.ArrayValue(it.toList()) }
        schema.minLength?.let { fields["minLength"] = JsonValue.NumberValue(BigDecimal(it)) }
        schema.maxLength?.let { fields["maxLength"] = JsonValue.NumberValue(BigDecimal(it)) }
        schema.minimum?.let { fields["minimum"] = JsonValue.NumberValue(it) }
        schema.maximum?.let { fields["maximum"] = JsonValue.NumberValue(it) }
        if (allowAdditionalProperties && !schema.allowAdditionalProperties) {
            fields["additionalProperties"] = JsonValue.BooleanValue(false)
        }
        return JsonValue.ObjectValue(fields)
    }

    /**
     * Gemini-specific schema converter. Gemini's native function-calling
     * schema (`tools[].functionDeclarations[].parameters`) uses the OpenAPI
     * subset and rejects the JSON-Schema keyword `additionalProperties` with an
     * HTTP 400 ("Unknown name \"additionalProperties\" ... in 'tools[0]...'").
     * This variant therefore never emits that key at the root parameters schema
     * or at any nested level (object properties, array items, deeper). All other
     * supported keywords (type, properties, required, items, enum, bounds) are
     * preserved. Shared [JsonSchema] instances are never mutated.
     */
    fun renderGeminiSchema(schema: JsonSchema): JsonValue.ObjectValue = renderSchema(schema, allowAdditionalProperties = false)

    private fun JsonType.wireName(): String = when (this) {
        JsonType.STRING -> "string"
        JsonType.NUMBER -> "number"
        JsonType.INTEGER -> "integer"
        JsonType.BOOLEAN -> "boolean"
        JsonType.OBJECT -> "object"
        JsonType.ARRAY -> "array"
        JsonType.NULL -> "null"
    }

    // ------------------------------------------------------------------
    // Typed accessors used by adapters when reading wire payloads.
    // Wrong-shape fields return null (or throw for as*), never coerce.
    // ------------------------------------------------------------------

    fun JsonValue.asObject(): JsonValue.ObjectValue {
        if (this !is JsonValue.ObjectValue) throw WireJsonException("Expected JSON object but found ${typeName()}")
        return this
    }

    fun JsonValue.asArray(): JsonValue.ArrayValue {
        if (this !is JsonValue.ArrayValue) throw WireJsonException("Expected JSON array but found ${typeName()}")
        return this
    }

    fun JsonValue.asString(): String {
        if (this !is JsonValue.StringValue) throw WireJsonException("Expected JSON string but found ${typeName()}")
        return value
    }

    fun JsonValue.stringOrNull(): String? = (this as? JsonValue.StringValue)?.value

    fun JsonValue.boolOrNull(): Boolean? = (this as? JsonValue.BooleanValue)?.value

    fun JsonValue.numberOrNull(): BigDecimal? = (this as? JsonValue.NumberValue)?.value

    fun JsonValue.longOrNull(): Long? =
        (this as? JsonValue.NumberValue)?.value?.takeIf { it.stripTrailingZeros().scale() <= 0 }?.toLong()

    fun JsonValue.intOrNull(): Int? = longOrNull()?.toInt()

    fun JsonValue.ObjectValue.stringField(key: String): String? = fields[key]?.stringOrNull()

    fun JsonValue.ObjectValue.boolField(key: String): Boolean? = fields[key]?.boolOrNull()

    fun JsonValue.ObjectValue.numberField(key: String): BigDecimal? = fields[key]?.numberOrNull()

    fun JsonValue.ObjectValue.longField(key: String): Long? = fields[key]?.longOrNull()

    fun JsonValue.ObjectValue.intField(key: String): Int? = fields[key]?.intOrNull()

    fun JsonValue.ObjectValue.arrayField(key: String): List<JsonValue> = fields[key]?.asArray()?.values ?: emptyList()

    fun JsonValue.ObjectValue.objectField(key: String): JsonValue.ObjectValue? = fields[key] as? JsonValue.ObjectValue

    private fun JsonValue.typeName(): String = when (this) {
        is JsonValue.ObjectValue -> "object"
        is JsonValue.ArrayValue -> "array"
        is JsonValue.StringValue -> "string"
        is JsonValue.NumberValue -> "number"
        is JsonValue.BooleanValue -> "boolean"
        JsonValue.NullValue -> "null"
    }

    // ------------------------------------------------------------------
    // Writer
    // ------------------------------------------------------------------

    private fun writeValue(sb: StringBuilder, value: JsonValue, depth: Int) {
        if (depth > MAX_DEPTH) throw WireJsonException("Maximum nesting depth exceeded while writing JSON")
        when (value) {
            is JsonValue.NullValue -> sb.append("null")
            is JsonValue.BooleanValue -> sb.append(if (value.value) "true" else "false")
            is JsonValue.NumberValue -> sb.append(value.value.toString())
            is JsonValue.StringValue -> writeString(sb, value.value)
            is JsonValue.ArrayValue -> {
                sb.append('[')
                value.values.forEachIndexed { i, item ->
                    if (i > 0) sb.append(',')
                    writeValue(sb, item, depth + 1)
                }
                sb.append(']')
            }
            is JsonValue.ObjectValue -> {
                sb.append('{')
                var first = true
                for ((key, item) in value.fields) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, key)
                    sb.append(':')
                    writeValue(sb, item, depth + 1)
                }
                sb.append('}')
            }
        }
    }

    private fun writeString(sb: StringBuilder, value: String) {
        sb.append('"')
        for (c in value) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c == '\b' -> sb.append("\\b")
                c == '' -> sb.append("\\f")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        sb.append('"')
    }

    // ------------------------------------------------------------------
    // Parser (strict, budgeted recursive descent)
    // ------------------------------------------------------------------

    private class Reader(private val text: String, private val maxNodes: Int) {
        var index = 0
        private var nodeCount = 0

        fun atEnd(): Boolean = index >= text.length

        fun skipWhitespace() {
            while (index < text.length) {
                when (text[index]) {
                    ' ', '\t', '\n', '\r' -> index++
                    else -> return
                }
            }
        }

        private fun fail(message: String): Nothing = throw WireJsonException("$message at offset $index")

        private fun expect(c: Char) {
            if (atEnd() || text[index] != c) fail("Expected '$c'")
            index++
        }

        fun parseValue(depth: Int): JsonValue {
            if (++nodeCount > maxNodes) fail("JSON node budget exceeded")
            if (depth > MAX_DEPTH) fail("Maximum JSON nesting depth exceeded")
            skipWhitespace()
            if (atEnd()) fail("Unexpected end of input")
            return when (text[index]) {
                '{' -> parseObject(depth)
                '[' -> parseArray(depth)
                '"' -> JsonValue.StringValue(parseString())
                't' -> { expectLiteral("true"); JsonValue.BooleanValue(true) }
                'f' -> { expectLiteral("false"); JsonValue.BooleanValue(false) }
                'n' -> { expectLiteral("null"); JsonValue.NullValue }
                else -> parseNumber()
            }
        }

        private fun expectLiteral(literal: String) {
            if (!text.startsWith(literal, index)) fail("Invalid literal")
            index += literal.length
        }

        private fun parseObject(depth: Int): JsonValue {
            expect('{')
            val fields = LinkedHashMap<String, JsonValue>()
            skipWhitespace()
            if (!atEnd() && text[index] == '}') {
                index++
                return JsonValue.ObjectValue(fields)
            }
            while (true) {
                skipWhitespace()
                if (atEnd()) fail("Unterminated object")
                if (text[index] != '"') fail("Expected object key")
                val key = parseString()
                skipWhitespace()
                expect(':')
                fields[key] = parseValue(depth + 1)
                skipWhitespace()
                if (atEnd()) fail("Unterminated object")
                when (text[index]) {
                    ',' -> index++
                    '}' -> { index++; return JsonValue.ObjectValue(fields) }
                    else -> fail("Expected ',' or '}' in object")
                }
            }
        }

        private fun parseArray(depth: Int): JsonValue {
            expect('[')
            val values = ArrayList<JsonValue>()
            skipWhitespace()
            if (!atEnd() && text[index] == ']') {
                index++
                return JsonValue.ArrayValue(values)
            }
            while (true) {
                values.add(parseValue(depth + 1))
                skipWhitespace()
                if (atEnd()) fail("Unterminated array")
                when (text[index]) {
                    ',' -> index++
                    ']' -> { index++; return JsonValue.ArrayValue(values) }
                    else -> fail("Expected ',' or ']' in array")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (atEnd()) fail("Unterminated string")
                val c = text[index]
                when {
                    c == '"' -> {
                        index++
                        return normalizeSurrogates(sb)
                    }
                    c == '\\' -> {
                        if (index + 1 >= text.length) fail("Unterminated escape sequence")
                        when (val e = text[index + 1]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> sb.append(parseUnicodeEscape(index + 2))
                            else -> fail("Invalid escape '\\$e'")
                        }
                        index += if (text[index + 1] == 'u') 6 else 2
                    }
                    c < ' ' -> fail("Unescaped control character in string")
                    else -> {
                        sb.append(c)
                        index++
                    }
                }
            }
        }

        private fun parseUnicodeEscape(start: Int): Char {
            var code = 0
            for (i in start until start + 4) {
                if (i >= text.length) fail("Truncated unicode escape")
                code = code shl 4
                when (val c = text[i]) {
                    in '0'..'9' -> code += c - '0'
                    in 'a'..'f' -> code += c - 'a' + 10
                    in 'A'..'F' -> code += c - 'A' + 10
                    else -> fail("Invalid hex digit in unicode escape")
                }
            }
            return code.toChar()
        }

        /** Lone surrogates are tolerated on input but normalized to U+FFFD. */
        private fun normalizeSurrogates(sb: StringBuilder): String {
            var i = 0
            while (i < sb.length) {
                val c = sb[i]
                if (c.isHighSurrogate()) {
                    if (i + 1 < sb.length && sb[i + 1].isLowSurrogate()) i += 2 else sb[i] = ''
                } else if (c.isLowSurrogate()) {
                    sb[i] = ''
                } else {
                    i++
                }
            }
            return sb.toString()
        }

        private fun parseNumber(): JsonValue {
            val start = index
            if (!atEnd() && text[index] == '-') index++
            if (atEnd()) fail("Invalid number")
            when (text[index]) {
                '0' -> index++
                in '1'..'9' -> while (!atEnd() && text[index] in '0'..'9') index++
                else -> fail("Invalid number")
            }
            if (!atEnd() && text[index] == '.') {
                index++
                if (atEnd() || text[index] !in '0'..'9') fail("Invalid number")
                while (!atEnd() && text[index] in '0'..'9') index++
            }
            if (!atEnd() && (text[index] == 'e' || text[index] == 'E')) {
                index++
                if (!atEnd() && (text[index] == '+' || text[index] == '-')) index++
                if (atEnd() || text[index] !in '0'..'9') fail("Invalid number")
                while (!atEnd() && text[index] in '0'..'9') index++
            }
            val slice = text.substring(start, index)
            return try {
                JsonValue.NumberValue(BigDecimal(slice))
            } catch (_: NumberFormatException) {
                throw WireJsonException("Invalid number '$slice' at offset $start")
            }
        }
    }
}

