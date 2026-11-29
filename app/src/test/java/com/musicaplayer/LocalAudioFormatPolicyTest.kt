package com.musicaplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioFormatPolicyTest {
    @Test
    fun acceptsOnlyTheSupportedLocalFormats() {
        listOf("track.flac", "track.m4a", "track.alac", "track.wav", "track.ogg", "track.opus")
            .forEach { assertTrue("$it should be accepted", LocalAudioFormatPolicy.isSupportedFileName(it)) }
    }

    @Test
    fun explicitlyRejectsMp3AndUnknownExtensions() {
        listOf("track.mp3", "track.aac", "track.aiff", "track.txt", "track", "", null)
            .forEach { assertFalse("$it should be rejected", LocalAudioFormatPolicy.isSupportedFileName(it)) }
    }

    @Test
    fun extensionMatchingIsCaseInsensitive() {
        assertTrue(LocalAudioFormatPolicy.isSupportedFileName("TRACK.FLAC"))
        assertFalse(LocalAudioFormatPolicy.isSupportedFileName("TRACK.MP3"))
    }
}
