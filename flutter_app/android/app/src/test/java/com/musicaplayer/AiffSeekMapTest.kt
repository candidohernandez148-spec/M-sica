package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(androidx.media3.common.util.UnstableApi::class)
class AiffSeekMapTest {
    @Test
    fun reportsDurationAndSampleAlignedSeekPositions() {
        val map = AiffSeekMap(
            dataStart = 128L,
            totalFrames = 88_200L,
            bytesPerFrame = 4,
            sampleRate = 44_100,
        )

        assertTrue(map.isSeekable)
        assertEquals(2_000_000L, map.durationUs)
        val point = map.getSeekPoints(500_000L).first
        assertEquals(128L + 22_050L * 4L, point.position)
        assertEquals(500_000L, point.timeUs)
    }

    @Test
    fun clampsSeekToValidFrameRange() {
        val map = AiffSeekMap(
            dataStart = 64L,
            totalFrames = 100L,
            bytesPerFrame = 2,
            sampleRate = 100,
        )

        val point = map.getSeekPoints(Long.MAX_VALUE).first
        assertEquals(64L + 99L * 2L, point.position)
        assertEquals(990_000L, point.timeUs)
    }
}
