package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Test

class ApprovalPolicyTest {
    @Test
    fun `ordinary low-risk tasks execute immediately`() {
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.OpenApp("YouTube")))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.WebSearch("weather")))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.FindAndTap("Wi-Fi")))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.OpenUrl("https://example.com")))
    }

    @Test
    fun `high-impact actions still require confirmation`() {
        assertEquals(ActionPolicy.PolicyVerdict.NEEDS_APPROVAL, ActionPolicy.verdict(PhoneTask.FindAndTap("Place order")))
        assertEquals(ActionPolicy.PolicyVerdict.NEEDS_APPROVAL, ActionPolicy.verdict(PhoneTask.FindAndTap("Send")))
        assertEquals(ActionPolicy.PolicyVerdict.NEEDS_APPROVAL, ActionPolicy.verdict(PhoneTask.TypeText("hello")))
    }

    @Test
    fun `destructive actions are forbidden`() {
        assertEquals(ActionPolicy.PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.FindAndTap("Delete account")))
        assertEquals(ActionPolicy.PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.OpenApp("pay")))
    }
}
