package ai.anibus.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ai.anibus.control.TestTrees.node
import ai.anibus.control.TestTrees.row
import ai.anibus.control.TaskExecutor.Outcome

/**
 * P4 approval-binding tests: an approval is bound to the evidence captured
 * at pause time — the foreground app, the screen fingerprint, and an expiry
 * stamp — and a later "approve" only runs the step when all three still hold.
 *
 * Seeding the pending state goes through [runTasks] via reflection with an
 * empty raw text (which disables auto-grant), because any natural-language
 * input that contains the task label auto-grants the matching step and can
 * therefore never pause.
 */
class ControlCoordinatorTest {

    // --------------------------------------------------------------- helpers

    /**
     * Seeds a pending NEEDS_APPROVAL run by invoking the private runner
     * directly with a rawLower of "" so no auto-grant can fire. The ambient
     * [FakeScreenSession.foreground] / [FakeScreenSession.treeSupplier] MUST
     * already be set: runTasks reads both when binding the approval.
     */
    private fun seedPending(coordinator: ControlCoordinator, tasks: List<PhoneTask>) {
        val runTasks = ControlCoordinator::class.java.declaredMethods
            .first { it.name == "runTasks" && it.parameterTypes.size == 3 }
        runTasks.isAccessible = true
        runTasks.invoke(coordinator, tasks, "", false)
    }

    private fun coordinator(session: FakeScreenSession, clock: () -> Long) =
        ControlCoordinator(
            session = session,
            screenHeightProvider = { 2400 },
            sleeper = { },
            clock = clock,
            settleMs = 0,
            seekAttempts = 0,
            fgAttempts = 2,
        )

    // ----------------------------------------------------------------- tests

    @Test
    fun `a valid approve runs the paused step`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val coordinator = coordinator(session) { now }
        seedPending(coordinator, listOf(PhoneTask.FindAndTap("display")))

        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(
            turn.agentMessages.single()
                .contains("cannot see any visible change"),
        )
    }

    @Test
    fun `an approval older than the TTL is refused`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val coordinator = coordinator(session) { now }
        seedPending(coordinator, listOf(PhoneTask.FindAndTap("display")))

        // Default TTL is 120s; one millisecond past it expires the approval.
        now = ControlCoordinator.DEFAULT_APPROVAL_TTL_MS + 1
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(turn.agentMessages.single().contains("Too much time passed"))
        // Nothing was executed.
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval whose foreground app changed is refused`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val coordinator = coordinator(session) { now }
        seedPending(coordinator, listOf(PhoneTask.FindAndTap("display")))

        // Something else came up while the user read the approval request.
        session.foreground = "com.other.app"
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(
            turn.agentMessages.single()
                .contains("The app on top of the screen changed"),
        )
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval whose screen fingerprint changed is refused`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val coordinator = coordinator(session) { now }
        seedPending(coordinator, listOf(PhoneTask.FindAndTap("display")))

        // A different screen in the SAME app is equally invalid: the step was
        // approved for what was visible when it was asked for.
        session.treeSupplier = { node(children = listOf(row("Bluetooth"))) }
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(
            turn.agentMessages.single()
                .contains("The screen changed while I was waiting"),
        )
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `a chat re-render while our own window is on top is tolerated`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = NodeFinder.SELF_PACKAGE
            treeSupplier = {
                node(
                    packageName = NodeFinder.SELF_PACKAGE,
                    children = listOf(row("open settings and find wi-fi")),
                )
            }
        }
        val coordinator = coordinator(session) { now }
        seedPending(coordinator, listOf(PhoneTask.FindAndTap("display")))

        // The chat re-rendered with different content while the user was
        // typing the reply. Our own window is still on top, so this is an
        // expected, tolerated change — NOT a lost approval.
        session.treeSupplier = {
            node(packageName = NodeFinder.SELF_PACKAGE, text = "re-rendered chat")
        }
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        val message = turn.agentMessages.single()
        // The approval held: the step ran and failed only on the seek itself
        // (a self-rooted tree is skipped by the seek, by design).
        assertTrue(message.contains("I looked for"))
        assertFalse(message.contains("dropped the approval"))
        assertFalse(message.contains("changed while I was waiting"))
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval is single use`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val coordinator = coordinator(session) { now }
        seedPending(coordinator, listOf(PhoneTask.FindAndTap("display")))

        // First approve consumes the pending run...
        val first = coordinator.handleUserText("approve")
        assertTrue(first.agentMessages.single().contains("cannot see any visible change"))

        // ...so a second "approve" is just ordinary text: not a phone
        // command, no agent messages.
        val second = coordinator.handleUserText("approve")
        assertEquals(false, second.isPhoneCommand)
        assertEquals(emptyList<String>(), second.agentMessages)
    }
}
