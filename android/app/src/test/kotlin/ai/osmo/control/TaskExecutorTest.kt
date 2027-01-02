package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ai.osmo.control.TestTrees.node
import ai.osmo.control.TestTrees.row
import ai.osmo.control.TaskExecutor.Outcome

class TaskExecutorTest {

    private val screenHeight = 2400

    private fun executor(session: FakeScreenSession) = TaskExecutor(
        session = session,
        screenHeightProvider = { screenHeight },
        sleeper = { },
        settleMs = 0,
        seekAttempts = 0,
        fgAttempts = 2,
    )

    // --------------------------------------------------------------- open

    @Test
    fun `open reports foreground change as success`() {
        val session = FakeScreenSession().apply {
            openResult = true
            foreground = "com.android.settings"
            treeSupplier = { node(text = "Settings") }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.Success)
        assertTrue((outcome as Outcome.Success).detail.contains("foreground is now"))
        assertEquals(listOf("settings"), session.openedLabels)
    }

    @Test
    fun `open failure is reported honestly`() {
        val session = FakeScreenSession().apply { openResult = false }
        val outcome = executor(session).execute(PhoneTask.OpenApp("notinstalled"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("could not launch"))
        // No dispatch happened, so the fake never counted an action.
        assertEquals(0, session.dispatchCount)
    }

    @Test
    fun `open with no visible evidence is reported as unverified not failure`() {
        val session = FakeScreenSession().apply {
            openResult = true
            foreground = null
            treeSupplier = { null }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("calculator"))
        // Launch was accepted; only foreground confirmation is inconclusive.
        assertTrue(outcome is Outcome.NoVisibleChange)
        assertTrue((outcome as Outcome.NoVisibleChange).detail.contains("launch accepted"))
    }

    // ---------------------------------------------------------- find&tap

    @Test
    fun `find and tap taps the clickable row center and verifies`() {
        val session = FakeScreenSession()
        // The guard requires the foreground package before any dispatch.
        session.foreground = "com.android.settings"
        val before = node(children = listOf(row("Wi-Fi")))
        val after = node(children = listOf(row("Wi-Fi"), row("Saved networks"), node(text = "Network details")))
        session.treeSupplier = { if (session.dispatchCount > 0) after else before }

        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Success)
        // The tap hit the ROW's center, not the label child's center.
        assertEquals(listOf(540 to 230), session.taps)
    }

    @Test
    fun `find and tap with nothing visible is reported honestly`() {
        val session = FakeScreenSession().apply {
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("could not find"))
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `tap dispatch failure is reported honestly`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            tapResult = false
            treeSupplier = { node(children = listOf(row("Wi-Fi"))) }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("could not be dispatched"))
    }

    @Test
    fun `tap with no visible change is reported as no visible change`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Display"))) }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("display"))
        assertTrue(outcome is Outcome.NoVisibleChange)
        assertTrue((outcome as Outcome.NoVisibleChange).detail.contains("cannot see any visible change"))
    }

    // ------------------------------------------------------------- scroll

    @Test
    fun `scroll down dispatches with screen height and verifies change`() {
        val session = FakeScreenSession()
        val before = node(children = listOf(row("Wi-Fi")))
        val after = node(children = listOf(row("Bluetooth"), row("Wi-Fi")))
        session.treeSupplier = { if (session.dispatchCount > 0) after else before }

        val outcome = executor(session).execute(PhoneTask.Scroll(ScrollDirection.DOWN))
        assertTrue(outcome is Outcome.Success)
        assertEquals(listOf(screenHeight), session.screenDownCalls)
    }

    @Test
    fun `scroll up dispatch failure is reported honestly`() {
        val session = FakeScreenSession().apply { screenUpResult = false }
        val outcome = executor(session).execute(PhoneTask.Scroll(ScrollDirection.UP))
        assertTrue(outcome is Outcome.Failed)
    }

    // ------------------------------------------------- home, back, typing

    @Test
    fun `home without visible change is reported honestly`() {
        val session = FakeScreenSession().apply {
            treeSupplier = { node(text = "same screen") }
        }
        val outcome = executor(session).execute(PhoneTask.Home)
        assertTrue(outcome is Outcome.NoVisibleChange)
    }

    @Test
    fun `home with visible change succeeds`() {
        val session = FakeScreenSession()
        session.treeSupplier = {
            if (session.dispatchCount > 0) node(text = "home screen") else node(text = "settings")
        }
        val outcome = executor(session).execute(PhoneTask.Home)
        assertTrue(outcome is Outcome.Success)
        assertTrue((outcome as Outcome.Success).detail.contains("Home"))
    }

    @Test
    fun `back dispatch failure is reported honestly`() {
        val session = FakeScreenSession().apply { goBackResult = false }
        val outcome = executor(session).execute(PhoneTask.Back)
        assertTrue(outcome is Outcome.Failed)
    }

    @Test
    fun `type text success is verified against the tree`() {
        val session = FakeScreenSession()
        // The guard requires the foreground package before any dispatch.
        session.foreground = "com.android.settings"
        // The screen must actually show an editable field: the presence check
        // for an EditText node fails CLOSED before any events are sent.
        val before = node(
            text = "search box",
            className = "android.widget.EditText",
            focused = true,
        )
        val after = node(
            text = "search box hello",
            className = "android.widget.EditText",
            focused = true,
        )
        session.treeSupplier = { if (session.dispatchCount > 0) after else before }

        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Success)
        assertEquals("Typed \"hello\".", (outcome as Outcome.Success).detail)
        assertEquals(listOf("hello"), session.typed)
    }

    @Test
    fun `type text with no accessibility tree fails closed`() {
        val session = FakeScreenSession().apply {
            treeSupplier = { null }
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("no text input field visible"))
        assertTrue(session.typed.isEmpty())
    }

    @Test
    fun `type text without an editable field fails closed and dispatches nothing`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(text = "search box") }
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Failed)
        // The absence of an EditText node on screen is the honest reason:
        // no focused field means no typing can be meaningfully verified.
        assertTrue(
            (outcome as Outcome.Failed)
                .reason.contains("no text input field visible"),
        )
        // Fail-closed: nothing was dispatched at all.
        assertTrue(session.typed.isEmpty())
        assertEquals(0, session.dispatchCount)
    }

    @Test
    fun `type text dispatch failure with a visible field is reported honestly`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = {
                node(text = "search box", className = "android.widget.EditText", focused = true)
            }
            typeResult = false
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Failed)
        // A visible editable field + a failed dispatch is a DIFFERENT honest
        // answer from "no field exists": the events could not land.
        assertTrue(
            (outcome as Outcome.Failed)
                .reason.contains(
                    "I saw the text input field, but the input events could not be dispatched",
                ),
        )
        // Exactly one dispatch attempt was made — the failure is about the
        // events landing, not about a missing field.
        assertEquals(listOf("hello"), session.typed)
        assertEquals(0, session.dispatchCount)
    }

    // ------------------------------------------------- TreeSignature unit tests

    @Test
    fun `tree signature delimits siblings so concatenations cannot collide`() {
        val abC = TreeSignature.of(
            node(children = listOf(node(text = "AB"), node(text = "C"))),
        )
        val aBC = TreeSignature.of(
            node(children = listOf(node(text = "A"), node(text = "BC"))),
        )
        assertTrue(abC.isNotEmpty())
        // "AB"+"C" and "A"+"BC" concatenate identically; only proper node
        // delimiters keep them distinct.
        assertTrue(abC != aBC)
    }

    @Test
    fun `tree signature changes when the root package changes`() {
        val ours = node(packageName = "com.android.settings", children = listOf(row("Display")))
        val forged = node(packageName = "app.forged", children = listOf(row("Display")))
        // The root's own package is folded into BOTH variants: a window
        // re-parented under another package can never hide in a match.
        assertTrue(TreeSignature.of(ours) != TreeSignature.of(forged))
        assertTrue(
            TreeSignature.ofWithPackage(ours) != TreeSignature.ofWithPackage(forged),
        )
    }

    @Test
    fun `tree signature of a null tree is the shared zero value`() {
        assertEquals(TreeSignature.zero(), TreeSignature.of(null))
        assertEquals(TreeSignature.zero(), TreeSignature.ofWithPackage(null))
        assertTrue(TreeSignature.of(node(text = "any")).isNotEmpty())
    }

    // ------------------------------------------------- wifi destination evidence

    @Test
    fun `wifi sibling disappearance is no longer accepted as destination evidence`() {
        val session = FakeScreenSession()
        // The guard requires the foreground package before any dispatch.
        session.foreground = "com.android.settings"
        // Tapping the Wi-Fi row navigates somewhere else: the tapped row and
        // its siblings vanish. Their DISAPPEARANCE proves nothing about where
        // the tap landed — historically this was spun into a false success.
        val before = node(children = listOf(row("Wi-Fi"), row("Bluetooth")))
        val after = node(children = listOf(row("Bluetooth")))
        session.treeSupplier = { if (session.dispatchCount > 0) after else before }

        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue(
            (outcome as Outcome.Failed)
                .reason.contains("could not confirm the Wi-Fi settings screen opened"),
        )
        // The tap did happen; the verdict is honest uncertainty, not silence.
        assertEquals(1, session.taps.size)
    }

    // ------------------------------------------- transition race + self guard

    @Test
    fun `open polls through self foreground during transition`() {
        val session = FakeScreenSession().apply {
            foregroundSequence = listOf(
                NodeFinder.SELF_PACKAGE,
                "com.android.settings",
                "com.android.settings",
            )
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.Success)
        assertEquals(
            "Opened settings — foreground is now \"com.android.settings\".",
            (outcome as Outcome.Success).detail,
        )
    }

    @Test
    fun `open gives up honestly when stuck on own foreground`() {
        val session = FakeScreenSession().apply {
            foregroundSequence = listOf(
                NodeFinder.SELF_PACKAGE,
                NodeFinder.SELF_PACKAGE,
                NodeFinder.SELF_PACKAGE,
            )
            treeSupplier = { node(text = "still us", packageName = NodeFinder.SELF_PACKAGE) }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.NoVisibleChange)
        assertTrue(
            (outcome as Outcome.NoVisibleChange).detail.contains("reached the foreground"),
        )
    }

    @Test
    fun `a tree rooted in our own app is never used for seeking`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            // Deliberately give the inner leaf a null packageName: only the
            // ROOT discount in seekTarget can prevent a match here.
            treeSupplier = {
                node(
                    packageName = NodeFinder.SELF_PACKAGE,
                    children = listOf(row("open settings and find wi-fi")),
                )
            }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `find and tap waits for our own window to leave the foreground`() {
        val session = FakeScreenSession().apply {
            lastForeground = NodeFinder.SELF_PACKAGE
            foregroundSequence = listOf(
                NodeFinder.SELF_PACKAGE,
                "com.android.settings",
                "com.android.settings",
            )
        }
        // While our window is believed active, the only tree on screen is our
        // own chat bubble (which contains the task words); once the target app
        // takes over, the real Wi-Fi row appears and changes on tap.
        session.treeSupplier = {
            if (session.lastForeground == NodeFinder.SELF_PACKAGE) {
                node(
                    packageName = NodeFinder.SELF_PACKAGE,
                    children = listOf(row("open settings and find wi-fi")),
                )
            } else if (session.dispatchCount > 0) {
                node(children = listOf(row("Wi-Fi"), row("Saved networks"), node(text = "Network details")))
            } else {
                node(children = listOf(row("Wi-Fi")))
            }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Success)
        // The tap landed on the real row in the target app, not on our bubble.
        assertEquals(listOf(540 to 230), session.taps)
    }

    // ------------------------------------------------- P0 post-approval guards

    @Test
    fun `screen changing between capture and dispatch re-locates target`() {
        val session = FakeScreenSession()
        var captures = 0
        session.treeSupplier = {
            captures++
            if (captures == 1) {
                node(children = listOf(row("Wi-Fi")))
            } else {
                node(children = listOf(row("Wi-Fi"), row("Bluetooth")))
            }
        }
        // Intended behavior (Ayush requirement): stale element must not
        // abort the task — re-locate on the fresh tree and tap new bounds.
        // Fake tap does not change the tree, so honest NoVisibleChange.
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.NoVisibleChange)
        assertEquals(1, session.taps.size)
    }

    @Test
    fun `tap on a sensitive screen is blocked even after approval`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(children = listOf(row("Password"))) }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("password"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("I did not act because"))
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `type on a sensitive screen is blocked even after approval`() {
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(text = "Password") }
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("I did not act because"))
        assertTrue(session.typed.isEmpty())
    }

    @Test
    fun `open app that settles on a different foreground is rejected`() {
        val session = FakeScreenSession().apply {
            openResult = true
            lastForeground = "com.other.app"
            foreground = "com.other.app"
            treeSupplier = { node(text = "Unknown") }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("came to the foreground"))
    }

    @Test
    fun `wifi tap without destination evidence is rejected`() {
        val session = FakeScreenSession()
        // The guard requires the foreground package before any dispatch.
        session.foreground = "com.android.settings"
        val before = node(children = listOf(row("Wi-Fi"), row("Bluetooth")))
        val after = node(children = listOf(row("Wi-Fi"), row("Bluetooth"), row("Display")))
        session.treeSupplier = { if (session.dispatchCount > 0) after else before }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue(
            (outcome as Outcome.Failed)
                .reason.contains("could not confirm the Wi-Fi settings screen opened"),
        )
        assertEquals(1, session.taps.size)
    }

    // -------- P0-5: Settings package verification on OpenApp

    @Test
    fun `settings task accepts the settings intelligence subpackage`() {
        val session = FakeScreenSession().apply {
            openResult = true
            foreground = "com.android.settings.intelligence"
            treeSupplier = { node(text = "Settings") }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.Success)
        assertTrue((outcome as Outcome.Success).detail.contains("foreground is now"))
    }

    @Test
    fun `settings task accepts a com android settings prefix subpackage`() {
        val session = FakeScreenSession().apply {
            openResult = true
            foreground = "com.android.settings.subpackagesui"
            treeSupplier = { node(text = "Settings") }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.Success)
        assertTrue((outcome as Outcome.Success).detail.contains("foreground is now"))
    }

    @Test
    fun `settings task rejects a lookalike settings package dominating the foreground`() {
        val session = FakeScreenSession().apply {
            openResult = true
            foreground = "com.lookalike.settingspro"
            treeSupplier = { node(text = "Settings") }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("settings"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("came to the foreground"))
    }

    // -------- P0-6: positive wifi destination evidence

    @Test
    fun `wifi tap succeeds when a saved networks marker appears`() {
        val before = node(children = listOf(row("Wi-Fi")))
        val after = node(children = listOf(row("Wi-Fi"), row("Saved networks")))
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { if (dispatchCount > 0) after else before }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Success)
        assertEquals(1, session.taps.size)
    }

    @Test
    fun `wifi tap succeeds when an available networks marker appears`() {
        val before = node(children = listOf(row("Wi-Fi")))
        val after = node(children = listOf(row("Wi-Fi"), node(text = "Available networks")))
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { if (dispatchCount > 0) after else before }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Success)
        assertEquals(1, session.taps.size)
    }

    @Test
    fun `wifi tap succeeds when the stock aosp wifi state indicator appears`() {
        val before = node(children = listOf(row("Wi-Fi")))
        val after = node(children = listOf(row("Wi-Fi"), node(text = "WiFi Connected")))
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { if (dispatchCount > 0) after else before }
        }
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Success)
        assertEquals(1, session.taps.size)
    }

    // -------- P0-7: TreeSignature state folding + typed-input gating

    @Test
    fun `tree signature folds every per-node state flag`() {
        val base = node(text = "field", className = "android.widget.EditText")
        // EditText with no state set maps to the fixed all-lowcase flags.
        assertTrue(TreeSignature.of(base).startsWith("[field~~#android.widget.EditText&cEsftp("))
        val variants = listOf(
            base.copy(clickable = true),
            base.copy(enabled = false),
            base.copy(selected = true),
            base.copy(focused = true),
            base.copy(editable = true),
            base.copy(password = true),
        )
        val baseSig = TreeSignature.of(base)
        val all = listOf(baseSig) + variants.map { TreeSignature.of(it) }
        // Pairwise distinct: no single-flag change can hide inside a match.
        assertEquals(7, all.toSet().size)
        assertTrue(variants.all { TreeSignature.of(it) != baseSig })
    }

    @Test
    fun `typing succeeds on a focused plain editable that has no edit class`() {
        val before = node(text = "search box", editable = true, focused = true)
        val after = node(text = "search box hello", editable = true, focused = true)
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { if (dispatchCount > 0) after else before }
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Success)
        assertEquals("Typed \"hello\".", (outcome as Outcome.Success).detail)
        assertEquals(listOf("hello"), session.typed)
    }

    @Test
    fun `typing taps to focus an unfocused editable field`() {
        // Intended tap-to-focus (YouTube/Spotify search entry): tap the
        // field, type, and verify honestly — static tree never shows the
        // text, so the outcome is NoVisibleChange, never fake success.
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = { node(text = "search box", editable = true) }
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.NoVisibleChange)
        assertEquals(listOf("hello"), session.typed)
        assertTrue(session.taps.isNotEmpty())
    }

    @Test
    fun `typing on a mutating tree verifies text instead of claiming success`() {
        var captures = 0
        val stableEditable =
            node(text = "search box", className = "android.widget.EditText", focused = true)
        val session = FakeScreenSession().apply {
            foreground = "com.android.settings"
            treeSupplier = {
                captures++
                if (captures == 1) stableEditable else node(text = "different screen")
            }
        }
        // Live screens mutate between captures; intended behavior is to
        // type and verify the text actually landed. It did not appear, so
        // honest NoVisibleChange — never claimed success.
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.NoVisibleChange)
        assertEquals(listOf("hello"), session.typed)
    }
}

