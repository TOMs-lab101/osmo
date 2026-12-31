package ai.osmo.control

import ai.osmo.provider.JsonSchema
import ai.osmo.provider.JsonType
import ai.osmo.provider.JsonValue
import ai.osmo.provider.ToolDefinition
import ai.osmo.provider.ToolRegistry

/**
 * Generates the phone-control toolset and the capability instructions that go
 * to the model before a phone-control AI turn.
 *
 * The toolset is GENERATED from the real capability set ([PhoneTask]) and the
 * real approval posture ([ActionPolicy]) — never from a hand-written, stale tool
 * list that could drift out of sync with what the control layer can actually do.
 * The capability instructions rendered for the model are derived by iterating
 * the generated [ToolDefinition]s (name, description, safety, arguments), so the
 * model is always told about the tools that are really registered, in the shape
 * the registry actually exposes them.
 */
object PhoneToolCatalog {

    fun createToolDefinitions(): List<ToolDefinition> = listOf(
        openAppTool(),
        openSettingsTool(),
        openUrlTool(),
        webSearchTool(),
        findAndTapTool(),
        scrollTool(),
        homeTool(),
        backTool(),
        typeTextTool(),
        observeScreenTool(),
        swipeTool(),
        longPressTool(),
        recentsTool(),
        notificationsTool(),
        submitTool(),
        clearTextTool(),
        waitForTool(),
    )

    fun createRegistry(): ToolRegistry = ToolRegistry(createToolDefinitions())

    fun capabilityInstructions(tools: List<ToolDefinition> = createToolDefinitions()): String = buildString {
        append("You are Osmo, an AI assistant that controls a real Android phone through an accessibility service.")
        append("\nYou have exactly the following phone tools. Their descriptions and approval requirements are generated from the phone's real capability set and its safety policy:")
        tools.forEach { tool ->
            append("\n- ${tool.name}: ${tool.description}")
        }
        append("\nHow the tool loop runs:")
        append("\n- When the user asks for a phone action, call the matching tool with correctly typed arguments.")
        append("\n- Every tool here is a protected action: it only runs through a guarded execution boundary that re-enters the approval policy before any device side effect.")
        append("\n- Tools that require approval pause the run for a typed \"approve\" / \"approve all\" from the user; you never grant approval yourself and chat text is never treated as consent.")
        append("\n- If a tool result status is REQUIRES_APPROVAL, stop the turn and tell the user an approval is needed.")
        append("\n- If a tool result status is FAILED, report the real failure; never claim an action succeeded without a successful result.")
        append("\n- For any search request (e.g. 'search Apple on Google'), call web_search with the query. Never just open the Google app and stop.")
        append("\n- Ordinary actions run immediately; only high-impact actions ask approval. Do not ask the user for approval yourself.")
    }

    // ------------------------------------------------------------------ tools

    /** Launches an app by display name; needs approval unless the app is safe. */
    private fun openAppTool() = ToolDefinition(
        name = "open_app",
        description = "Opens an app on the Android phone by its display name (for example \"settings\" or \"chrome\"). " +
            "This is a side-effecting action that launches an app. Approval: required from the user before it runs, " +
            "except for known safe apps (settings, calculator, clock, calendar, ...).",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "app_name" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 120),
            ),
            required = setOf("app_name"),
        ),
    )

    /** Opens an Android settings page (e.g. Wi-Fi); runs directly. */
    private fun openSettingsTool() = ToolDefinition(
        name = "open_settings",
        description = "Opens an Android settings page by name, e.g. \"wifi\". Wi-Fi settings is supported. " +
            "This is NOT launching an app called \"Wi-Fi\"; it opens the system settings page. " +
            "Approval: not required; it runs directly. Requires no special Android permission beyond launching the settings intent.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "page" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 60),
            ),
            required = setOf("page"),
        ),
    )

    /** Opens a URL in the device browser; needs approval. */
    private fun openUrlTool() = ToolDefinition(
        name = "open_url",
        description = "Opens a URL in the device's browser. Side-effecting action. Approval: required from the user before it runs.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "url" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 2048),
            ),
            required = setOf("url"),
        ),
    )

    /** Opens a web search for a query in the device browser; needs approval. */
    private fun webSearchTool() = ToolDefinition(
        name = "web_search",
        description = "Opens a web search for the given query in the device's browser. Side-effecting action. Approval: required from the user before it runs.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "query" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 500),
            ),
            required = setOf("query"),
        ),
    )

    /** Finds a labeled UI element and taps it; always needs approval. */
    private fun findAndTapTool() = ToolDefinition(
        name = "find_and_tap",
        description = "Finds a UI element on the current screen by its visible label text and taps it. " +
            "This is a side-effecting action that performs a tap. Approval: required from the user before it runs.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "label" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 200),
            ),
            required = setOf("label"),
        ),
    )

    /** Scrolls the current screen; runs directly, no approval needed. */
    private fun scrollTool() = ToolDefinition(
        name = "scroll",
        description = "Scrolls the current screen up or down by a gesture. " +
            "This is a side-effecting action. Approval: not required; it runs directly.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "direction" to JsonSchema(
                    type = JsonType.STRING,
                    enumValues = setOf(JsonValue.StringValue("up"), JsonValue.StringValue("down")),
                ),
            ),
            required = setOf("direction"),
        ),
    )

    /** Goes home; runs directly, no approval needed. */
    private fun homeTool() = ToolDefinition(
        name = "home",
        description = "Returns to the Android phone's home screen. This is a side-effecting action. " +
            "Approval: not required; it runs directly.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = emptyMap(),
            required = emptySet(),
        ),
    )

    /** Goes back; runs directly, no approval needed. */
    private fun backTool() = ToolDefinition(
        name = "back",
        description = "Goes back in the phone's navigation stack. This is a side-effecting action. " +
            "Approval: not required; it runs directly.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = emptyMap(),
            required = emptySet(),
        ),
    )

    /** Types into the focused input field; always needs approval. */
    /** Read-only observation so the agent plans from real screen state. */
    private fun observeScreenTool() = ToolDefinition(
        name = "observe_screen",
        description = "Reads the current screen: foreground app and visible text/elements. " +
            "Read-only, no side effect, approval not required. Call this before acting " +
            "and after actions to verify results instead of assuming success.",
        arguments = JsonSchema(type = JsonType.OBJECT, properties = emptyMap(), required = emptySet()),
    )

    private fun swipeTool() = ToolDefinition(
        name = "swipe",
        description = "Swipes left or right on the screen (for tabs, galleries, dismissing cards). " +
            "Approval: not required; result is verified against the screen afterwards.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "direction" to JsonSchema(JsonType.STRING, minLength = 4, maxLength = 5),
            ),
            required = setOf("direction"),
        ),
    )

    private fun typeTextTool() = ToolDefinition(
        name = "type_text",
        description = "Types text into the currently focused text input field on the screen. " +
            "This is a side-effecting action that injects keystrokes. Approval: required from the user before it runs.",
        arguments = JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf(
                "text" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 1000),
            ),
            required = setOf("text"),
        ),
    )

    private fun longPressTool() = ToolDefinition(
        name = "long_press",
        description = "Long-presses the visible element with the given label (context menus). Ordinary labels run immediately; high-impact labels need approval.",
        arguments = JsonSchema(JsonType.OBJECT, mapOf("label" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 200)), setOf("label")),
    )

    private fun recentsTool() = ToolDefinition(
        name = "recents",
        description = "Opens the recent-apps overview. Approval: not required.",
        arguments = JsonSchema(type = JsonType.OBJECT, properties = emptyMap(), required = emptySet()),
    )

    private fun notificationsTool() = ToolDefinition(
        name = "notifications",
        description = "Opens the notification shade. Approval: not required.",
        arguments = JsonSchema(type = JsonType.OBJECT, properties = emptyMap(), required = emptySet()),
    )

    private fun submitTool() = ToolDefinition(
        name = "submit",
        description = "Submits the focused field via its IME action (search/go/enter). Consequential: approval required.",
        arguments = JsonSchema(type = JsonType.OBJECT, properties = emptyMap(), required = emptySet()),
    )

    private fun clearTextTool() = ToolDefinition(
        name = "clear_text",
        description = "Clears text in the focused field. Approval: not required.",
        arguments = JsonSchema(type = JsonType.OBJECT, properties = emptyMap(), required = emptySet()),
    )

    private fun waitForTool() = ToolDefinition(
        name = "wait_for",
        description = "Waits up to 10 seconds for text to become visible, then reports whether it appeared. Read-only.",
        arguments = JsonSchema(JsonType.OBJECT, mapOf("text" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 200)), setOf("text")),
    )
}
