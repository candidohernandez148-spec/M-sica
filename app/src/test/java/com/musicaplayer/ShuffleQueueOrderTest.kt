package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ShuffleQueueOrderTest {
    @Test
    fun returnsNullForAnEmptyQueue() {
        assertNull(ShuffleQueueOrder.randomStartIndex(0, Random(7)))
        assertNull(ShuffleQueueOrder.randomStartIndex(-1, Random(7)))
    }

    @Test
    fun returnsAnIndexInsideTheQueue() {
        repeat(100) {
            val index = ShuffleQueueOrder.randomStartIndex(5, Random(it))
            assertTrue(index != null && index in 0 until 5)
        }
    }

    @Test
    fun returnsTheOnlyIndexForASingleTrack() {
        assertEquals(0, ShuffleQueueOrder.randomStartIndex(1, Random(7)))
    }
}
