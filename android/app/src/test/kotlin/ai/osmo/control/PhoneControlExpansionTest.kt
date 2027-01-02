package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneControlExpansionTest {
    @Test
    fun `new commands parse`() {
        assertEquals(listOf(PhoneTask.Recents), CommandParser.parse("recents"))
        assertEquals(listOf(PhoneTask.Notifications), CommandParser.parse("open notifications"))
        assertEquals(listOf(PhoneTask.Submit), CommandParser.parse("press enter"))
        assertEquals(listOf(PhoneTask.ClearText), CommandParser.parse("clear text"))
        assertEquals(listOf(PhoneTask.LongPress("Settings")), CommandParser.parse("long press Settings"))
        assertEquals(listOf(PhoneTask.WaitFor("Results")), CommandParser.parse("wait for Results"))
    }

    @Test
    fun `submit and navigation granted, consequential long press needs approval`() {
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Submit))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Recents))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.LongPress("Settings")))
        assertEquals(ActionPolicy.PolicyVerdict.NEEDS_APPROVAL, ActionPolicy.verdict(PhoneTask.LongPress("Send")))
    }
}
