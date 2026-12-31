package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipePolicyTest {
    @Test
    fun `swipe and observe are granted read-or-navigate actions`() {
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Swipe(SwipeDirection.LEFT)))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.Swipe(SwipeDirection.RIGHT)))
        assertEquals(ActionPolicy.PolicyVerdict.GRANTED, ActionPolicy.verdict(PhoneTask.ObserveScreen))
    }
}
