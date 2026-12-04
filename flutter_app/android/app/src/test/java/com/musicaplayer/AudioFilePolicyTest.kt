package com.musicaplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFilePolicyTest {
    @Test
    fun acceptsOnlySupportedAudioContainersCaseInsensitively() {
        listOf("song.flac", "song.MP3", "song.wav", "song.ogg", "song.opus",
            "song.m4a", "song.aac", "song.aif", "song.aiff").forEach {
            assertTrue("$it should be audio", AudioFilePolicy.isSupportedAudioName(it))
        }
    }

    @Test
    fun rejectsImagesVideoDocumentsAndUnknownExtensions() {
        listOf(
            "cover.jpg", "cover.png", "cover.webp", "cover.gif", "cover.bmp",
            "clip.mp4", "clip.mkv", "book.pdf", "document.docx", "archive.zip",
            "song.lrc", "song.txt", "album.cue", "song.alac", "README"
        ).forEach {
            assertFalse("$it must not enter the audio library",
                AudioFilePolicy.isSupportedAudioName(it))
        }
    }

    @Test
    fun rejectsMissingOrMalformedNames() {
        assertNull(AudioFilePolicy.extensionOf(null))
        assertNull(AudioFilePolicy.extensionOf(""))
        assertNull(AudioFilePolicy.extensionOf(".hidden"))
        assertNull(AudioFilePolicy.extensionOf("song."))
    }
}
