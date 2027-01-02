package ai.osmo.control

import ai.osmo.provider.JsonSchema
import ai.osmo.provider.JsonType
import ai.osmo.provider.JsonValue
import ai.osmo.provider.MessageContent
import ai.osmo.provider.ToolCallId
import ai.osmo.provider.ToolCallRequest
import ai.osmo.provider.ToolCallResult
import ai.osmo.provider.ToolDefinition
import ai.osmo.provider.ToolExecutionStatus
import ai.osmo.provider.ToolRegistry
import ai.osmo.provider.ToolSafety
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The P0 tool execution bridge: model-requested phone tasks must flow through
 * the real approval policy ([ActionPolicy]) and the real coordinator, so the
 * AI loop and the typed-command loop share one state machine.
 */
class ControlToolGatewayTest {

    private fun coordinator(session: FakeScreenSession) = ControlCoordinator(
        session = session,
        screenHeightProvider = { 2400 },
        sleeper = { },
        settleMs = 0,
        seekAttempts = 0,
        fgAttempts = 2,
    )

    private fun tapDefinition() = ToolRegistry(listOf(
        ToolDefinition(
            "find_and_tap",
            "Finds a UI element on the current screen by its visible label text and taps it.",
            JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf("label" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 200)),
                required = setOf("label"),
            ),
            safety = ToolSafety.PROTECTED_ACTION,
        ),
    )).find("find_and_tap")!!

    private fun tapCall(label: String) = ToolCallRequest(
        ToolCallId("call-1"),
        "find_and_tap",
        JsonValue.ObjectValue(mapOf("label" to JsonValue.StringValue(label))),
    )

    private fun homeDefinition() = ToolDefinition(
        "home",
        "Returns to the Android phone's home screen.",
        JsonSchema(type = JsonType.OBJECT, properties = emptyMap(), required = emptySet()),
    )

    private fun homeCall() = ToolCallRequest(ToolCallId("call-2"), "home", JsonValue.ObjectValue(emptyMap()))

    @Test
    fun `forbidden task is refused and nothing runs`() = runBlocking {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { TestTrees.node(children = listOf(TestTrees.row("Display"))) }
        }
        val coordinator = coordinator(session)
        val result = ControlToolGateway { coordinator }.execute(tapCall("Delete History"), tapDefinition())

        assertEquals(ToolExecutionStatus.FAILED, result.status)
        val text = result.content.filterIsInstance<MessageContent.Text>().joinToString { it.text }
        assertTrue(text.contains("refuse"))
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `approval requiring task parks the pending step and reports requires approval`() = runBlocking {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { TestTrees.node(children = listOf(TestTrees.row("Display"))) }
        }
        val coordinator = coordinator(session)
        val result = ControlToolGateway { coordinator }.execute(tapCall("Send"), tapDefinition())

        assertEquals(ToolExecutionStatus.REQUIRES_APPROVAL, result.status)
        val text = result.content.filterIsInstance<MessageContent.Text>().joinToString { it.text }
        assertTrue(text.contains("I need your approval"))
        // Nothing was dispatched while the step waits for typed approval.
        assertTrue(session.taps.isEmpty())
        assertTrue(coordinator.hasPending())
    }

    @Test
    fun `immediately permitted task runs and reports success`() = runBlocking {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            // Real Home changes the screen; simulate launcher appearing.
            var homePressed = false
            treeSupplier = {
                if (homePressed) TestTrees.node(children = listOf(TestTrees.row("Launcher")))
                else TestTrees.node(children = listOf(TestTrees.row("Display")))
            }
            onGoHome = { homePressed = true }
        }
        val coordinator = coordinator(session)
        val result = ControlToolGateway { coordinator }.execute(homeCall(), homeDefinition())

        assertEquals(ToolExecutionStatus.SUCCEEDED, result.status)
        assertTrue(result.content.isNotEmpty())
    }

    @Test
    fun `unmapped tool call is reported invalid without executing`() = runBlocking {
        val session = FakeScreenSession()
        val coordinator = coordinator(session)
        val result = ControlToolGateway { coordinator }.execute(
            ToolCallRequest(ToolCallId("call-3"), "not_a_real_tool", JsonValue.ObjectValue(emptyMap())),
            homeDefinition(),
        )
        assertEquals(ToolExecutionStatus.INVALID_ARGUMENTS, result.status)
        assertTrue(session.taps.isEmpty())
    }
}

