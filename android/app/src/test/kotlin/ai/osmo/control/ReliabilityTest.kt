package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReliabilityTest {
    @Test fun taskMemoryRoundTrip() {
        val m = TaskMemory("goal", listOf("a", "b", "c"))
        m.markCompleted("a")
        val restored = TaskMemoryStore.restore(m.serialize())!!
        assertEquals(listOf("b", "c"), restored.remaining())
    }
    @Test fun loopDetectorTriggers() {
        val d = LoopDetector(3)
        assertFalse(d.record("x")); assertFalse(d.record("x")); assertTrue(d.record("x"))
    }
    @Test fun retryNeverConsequential() {
        assertFalse(RetryPolicy.shouldRetry(0, consequential = true))
        assertTrue(RetryPolicy.shouldRetry(0, consequential = false))
        assertFalse(RetryPolicy.shouldRetry(3, consequential = false))
    }
    @Test fun executionLogBounded() {
        val log = ExecutionLog(2)
        repeat(5) { log.record("a", "b") }
        assertEquals(2, log.snapshot().size)
    }
}
