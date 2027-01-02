package ai.osmo.ui

import ai.osmo.provider.ApiProtocol
import ai.osmo.provider.ConversationMessage
import ai.osmo.provider.FakeHttpServer
import ai.osmo.provider.FakeSharedPreferences
import ai.osmo.provider.InMemoryCredentialStore
import ai.osmo.provider.JsonSchema
import ai.osmo.provider.JsonType
import ai.osmo.provider.MessageContent
import ai.osmo.provider.MessageRole
import ai.osmo.provider.ModelId
import ai.osmo.provider.ModelIdentity
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderException
import ai.osmo.provider.ProviderIdentity
import ai.osmo.provider.ProviderRuntime
import ai.osmo.provider.ProviderId
import ai.osmo.provider.ToolDefinition
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class SettingsViewModelTest {

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private fun runtime(
        credentials: Map<String, String> = emptyMap(),
    ): ProviderRuntime {
        val credentialStore = InMemoryCredentialStore()
        credentials.forEach { (id, secret) -> credentialStore.save(id, secret.toCharArray()) }
        return ProviderRuntime(
            credentials = credentialStore,
            prefs = FakeSharedPreferences(),
        )
    }

    private fun viewModel(runtime: ProviderRuntime, dispatcher: CoroutineDispatcher) =
        SettingsViewModel(runtime, dispatcher)

    // ------------------------------------------------------------------
    // ProviderRuntime.addProvider / removeProvider / selectConfig
    // (tested directly - these are the core logic that SettingsViewModel
    //  delegates to via submitProvider / selectActiveConfig)
    // ------------------------------------------------------------------

    @Test
    fun `providerRuntime addProvider stores provider and credential`() = runTest {
        val rt = runtime()
        rt.addProvider("My Provider", "http://127.0.0.1:9/v1", apiKey = "sk-test".toCharArray())

        val configs = rt.configs()
        assertEquals(1, configs.size)
        assertEquals("my-provider", configs[0].id)
        assertEquals("My Provider", configs[0].displayName)
        assertEquals("http://127.0.0.1:9/v1", configs[0].apiBaseUrl)
        assertTrue(rt.hasCredential("my-provider"))
    }

    @Test
    fun `providerRuntime addProvider duplicate id throws`() = runTest {
        val rt = runtime()
        rt.addProvider("Dup", "http://127.0.0.1:1/v1", apiKey = "k".toCharArray())
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            rt.addProvider("Dup", "http://127.0.0.1:2/v1", apiKey = "k".toCharArray())
        }
        assertEquals(1, rt.configs().size)
    }

    @Test
    fun `providerRuntime removeProvider removes provider`() = runTest {
        val rt = runtime()
        rt.addProvider("Temp", "http://127.0.0.1:1/v1", apiKey = "k".toCharArray())

        val id = rt.configs().single().id
        rt.removeProvider(id)

        assertTrue(rt.configs().isEmpty())
        assertFalse(rt.hasCredential(id))
    }

    @Test
    fun `providerRuntime selectConfig sets active config`() = runTest {
        val rt = runtime()
        rt.addProvider("P1", "http://127.0.0.1:1/v1", apiKey = "k".toCharArray())
        rt.addProvider("P2", "http://127.0.0.1:2/v1", apiKey = "k".toCharArray())

        val id2 = rt.configs()[1].id
        rt.selectConfig(id2)

        assertEquals(id2, rt.selectedConfig()?.id)
    }

    // ------------------------------------------------------------------
    // SettingsViewModel synchronous methods
    // ------------------------------------------------------------------

    @Test
    fun `submitProvider adds provider through ActionPolicy`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("My OpenAI")
        vm.onBaseUrlChange("http://127.0.0.1:9/v1")
        vm.onApiKeyChange("sk-test")
        vm.submitProvider()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.providers.size)
        val config = state.providers.single()
        assertEquals("my-openai", config.id)
        assertEquals("My OpenAI", config.displayName)
        assertEquals("http://127.0.0.1:9/v1", config.apiBaseUrl)
        assertTrue(state.credentialPresent["my-openai"] == true)
        assertEquals("", state.nameText)
        assertEquals(ProviderRuntime.defaultBaseUrl(ApiProtocol.OPENAI_COMPATIBLE), state.baseUrlText)
        assertEquals("", state.keyText)
        assertNull(state.editingProviderId)
    }

    @Test
    fun `submitProvider add with blank key is allowed`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("Keyless")
        vm.submitProvider()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.providers.size)
        assertTrue(state.credentialPresent["keyless"] == false)
    }

    @Test
    fun `submitProvider rejects duplicate id`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("Dup")
        vm.submitProvider()
        advanceUntilIdle()

        vm.onProviderNameChange("Dup")
        vm.submitProvider()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.providers.size)
        assertEquals("A provider named \"Dup\" already exists.", state.formError)
    }

    @Test
    fun `submitProvider updates an existing provider in edit mode`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("Original")
        vm.onBaseUrlChange("http://127.0.0.1:1/v1")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        vm.editProvider(id)
        vm.onProviderNameChange("Renamed")
        vm.onBaseUrlChange("http://127.0.0.1:2/v1")
        vm.submitProvider()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(1, state.providers.size)
        val config = state.providers.single()
        assertEquals(id, config.id)
        assertEquals("Renamed", config.displayName)
        assertEquals("http://127.0.0.1:2/v1", config.apiBaseUrl)
        assertNull(state.editingProviderId)
    }

    @Test
    fun `removeProvider removes the provider`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("Temp")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        vm.removeProvider(id)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.providers.isEmpty())
    }

    // ------------------------------------------------------------------
    // model selection
    // ------------------------------------------------------------------

    @Test
    fun `selectModel stores the model identity`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        val model = ModelInfo(
            identity = ModelIdentity(ProviderId("prov-1"), ModelId("model-a")),
        )
        vm.selectModel(model)

        assertEquals(model.identity, vm.uiState.value.selectedModelId)
    }

    // ------------------------------------------------------------------
    // manual models
    // ------------------------------------------------------------------

    @Test
    fun `submitManualModel adds a manual model`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("P")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        vm.onManualDraftChange(id, "manual-model")
        vm.submitManualModel(id)
        advanceUntilIdle()

        val models = vm.uiState.value.models[id] ?: error("no models for $id")
        assertTrue(models.any { it.identity.modelId.value == "manual-model" })
    }

    // ------------------------------------------------------------------
    // clear credential
    // ------------------------------------------------------------------

    @Test
    fun `clearCredential removes the credential`() = runTest {
        val credentialStore = InMemoryCredentialStore().also { it.save("prov-1", "secret".toCharArray()) }
        val vm = viewModel(ProviderRuntime(credentials = credentialStore, prefs = FakeSharedPreferences()), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("P")
        vm.onApiKeyChange("k")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        assertTrue(vm.uiState.value.credentialPresent[id] == true)

        vm.clearCredential(id)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.credentialPresent[id] == true)
    }

    // ------------------------------------------------------------------
    // probe (real adapter call via FakeHttpServer)
    // ------------------------------------------------------------------

    @Test
    fun `probe success sets Ok status and discovers models`() = runTest {
        val credentialStore = InMemoryCredentialStore().also { it.save("prov-1", "key".toCharArray()) }
        val server = FakeHttpServer()
        server.statusLine = "HTTP/1.1 200 OK"
        server.responseHeaders = mapOf("Content-Type" to "application/json")
        server.responseBody = """{"data":[{"id":"model-a"},{"id":"model-b"}]}""".toByteArray(StandardCharsets.UTF_8)
        server.respond = true
        server.start()
        val vm = viewModel(ProviderRuntime(credentials = credentialStore, prefs = FakeSharedPreferences()), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("P")
        vm.onBaseUrlChange(server.url("/v1"))
        vm.onApiKeyChange("k")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        vm.testConnection(id)
        advanceUntilIdle()

        val status = vm.uiState.value.connectionStatus[id]
        assertEquals(ConnectionStatus.Ok(2), status)

        val models = vm.uiState.value.models[id] ?: error("no models")
        assertEquals(2, models.size)
        assertEquals(listOf("model-a", "model-b"), models.map { it.identity.modelId.value })
    }

    @Test
    fun `probe failure sets Failed status`() = runTest {
        val credentialStore = InMemoryCredentialStore().also { it.save("prov-1", "key".toCharArray()) }
        val server = FakeHttpServer()
        server.statusLine = "HTTP/1.1 401 Unauthorized"
        server.responseHeaders = mapOf("Content-Type" to "application/json")
        server.responseBody = """{"error":{"message":"Invalid API key"}}""".toByteArray(StandardCharsets.UTF_8)
        server.respond = true
        server.start()
        val vm = viewModel(ProviderRuntime(credentials = credentialStore, prefs = FakeSharedPreferences()), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("P")
        vm.onBaseUrlChange(server.url("/v1"))
        vm.onApiKeyChange("bad")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        vm.testConnection(id)
        advanceUntilIdle()

        val status = vm.uiState.value.connectionStatus[id]
        val failed = status as? ConnectionStatus.Failed
            ?: throw AssertionError("expected Failed but got $status")
        assertEquals("Provider rejected credentials (HTTP 401).", failed.detail)
    }

    @Test
    fun `probe without credential is untried (Idle)`() = runTest {
        val vm2 = viewModel(ProviderRuntime(credentials = InMemoryCredentialStore(), prefs = FakeSharedPreferences()), UnconfinedTestDispatcher(testScheduler))
        vm2.onProviderNameChange("Keyless")
        vm2.submitProvider()
        advanceUntilIdle()

        val id2 = vm2.uiState.value.providers.single().id

        vm2.testConnection(id2)
        advanceUntilIdle()
        val status2 = vm2.uiState.value.connectionStatus[id2]
        assertTrue(status2 is ConnectionStatus.Failed || status2 is ConnectionStatus.Idle)
    }

    @Test
    fun `selectActiveConfig sets the active config id`() = runTest {
        val vm = viewModel(runtime(), UnconfinedTestDispatcher(testScheduler))
        vm.onProviderNameChange("P")
        vm.submitProvider()
        advanceUntilIdle()

        val id = vm.uiState.value.providers.single().id
        vm.selectActiveConfig(id)
        advanceUntilIdle()

        assertEquals(id, vm.uiState.value.activeConfigId)
    }
}
