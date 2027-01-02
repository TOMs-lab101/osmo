package ai.osmo.routing

import ai.osmo.provider.ModelIdentity

/** What a task needs from a model. One model rarely covers all of these. */
enum class Capability {
    TEXT, VOICE_INPUT, VOICE_OUTPUT, VISION, IMAGE, VIDEO, CODING, AGENT_EXECUTION,
}

enum class RoutingPreference { BEST_QUALITY, BALANCED, LOWEST_COST, FASTEST, FREE_FIRST }

enum class FreeTierStatus { VERIFIED_FREE, LIMITED_FREE_QUOTA, PAID, UNKNOWN }

/**
 * One routable model. Capability flags are tri-state where discovery is
 * incomplete: null means unknown, and unknown never satisfies a hard
 * requirement (e.g. agent tool calling).
 */
data class ModelRegistryEntry(
    val identity: ModelIdentity,
    val capabilities: Set<Capability>,
    val supportsToolCalling: Boolean? = null,
    val supportsStreaming: Boolean? = null,
    val supportsStructuredOutput: Boolean? = null,
    val contextTokens: Long? = null,
    val freeTier: FreeTierStatus = FreeTierStatus.UNKNOWN,
    /** Relative hints only (lower = cheaper/faster); null = unknown. */
    val costRank: Int? = null,
    val latencyRank: Int? = null,
    val qualityRank: Int? = null,
    val healthy: Boolean = true,
)

data class RoutingRequest(
    val required: Set<Capability>,
    val preference: RoutingPreference = RoutingPreference.BALANCED,
    val preferredProviderIds: List<String> = emptyList(),
    /** Manual override: when set and compatible, it always wins. */
    val override: ModelIdentity? = null,
)

sealed interface RoutingDecision {
    data class Selected(val entry: ModelRegistryEntry, val reason: String) : RoutingDecision
    data class NoCompatibleModel(val required: Set<Capability>, val detail: String) : RoutingDecision
}

/**
 * Pure, testable model selection. Fallback is explicit: callers pass the set
 * of identities that already failed this task, and the router picks the next
 * compatible model or reports that none exists. It never silently downgrades
 * to a model missing a required capability.
 */
object ModelRouter {

    fun select(
        registry: List<ModelRegistryEntry>,
        request: RoutingRequest,
        failed: Set<ModelIdentity> = emptySet(),
    ): RoutingDecision {
        val compatible = registry.filter { entry ->
            entry.healthy &&
                entry.identity !in failed &&
                entry.capabilities.containsAll(request.required) &&
                (Capability.AGENT_EXECUTION !in request.required || entry.supportsToolCalling == true)
        }
        if (compatible.isEmpty()) {
            return RoutingDecision.NoCompatibleModel(
                request.required,
                "No healthy model covers ${request.required} " +
                    if (Capability.AGENT_EXECUTION in request.required) "with verified tool calling." else ".",
            )
        }
        request.override?.let { override ->
            compatible.firstOrNull { it.identity == override }?.let {
                return RoutingDecision.Selected(it, "Manual override")
            }
        }
        val preferred = compatible.filter { it.identity.providerId.value in request.preferredProviderIds }
        val pool = preferred.ifEmpty { compatible }
        val chosen = when (request.preference) {
            RoutingPreference.BEST_QUALITY -> pool.minWithOrNull(compareBy({ it.qualityRank ?: Int.MAX_VALUE }))
            RoutingPreference.LOWEST_COST -> pool.minWithOrNull(compareBy({ it.costRank ?: Int.MAX_VALUE }))
            RoutingPreference.FASTEST -> pool.minWithOrNull(compareBy({ it.latencyRank ?: Int.MAX_VALUE }))
            RoutingPreference.FREE_FIRST -> pool.minWithOrNull(
                compareBy({ freeRank(it.freeTier) }, { it.costRank ?: Int.MAX_VALUE }),
            )
            RoutingPreference.BALANCED -> pool.minWithOrNull(
                compareBy({ (it.costRank ?: 50) + (it.latencyRank ?: 50) + (it.qualityRank ?: 50) }),
            )
        } ?: pool.first()
        val reason = buildString {
            append("Covers ${request.required}")
            if (preferred.isNotEmpty()) append("; preferred provider")
            if (failed.isNotEmpty()) append("; fallback after ${failed.size} failure(s)")
            append("; preference ${request.preference}")
        }
        return RoutingDecision.Selected(chosen, reason)
    }

    private fun freeRank(status: FreeTierStatus): Int = when (status) {
        FreeTierStatus.VERIFIED_FREE -> 0
        FreeTierStatus.LIMITED_FREE_QUOTA -> 1
        FreeTierStatus.UNKNOWN -> 2
        FreeTierStatus.PAID -> 3
    }
}

/**
 * Known OpenAI-compatible endpoints users can add without typing URLs.
 * Pricing/free-tier is deliberately UNKNOWN here: it changes often and must
 * be verified against the provider before being shown as free.
 */
data class ProviderPreset(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val notes: String,
)

object ProviderPresets {
    val all: List<ProviderPreset> = listOf(
        ProviderPreset("openai", "OpenAI", "https://api.openai.com/v1", "Native-quality tool calling; paid."),
        ProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "Aggregator; pick from discovered models, some free variants exist."),
        ProviderPreset("nvidia-nim", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "Hosted NIM models; check current access terms."),
        ProviderPreset("groq", "Groq", "https://api.groq.com/openai/v1", "Very fast inference; rate limits apply."),
        ProviderPreset("cerebras", "Cerebras", "https://api.cerebras.ai/v1", "Fast inference; check current limits."),
        ProviderPreset("together", "Together AI", "https://api.together.xyz/v1", "Open models; paid with trial credits historically."),
        ProviderPreset("fireworks", "Fireworks AI", "https://api.fireworks.ai/inference/v1", "Open models; check current pricing."),
        ProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com", "Strong coding/reasoning; paid."),
        ProviderPreset("mistral", "Mistral", "https://api.mistral.ai/v1", "European provider; check tiers."),
        ProviderPreset("huggingface", "Hugging Face", "https://router.huggingface.co/v1", "Inference router; model-dependent."),
        ProviderPreset("github-models", "GitHub Models", "https://models.github.ai/inference", "Uses GitHub token; rate-limited."),
    )
}


/** Conservative known-vision model families; unknown models are never assumed vision-capable. */
fun knownVisionModel(modelId: String): Boolean {
    val id = modelId.lowercase()
    return listOf(
        "gpt-4o", "gpt-4.1", "gpt-5", "o3", "o4",
        "claude-3", "claude-sonnet", "claude-opus", "claude-haiku-4", "claude-fable",
        "gemini", "qwen2-vl", "qwen2.5-vl", "qwen-vl", "llama-3.2-vision", "llama-4",
        "pixtral", "mistral-small-3", "internvl", "glm-4v", "kimi-vl",
    ).any { id.contains(it) }
}
