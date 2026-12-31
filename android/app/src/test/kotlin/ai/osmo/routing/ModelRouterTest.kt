package ai.osmo.routing

import ai.osmo.provider.ModelId
import ai.osmo.provider.ModelIdentity
import ai.osmo.provider.ProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRouterTest {

    private fun entry(
        provider: String,
        model: String,
        caps: Set<Capability>,
        tools: Boolean? = null,
        free: FreeTierStatus = FreeTierStatus.UNKNOWN,
        cost: Int? = null,
        healthy: Boolean = true,
    ) = ModelRegistryEntry(
        identity = ModelIdentity(ProviderId(provider), ModelId(model)),
        capabilities = caps,
        supportsToolCalling = tools,
        freeTier = free,
        costRank = cost,
        healthy = healthy,
    )

    @Test
    fun `agent task requires verified tool calling`() {
        val registry = listOf(
            entry("a", "chat-only", setOf(Capability.TEXT, Capability.AGENT_EXECUTION), tools = null),
            entry("b", "agent", setOf(Capability.TEXT, Capability.AGENT_EXECUTION), tools = true),
        )
        val decision = ModelRouter.select(registry, RoutingRequest(setOf(Capability.AGENT_EXECUTION)))
        assertTrue(decision is RoutingDecision.Selected)
        assertEquals("agent", (decision as RoutingDecision.Selected).entry.identity.modelId.value)
    }

    @Test
    fun `no compatible model is reported, never downgraded`() {
        val registry = listOf(entry("a", "text", setOf(Capability.TEXT)))
        val decision = ModelRouter.select(registry, RoutingRequest(setOf(Capability.VISION)))
        assertTrue(decision is RoutingDecision.NoCompatibleModel)
    }

    @Test
    fun `fallback skips failed and unhealthy models`() {
        val first = entry("a", "m1", setOf(Capability.TEXT))
        val second = entry("b", "m2", setOf(Capability.TEXT))
        val sick = entry("c", "m3", setOf(Capability.TEXT), healthy = false)
        val decision = ModelRouter.select(
            listOf(first, second, sick),
            RoutingRequest(setOf(Capability.TEXT)),
            failed = setOf(first.identity),
        )
        assertEquals("m2", (decision as RoutingDecision.Selected).entry.identity.modelId.value)
    }

    @Test
    fun `free first prefers verified free`() {
        val paid = entry("a", "paid", setOf(Capability.TEXT), free = FreeTierStatus.PAID, cost = 1)
        val free = entry("b", "free", setOf(Capability.TEXT), free = FreeTierStatus.VERIFIED_FREE, cost = 9)
        val decision = ModelRouter.select(
            listOf(paid, free),
            RoutingRequest(setOf(Capability.TEXT), RoutingPreference.FREE_FIRST),
        )
        assertEquals("free", (decision as RoutingDecision.Selected).entry.identity.modelId.value)
    }

    @Test
    fun `manual override wins when compatible`() {
        val a = entry("a", "m1", setOf(Capability.TEXT), cost = 1)
        val b = entry("b", "m2", setOf(Capability.TEXT), cost = 9)
        val decision = ModelRouter.select(
            listOf(a, b),
            RoutingRequest(setOf(Capability.TEXT), RoutingPreference.LOWEST_COST, override = b.identity),
        )
        assertEquals("m2", (decision as RoutingDecision.Selected).entry.identity.modelId.value)
    }

    @Test
    fun `provider presets have https endpoints and unique ids`() {
        assertEquals(ProviderPresets.all.size, ProviderPresets.all.map { it.id }.toSet().size)
        assertTrue(ProviderPresets.all.all { it.baseUrl.startsWith("https://") })
    }
}
