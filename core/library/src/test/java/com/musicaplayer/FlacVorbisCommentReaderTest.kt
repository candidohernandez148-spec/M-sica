package com.musicaplayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Test

class FlacVorbisCommentReaderTest {
    @Test fun readsEmbeddedLyricsFromVorbisComments() {
        val block = commentBlock("TITLE=Song", "ARTIST=Artist", "LYRICS=First line\nSecond line")
        val stream = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x66, 0x4C, 0x61, 0x43))
            write(byteArrayOf(0x84.toByte(), ((block.size shr 16) and 0xFF).toByte(), ((block.size shr 8) and 0xFF).toByte(), (block.size and 0xFF).toByte()))
            write(block)
        }
        assertEquals("First line\nSecond line", FlacVorbisCommentReader.readLyrics(ByteArrayInputStream(stream.toByteArray())))
    }

    @Test fun prefersUnsyncedLyricsWhenLyricsFieldIsMissing() {
        val block = commentBlock("UNSYNCEDLYRICS=Embedded words")
        val stream = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x66, 0x4C, 0x61, 0x43))
            write(byteArrayOf(0x84.toByte(), 0, 0, block.size.toByte()))
            write(block)
        }
        assertEquals("Embedded words", FlacVorbisCommentReader.readLyrics(ByteArrayInputStream(stream.toByteArray())))
    }

    @Test fun readsReplayGainTrackGainFromVorbisComments() {
        val block = commentBlock("REPLAYGAIN_TRACK_GAIN=-7.25 dB", "TITLE=Song")
        val stream = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x66, 0x4C, 0x61, 0x43))
            write(byteArrayOf(0x84.toByte(), 0, 0, block.size.toByte()))
            write(block)
        }
        val comments = FlacVorbisCommentReader.readComments(ByteArrayInputStream(stream.toByteArray()))
        assertEquals(-7.25f, FlacVorbisCommentReader.replayGainTrackDb(comments)!!, 0.001f)
    }

    @Test fun rejectsOutOfRangeReplayGainValues() {
        assertEquals(null, FlacVorbisCommentReader.replayGainTrackDb(mapOf("REPLAYGAIN_TRACK_GAIN" to "99 dB")))
    }

    @Test fun ignoresNonFlacFiles() {
        assertEquals("", FlacVorbisCommentReader.readLyrics(ByteArrayInputStream("not flac".toByteArray())))
    }

    private fun commentBlock(vararg comments: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeLeInt(value: Int) {
            out.write(byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte()))
        }
        fun writeText(value: String) {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            writeLeInt(bytes.size)
            out.write(bytes)
        }
        writeText("test-vendor")
        writeLeInt(comments.size)
        comments.forEach(::writeText)
        return out.toByteArray()
    }
}
