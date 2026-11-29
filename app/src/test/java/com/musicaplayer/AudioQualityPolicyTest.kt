package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioQualityPolicyTest {
    @Test fun bitPerfectModeDisablesSignalProcessing() {
        assertFalse(AudioQualityPolicy.effectsAllowed(AudioQualityMode.BIT_PERFECT_AUTO))
        assertFalse(AudioQualityPolicy.effectsAllowed(AudioQualityMode.ORIGINAL_QUALITY))
        assertTrue(AudioQualityPolicy.effectsAllowed(AudioQualityMode.COMPATIBILITY))
    }

    @Test fun bitPerfectStatusDoesNotClaimHardwareConfirmation() {
        val status = AudioQualityPolicy.status(AudioQualityMode.BIT_PERFECT_AUTO, 24, 192000)
        assertTrue(status.contains("24-bit"))
        assertTrue(status.contains("192.0 kHz"))
        assertTrue(status.contains("no está verificado"))
    }

    @Test fun originalQualityReportsSourceFormat() {
        assertEquals(
            "Origen: 16-bit · 44.1 kHz. Sin efectos; Android o la salida USB-C/Bluetooth todavía pueden convertir, comprimir o remuestrear la señal.",
            AudioQualityPolicy.status(AudioQualityMode.ORIGINAL_QUALITY, 16, 44100)
        )
    }
}
