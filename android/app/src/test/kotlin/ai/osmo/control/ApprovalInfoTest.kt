package ai.osmo.control

import org.junit.Assert.*
import org.junit.Test

class ApprovalInfoTest {
    private class FakeSession : ScreenSession {
        var taps = 0
        override fun currentForegroundApp() = "ai.osmo"
        override fun captureTree(): UiNode? = null
        override fun tap(x: Int, y: Int): Boolean { taps++; return true }
        override fun screenDown(screenHeightPx: Int) = true
        override fun screenUp(screenHeightPx: Int) = true
        override fun goHome() = true
        override fun goBack() = true
        override fun openAppByLabel(label: String) = true
        override fun openSettingsPage(page: String) = true
        override fun openUrl(url: String) = true
        override fun typeText(text: String) = true
    }

    @Test fun `pending approval exposes id description expiry and deny clears it`() {
        var now = 0L
        val c = ControlCoordinator(FakeSession(), { 2000 }, sleeper = {}, clock = { now })
        c.executeTask(PhoneTask.FindAndTap("Send"))
        val info = c.pendingApprovalInfo()
        assertNotNull(info); assertTrue(info!!.description.contains("Send"))
        assertTrue(info.expiresInMs > 0)
        c.handleUserText("deny")
        assertNull(c.pendingApprovalInfo())
    }

    @Test fun `consecutive approvals get distinct ids and expired approve is refused`() {
        var now = 0L
        val c = ControlCoordinator(FakeSession(), { 2000 }, sleeper = {}, clock = { now })
        c.executeTask(PhoneTask.FindAndTap("Send"))
        val first = c.pendingApprovalInfo()!!.id
        c.handleUserText("deny")
        c.executeTask(PhoneTask.FindAndTap("Send"))
        val second = c.pendingApprovalInfo()!!
        assertNotEquals(first, second.id)
        now += ControlCoordinator.DEFAULT_APPROVAL_TTL_MS + 1
        assertEquals(0L, c.pendingApprovalInfo()!!.expiresInMs)
        val turn = c.handleUserText("approve")
        assertTrue(turn.agentMessages.joinToString().contains("Too much time"))
        assertNull(c.pendingApprovalInfo())
    }
}
