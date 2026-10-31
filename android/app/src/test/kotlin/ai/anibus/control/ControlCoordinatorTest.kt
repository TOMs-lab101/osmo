package ai.anibus.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ai.anibus.control.TestTrees.node
import ai.anibus.control.TestTrees.row

/**
 * Approval state-machine regression tests.
 *
 * An approval is bound to the evidence captured at pause time — the app on
 * top, the package-aware screen fingerprint, and a monotonic expiry stamp —
 * and a later "approve" only runs the step when that evidence still holds.
 * No natural-language token in a command ever grants a step: only the
 * explicit typed replies "approve" / "approve all" do, and pending state is
 * consumed by any other text before it replays through the normal parser.
 *
 * Pending state is seeded through the real public workflow: a
 * [ControlCoordinator.handleUserText] turn that parses to a NEEDS_APPROVAL
 * step and pauses. No reflection on private internals — that would not test
 * what the user actually types.
 */
class ControlCoordinatorTest {

    // --------------------------------------------------------------- helpers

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

    /** A settings-like third-party screen with a tappable "Display" row. */
    private fun displaySession(
        build: FakeScreenSession.() -> Unit = { },
    ): FakeScreenSession = FakeScreenSession().apply {
        foreground = "com.android.settings"
        treeSupplier = { node(children = listOf(row("Display"))) }
        build()
    }

    // ----------------------------------------------------------------- tests

    @Test
    fun `a valid approve runs the paused step`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        val message = turn.agentMessages.single()
        assertTrue(message.contains("cannot see any visible change"))
        // Exactly one tap was dispatched, at the matched row.
        assertEquals(listOf(540 to 230), session.taps)
    }

    @Test
    fun `no natural language token auto grants - the pause asks with the exact approval script`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }

        val turn = coordinator.handleUserText("tap display")
        assertTrue(turn.isPhoneCommand)
        // The pause message is the full, explicit approval script. There is
        // no silent grant: the step waits.
        assertEquals(
            "To do \"find and tap \"display\"\" I need your approval. " +
                "Reply \"approve\" for this step, \"approve all\" " +
                "to allow the rest of this run, or \"deny\".",
            turn.agentMessages.single(),
        )
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval older than the TTL is refused`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // Default TTL is 120s; one millisecond past it expires the approval.
        now = ControlCoordinator.DEFAULT_APPROVAL_TTL_MS + 1
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(turn.agentMessages.single().contains("Too much time passed"))
        // Nothing was executed.
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval is refused at exactly the TTL boundary`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // clock() == expiresAtMs refuses (>=), so fishing the system clock
        // to land exactly on the expiry instant cannot keep an approval alive.
        now = ControlCoordinator.DEFAULT_APPROVAL_TTL_MS
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(turn.agentMessages.single().contains("Too much time passed"))
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval one millisecond before the TTL boundary still runs`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        now = ControlCoordinator.DEFAULT_APPROVAL_TTL_MS - 1
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(turn.agentMessages.single().contains("cannot see any visible change"))
        assertEquals(1, session.taps.size)
    }

    @Test
    fun `an approval whose foreground app changed is refused`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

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
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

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
    fun `re-parenting the tree under a different root package is refused`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = {
                node(packageName = "com.android.settings", children = listOf(row("Display")))
            }
        }
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // Same visible content, but the tree now reports a different root
        // package — as if the rows had been re-parented out of another
        // window. The package-aware fingerprint refuses it.
        session.treeSupplier = {
            node(packageName = "app.forged", children = listOf(row("Display")))
        }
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
        coordinator.handleUserText("tap display")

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
    fun `chat re-render tolerance is refused when another app is on top`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = NodeFinder.SELF_PACKAGE
            treeSupplier = {
                node(packageName = NodeFinder.SELF_PACKAGE, text = "our chat")
            }
        }
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // A re-render cannot move another app to the foreground: if some
        // other package is genuinely on top now, the approval is refused
        // even though the sampled tree is still self-rooted.
        session.foreground = "com.other.app"
        session.treeSupplier = {
            node(packageName = NodeFinder.SELF_PACKAGE, text = "re-rendered chat")
        }
        val turn = coordinator.handleUserText("approve")
        assertTrue(turn.isPhoneCommand)
        assertTrue(
            turn.agentMessages.single()
                .contains("The app on top of the screen changed"),
        )
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an approval is single use`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // First approve consumes the pending run...
        val first = coordinator.handleUserText("approve")
        assertTrue(first.agentMessages.single().contains("cannot see any visible change"))

        // ...so a second "approve" is just ordinary text: not a phone
        // command, no agent messages.
        val second = coordinator.handleUserText("approve")
        assertEquals(false, second.isPhoneCommand)
        assertEquals(emptyList<String>(), second.agentMessages)
    }

    @Test
    fun `non command text while an approval is pending drops it and does not grant it`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // Any other text typed while an approval is pending FIRST drops the
        // pending step — honestly — and then replays as ordinary text. The
        // dropped step is never executed.
        val turn = coordinator.handleUserText("what is the weather")
        assertFalse(turn.isPhoneCommand)
        assertEquals(
            listOf(
                "I dropped the step I was waiting to get approved for. " +
                    "Please send it again if you still want it.",
            ),
            turn.agentMessages,
        )
        assertTrue(session.taps.isEmpty())

        // The pending run was consumed, so a later "approve" is just chat.
        val after = coordinator.handleUserText("approve")
        assertFalse(after.isPhoneCommand)
        assertEquals(emptyList<String>(), after.agentMessages)
    }

    @Test
    fun `a compound run pauses once and re-asks for every remaining step`() {
        var now = 0L
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = {
                node(children = listOf(row("Display"), row("Bluetooth", top = 400)))
            }
        }
        val coordinator = coordinator(session) { now }

        val seed = coordinator.handleUserText("tap display and tap bluetooth")
        assertTrue(seed.isPhoneCommand)
        // The pause asks for the FIRST step and is explicit that nothing
        // further will happen until it is approved.
        assertEquals(2, seed.agentMessages.size)
        assertTrue(
            seed.agentMessages[0].startsWith(
                "To do \"find and tap \"display\"\" I need your approval.",
            ),
        )
        assertTrue(
            seed.agentMessages[1]
                .contains("I will do nothing further until you reply to this approval."),
        )
        assertTrue(session.taps.isEmpty())

        // "approve" runs ONLY the paused step; the rest of the compound then
        // goes back through the normal classifier and re-asks.
        val first = coordinator.handleUserText("approve")
        assertTrue(first.isPhoneCommand)
        assertEquals(2, first.agentMessages.size)
        assertTrue(first.agentMessages[0].contains("cannot see any visible change"))
        assertTrue(
            first.agentMessages[1].startsWith(
                "To do \"find and tap \"bluetooth\"\" I need your approval.",
            ),
        )
        // Nothing is queued behind the bluetooth ask, so no "nothing
        // further" line this time.
        assertFalse(first.agentMessages[1].contains("I will do nothing further"))
        // Only the display tap happened before the re-ask paused.
        assertEquals(listOf(540 to 230), session.taps)

        // "approve all" unblocks the remaining step of this run.
        val second = coordinator.handleUserText("approve all")
        assertTrue(second.isPhoneCommand)
        assertTrue(second.agentMessages.single().contains("cannot see any visible change"))
        assertEquals(2, session.taps.size)
        assertEquals(540 to 430, session.taps[1])
    }

    @Test
    fun `a deny cancels the pending step without executing it`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        val turn = coordinator.handleUserText("deny")
        assertTrue(turn.isPhoneCommand)
        val message = turn.agentMessages.single()
        assertTrue(message.contains("Okay, I cancelled"))
        assertTrue(message.contains("\"find and tap \"display\"\""))
        assertTrue(session.taps.isEmpty())

        // The run is gone, so a later "approve" is just chat.
        val after = coordinator.handleUserText("approve")
        assertFalse(after.isPhoneCommand)
        assertEquals(emptyList<String>(), after.agentMessages)
    }

    @Test
    fun `closing the coordinator clears any pending approval`() {
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        coordinator.close()

        val turn = coordinator.handleUserText("approve")
        assertFalse(turn.isPhoneCommand)
        assertEquals(emptyList<String>(), turn.agentMessages)
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `an expired approval cannot be resurrected by rewinding the clock`() {
        // A monotonic clock must never go backwards in production; this
        // test simulates a non-monotonic (system) clock to prove that even
        // such a regression cannot bring an expired approval back to life.
        var now = 0L
        val session = displaySession()
        val coordinator = coordinator(session) { now }
        coordinator.handleUserText("tap display")

        // One millisecond past the TTL the approval expires.
        now = ControlCoordinator.DEFAULT_APPROVAL_TTL_MS + 1
        val late = coordinator.handleUserText("approve")
        assertTrue(late.isPhoneCommand)
        assertTrue(late.agentMessages.single().contains("Too much time passed"))
        assertTrue(session.taps.isEmpty())

        // The rejection consumed the pending run. Rewinding the clock can
        // neither bring the run back nor replay the approval.
        now = 0L
        val replay = coordinator.handleUserText("approve")
        assertFalse(replay.isPhoneCommand)
        assertEquals(emptyList<String>(), replay.agentMessages)
        assertTrue(session.taps.isEmpty())
    }
}
