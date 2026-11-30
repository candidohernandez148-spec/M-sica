package com.musicaplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioFormatPolicyTest {
    @Test
    fun acceptsOnlyFlacFiles() {
        listOf("track.flac", "TRACK.FLAC", "album.track.FlAc")
            .forEach { assertTrue("$it should be accepted", LocalAudioFormatPolicy.isSupportedFileName(it)) }
    }

    @Test
    fun rejectsEveryNonFlacAndUnknownExtension() {
        listOf("track.mp3", "track.m4a", "track.alac", "track.wav", "track.ogg",
            "track.opus", "track.aac", "track.aiff", "track.txt", "track", "", null)
            .forEach { assertFalse("$it should be rejected", LocalAudioFormatPolicy.isSupportedFileName(it)) }
    }
}
