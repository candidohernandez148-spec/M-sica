package com.musicaplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFileTypesTest {
    @Test fun acceptsOnlyRequestedFormats() {
        listOf("track.flac", "track.m4a", "track.alac", "track.wav", "track.ogg", "track.opus").forEach {
            assertTrue(it, AudioFileTypes.isSupportedName(it))
        }
        listOf("track.mp3", "track.aac", "track.wma", "track.txt").forEach {
            assertFalse(it, AudioFileTypes.isSupportedName(it))
        }
    }

    @Test fun detectsMp3ByExtensionOrMimeType() {
        assertTrue(AudioFileTypes.isMp3("song.MP3", null))
        assertTrue(AudioFileTypes.isMp3("audio.bin", "audio/mpeg"))
        assertFalse(AudioFileTypes.isMp3("song.flac", "audio/flac"))
    }
}
