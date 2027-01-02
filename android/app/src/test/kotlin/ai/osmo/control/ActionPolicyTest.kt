package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Test
import ai.osmo.control.ActionPolicy.PolicyVerdict

class ActionPolicyTest {

    @Test
    fun `navigation actions are always granted`() {
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Home))
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Back))
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Scroll(ScrollDirection.DOWN)))
    }

    @Test
    fun `open safe apps is granted`() {
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.OpenApp("settings")))
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.OpenApp("calculator")))
        // Case-insensitive, trimmed.
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.OpenApp(" System Settings ")))
    }

    @Test
    fun `open unknown apps is granted routine navigation`() {
        // Intended policy (Ayush): explicitly requested routine actions run
        // immediately; approval is for consequential actions only.
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.OpenApp("spotify")))
    }

    @Test
    fun `find and tap routine granted consequential needs approval`() {
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.FindAndTap("display")))
        assertEquals(PolicyVerdict.NEEDS_APPROVAL, ActionPolicy.verdict(PhoneTask.FindAndTap("Send")))
        assertEquals(PolicyVerdict.NEEDS_APPROVAL, ActionPolicy.verdict(PhoneTask.FindAndTap("Place order")))
    }

    @Test
    fun `type text draft is granted`() {
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.TypeText("hello")))
    }

    @Test
    fun `forbidden words are refused`() {
        assertEquals(PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.OpenApp("uninstall app")))
        assertEquals(PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.FindAndTap("delete item")))
        assertEquals(PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.TypeText("send sms to mom")))
        assertEquals(PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.OpenApp("pay")))
    }

    @Test
    fun `forbidden matching is word-boundary aware`() {
        // "deletion confirm" contains "delete" only as a prefix of "deletion",
        // which does NOT trip the whole-phrase boundary match.
        assertEquals(PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.FindAndTap("deletion confirm")))
        // But the bare word still trips.
        assertEquals(PolicyVerdict.FORBIDDEN, ActionPolicy.verdict(PhoneTask.FindAndTap("confirm delete")))
    }
}

