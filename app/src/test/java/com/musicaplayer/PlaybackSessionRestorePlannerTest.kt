package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSessionRestorePlannerTest {
    @Test
    fun restoresQueueAndCurrentTrackWhenAllUrisAreAvailable() {
        val plan = PlaybackSessionRestorePlanner.create(
            savedQueue = listOf("a", "b", "c"),
            savedIndex = 1,
            savedPositionMs = 42_000L,
            savedPlayWhenReady = true,
            availableUris = setOf("a", "b", "c")
        )

        assertEquals(listOf("a", "b", "c"), plan.queueUris)
        assertEquals(1, plan.currentIndex)
        assertEquals(42_000L, plan.positionMs)
        assertTrue(plan.playWhenReady)
    }

    @Test
    fun removesUnavailableTracksAndKeepsCurrentTrackSelected() {
        val plan = PlaybackSessionRestorePlanner.create(
            savedQueue = listOf("a", "missing", "c"),
            savedIndex = 2,
            savedPositionMs = 12_000L,
            savedPlayWhenReady = true,
            availableUris = setOf("a", "c")
        )

        assertEquals(listOf("a", "c"), plan.queueUris)
        assertEquals(1, plan.currentIndex)
        assertEquals(12_000L, plan.positionMs)
        assertTrue(plan.playWhenReady)
    }

    @Test
    fun fallsForwardWhenCurrentTrackIsUnavailableAndResetsPosition() {
        val plan = PlaybackSessionRestorePlanner.create(
            savedQueue = listOf("a", "missing", "c", "d"),
            savedIndex = 1,
            savedPositionMs = 12_000L,
            savedPlayWhenReady = true,
            availableUris = setOf("a", "c", "d")
        )

        assertEquals(listOf("a", "c", "d"), plan.queueUris)
        assertEquals(1, plan.currentIndex)
        assertEquals(0L, plan.positionMs)
        assertFalse(plan.playWhenReady)
    }

    @Test
    fun emptyAvailableQueueRestoresAsEmptyAndPaused() {
        val plan = PlaybackSessionRestorePlanner.create(
            savedQueue = listOf("a", "b"),
            savedIndex = 0,
            savedPositionMs = 5_000L,
            savedPlayWhenReady = true,
            availableUris = emptySet()
        )

        assertTrue(plan.queueUris.isEmpty())
        assertEquals(0, plan.currentIndex)
        assertEquals(0L, plan.positionMs)
        assertFalse(plan.playWhenReady)
    }

    @Test
    fun removesDuplicateUrisWithoutChangingCurrentTrack() {
        val plan = PlaybackSessionRestorePlanner.create(
            savedQueue = listOf("a", "b", "a"),
            savedIndex = 2,
            savedPositionMs = 8_000L,
            savedPlayWhenReady = false,
            availableUris = setOf("a", "b")
        )

        assertEquals(listOf("a", "b"), plan.queueUris)
        assertEquals(0, plan.currentIndex)
        assertEquals(8_000L, plan.positionMs)
        assertFalse(plan.playWhenReady)
    }
}
