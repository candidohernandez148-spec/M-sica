package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRequestGateTest {
    @Test
    fun newerRequestInvalidatesOlderGeneration() {
        val gate = PlaybackRequestGate()
        val first = gate.begin()
        val second = gate.begin()

        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
    }

    @Test
    fun automaticErrorSkipsAreBoundedByQueueAndHardLimit() {
        val gate = PlaybackRequestGate()
        gate.begin()

        assertTrue(gate.recordFailure(queueSize = 3, hardLimit = 25))
        assertTrue(gate.recordFailure(queueSize = 3, hardLimit = 25))
        assertTrue(gate.recordFailure(queueSize = 3, hardLimit = 25))
        assertFalse(gate.recordFailure(queueSize = 3, hardLimit = 25))
        assertEquals(4, gate.failureCount)
    }

    @Test
    fun invalidatingStaleWorkDoesNotResetFailureBudget() {
        val gate = PlaybackRequestGate()
        gate.begin()
        gate.recordFailure(queueSize = 10, hardLimit = 25)

        gate.invalidate()

        assertEquals(1, gate.failureCount)
    }

    @Test
    fun newQueueResetsFailureCounter() {
        val gate = PlaybackRequestGate()
        gate.begin()
        gate.recordFailure(queueSize = 10, hardLimit = 25)

        gate.begin()

        assertEquals(0, gate.failureCount)
    }
}
