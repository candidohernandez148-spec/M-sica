package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerPresetsTest {
    @Test fun everyPresetContainsTenBands() {
        EqualizerPresets.values.forEach { (name, levels) ->
            assertEquals(name, 10, levels.size)
            assertTrue(levels.all { it in -12..12 })
        }
    }

    @Test fun flatPresetIsNeutral() {
        assertEquals(List(10) { 0 }, EqualizerPresets.values["Plano"])
    }

    @Test fun bassBoostRaisesLowFrequencies() {
        val bass = EqualizerPresets.values.getValue("Bass Boost")
        assertTrue(bass.take(3).all { it > 0 })
        assertEquals(0, bass.last())
    }
}
