package com.musicaplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFileTypesTest {
    @Test fun acceptsOnlyFlac() {
        listOf("track.flac", "TRACK.FLAC").forEach {
            assertTrue(it, AudioFileTypes.isSupportedName(it))
        }
        listOf("track.mp3", "TRACK.MP3", "track.m4a", "track.alac", "track.wav",
            "track.ogg", "track.opus", "track.aac", "track.wma", "track.txt").forEach {
            assertFalse(it, AudioFileTypes.isSupportedName(it))
        }
    }

    @Test fun acceptsOnlyFlacPickerMimeTypes() {
        assertTrue(AudioFileTypes.isSupported(null, "audio/flac"))
        assertFalse(AudioFileTypes.isSupported(null, "audio/mpeg"))
        assertFalse(AudioFileTypes.isSupported("track.mp3", "audio/mpeg"))
        assertFalse(AudioFileTypes.isSupported("track.aac", "audio/aac"))
        assertFalse(AudioFileTypes.isSupported("track.wma", "audio/x-ms-wma"))
        assertFalse(AudioFileTypes.isSupported("track.m4a", "audio/mp4"))
    }

    @Test fun detectsMp3ByExtensionOrMimeType() {
        assertTrue(AudioFileTypes.isMp3("song.MP3", null))
        assertTrue(AudioFileTypes.isMp3("audio.bin", "audio/mpeg"))
        assertFalse(AudioFileTypes.isMp3("song.flac", "audio/flac"))
    }
}
