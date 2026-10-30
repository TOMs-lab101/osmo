package ai.anibus.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ai.anibus.control.TestTrees.node
import ai.anibus.control.TestTrees.row
import ai.anibus.control.TaskExecutor.Outcome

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
    fun `open with no visible evidence is reported as no visible change`() {
        val session = FakeScreenSession().apply {
            openResult = true
            foreground = null
            treeSupplier = { null }
        }
        val outcome = executor(session).execute(PhoneTask.OpenApp("calculator"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("could not confirm"))
    }

    // ---------------------------------------------------------- find&tap

    @Test
    fun `find and tap taps the clickable row center and verifies`() {
        val session = FakeScreenSession()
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
        val before = node(text = "search box")
        val after = node(text = "search box hello")
        session.treeSupplier = { if (session.dispatchCount > 0) after else before }

        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Success)
        assertEquals(listOf("hello"), session.typed)
    }

    @Test
    fun `type text with no accessibility tree fails closed`() {
        val session = FakeScreenSession().apply {
            treeSupplier = { null }
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("accessibility tree was unavailable"))
        assertTrue(session.typed.isEmpty())
    }

    @Test
    fun `type text without a focused field is reported honestly`() {
        val session = FakeScreenSession().apply {
            treeSupplier = { node(text = "search box") }
            typeResult = false
        }
        val outcome = executor(session).execute(PhoneTask.TypeText("hello"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue((outcome as Outcome.Failed).reason.contains("No text input field"))
        assertEquals(listOf("hello"), session.typed)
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
    fun `screen changing between capture and dispatch fails closed`() {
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
        val outcome = executor(session).execute(PhoneTask.FindAndTap("wi-fi"))
        assertTrue(outcome is Outcome.Failed)
        assertTrue(
            (outcome as Outcome.Failed)
                .reason.contains("The screen changed while I was checking it"),
        )
        assertTrue(session.taps.isEmpty())
    }

    @Test
    fun `tap on a sensitive screen is blocked even after approval`() {
        val session = FakeScreenSession().apply {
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
}
