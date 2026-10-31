package ai.anibus.provider

import java.math.BigDecimal

/** Small provider-neutral schema model. Adapters serialize it to each provider's function schema. */
enum class JsonType { STRING, NUMBER, INTEGER, BOOLEAN, OBJECT, ARRAY, NULL }

data class JsonSchema(
    val type: JsonType,
    val properties: Map<String, JsonSchema> = emptyMap(),
    val required: Set<String> = emptySet(),
    val items: JsonSchema? = null,
    val enumValues: Set<JsonValue>? = null,
    val allowAdditionalProperties: Boolean = false,
    val minLength: Int? = null,
    val maxLength: Int? = null,
    val minimum: BigDecimal? = null,
    val maximum: BigDecimal? = null,
) {
    init {
        require(required.all(properties::containsKey)) { "Required keys must be declared properties" }
        require(minLength == null || minLength >= 0)
        require(maxLength == null || maxLength >= 0)
        require(minLength == null || maxLength == null || minLength <= maxLength)
        require(minimum == null || maximum == null || minimum <= maximum)
        require(type != JsonType.OBJECT || items == null)
        require(type == JsonType.OBJECT || properties.isEmpty() && required.isEmpty() && !allowAdditionalProperties)
        require(type == JsonType.ARRAY || items == null)
        require(type == JsonType.STRING || minLength == null && maxLength == null)
        require(type == JsonType.NUMBER || type == JsonType.INTEGER || minimum == null && maximum == null)
    }

    fun validate(value: JsonValue, path: String = "$"): List<String> {
        val errors = mutableListOf<String>()
        val matches = when (type) {
            JsonType.STRING -> value is JsonValue.StringValue
            JsonType.NUMBER -> value is JsonValue.NumberValue
            JsonType.INTEGER -> value is JsonValue.NumberValue && value.value.stripTrailingZeros().scale() <= 0
            JsonType.BOOLEAN -> value is JsonValue.BooleanValue
            JsonType.OBJECT -> value is JsonValue.ObjectValue
            JsonType.ARRAY -> value is JsonValue.ArrayValue
            JsonType.NULL -> value == JsonValue.NullValue
        }
        if (!matches) return listOf("$path must be ${type.name.lowercase()}")
        if (enumValues != null && value !in enumValues) errors += "$path is not an allowed value"
        when (value) {
            is JsonValue.StringValue -> {
                if (minLength != null && value.value.length < minLength) errors += "$path is shorter than $minLength"
                if (maxLength != null && value.value.length > maxLength) errors += "$path is longer than $maxLength"
            }
            is JsonValue.NumberValue -> {
                if (minimum != null && value.value < minimum) errors += "$path is below $minimum"
                if (maximum != null && value.value > maximum) errors += "$path is above $maximum"
            }
            is JsonValue.ObjectValue -> {
                required.filterNot(value.fields::containsKey).forEach { errors += "$path.$it is required" }
                if (!allowAdditionalProperties) (value.fields.keys - properties.keys).forEach { errors += "$path.$it is not allowed" }
                for ((key, item) in value.fields) properties[key]?.let { errors += it.validate(item, "$path.$key") }
            }
            is JsonValue.ArrayValue -> if (items != null) value.values.forEachIndexed { i, item -> errors += items.validate(item, "$path[$i]") }
            else -> Unit
        }
        return errors
    }
}

data class ToolDefinition(
    val name: String,
    val description: String,
    val arguments: JsonSchema,
    /** Side-effecting Android tools must opt into the P0 guarded execution boundary. */
    val safety: ToolSafety = ToolSafety.PROTECTED_ACTION,
) {
    init {
        require(name.matches(Regex("[A-Za-z][A-Za-z0-9_.-]{0,63}"))) { "Invalid tool name" }
        require(description.isNotBlank())
        require(arguments.type == JsonType.OBJECT) { "Tool arguments must be an object schema" }
    }
}

enum class ToolSafety { SIDE_EFFECT_FREE, PROTECTED_ACTION }

/** Single tool boundary used by the runtime. Phone-control implementations MUST delegate into P0 policy/coordinator. */
fun interface ToolExecutionGateway {
    suspend fun execute(call: ToolCallRequest, definition: ToolDefinition): ToolCallResult
}

class ToolRegistry(definitions: Collection<ToolDefinition>) {
    private val byName: Map<String, ToolDefinition>
    init {
        require(definitions.map { it.name }.distinct().size == definitions.size) { "Tool names must be unique" }
        byName = definitions.associateBy { it.name }
    }
    fun all(): List<ToolDefinition> = byName.values.toList()
    fun find(name: String): ToolDefinition? = byName[name]
    fun validate(call: ToolCallRequest): List<String> {
        val definition = byName[call.name] ?: return listOf("Unknown tool '${call.name}'")
        val complexityErrors = validateComplexity(call.arguments)
        return if (complexityErrors.isNotEmpty()) complexityErrors else definition.arguments.validate(call.arguments)
    }

    private fun validateComplexity(root: JsonValue): List<String> {
        val pending = java.util.ArrayDeque<Pair<JsonValue, Int>>()
        pending.add(root to 0)
        var nodes = 0
        while (pending.isNotEmpty()) {
            val (value, depth) = pending.removeLast()
            if (depth > MAX_ARGUMENT_DEPTH) return listOf("Tool arguments exceed the maximum nesting depth")
            if (++nodes > MAX_ARGUMENT_NODES) return listOf("Tool arguments exceed the maximum value count")
            when (value) {
                is JsonValue.ObjectValue -> {
                    if (value.fields.size > MAX_ARGUMENT_NODES) return listOf("Tool arguments exceed the maximum value count")
                    value.fields.values.forEach { pending.add(it to depth + 1) }
                }
                is JsonValue.ArrayValue -> {
                    if (value.values.size > MAX_ARGUMENT_NODES) return listOf("Tool arguments exceed the maximum value count")
                    value.values.forEach { pending.add(it to depth + 1) }
                }
                else -> Unit
            }
        }
        return emptyList()
    }

    private companion object {
        const val MAX_ARGUMENT_DEPTH = 32
        const val MAX_ARGUMENT_NODES = 10_000
    }
}
