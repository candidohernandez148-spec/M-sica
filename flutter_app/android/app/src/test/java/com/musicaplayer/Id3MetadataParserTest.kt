package com.musicaplayer

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Id3MetadataParserTest {
    private fun synchsafe(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7f).toByte(),
        ((value shr 14) and 0x7f).toByte(),
        ((value shr 7) and 0x7f).toByte(),
        (value and 0x7f).toByte()
    )

    private fun frame(id: String, payload: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(id.toByteArray(Charsets.ISO_8859_1))
        output.write(synchsafe(payload.size))
        output.write(byteArrayOf(0, 0))
        output.write(payload)
        return output.toByteArray()
    }

    private fun tag(vararg frames: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        frames.forEach { frame -> body.write(frame) }
        val payload = body.toByteArray()
        val output = ByteArrayOutputStream()
        output.write(byteArrayOf(0x49, 0x44, 0x33, 4, 0, 0))
        output.write(synchsafe(payload.size))
        output.write(payload)
        return output.toByteArray()
    }

    private fun frameV23(id: String, payload: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(id.toByteArray(Charsets.ISO_8859_1))
        output.write(byteArrayOf(
            ((payload.size shr 24) and 0xff).toByte(),
            ((payload.size shr 16) and 0xff).toByte(),
            ((payload.size shr 8) and 0xff).toByte(),
            (payload.size and 0xff).toByte(),
            0, 0
        ))
        output.write(payload)
        return output.toByteArray()
    }

    private fun frameV22(id: String, payload: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(id.toByteArray(Charsets.ISO_8859_1))
        output.write(byteArrayOf(
            ((payload.size shr 16) and 0xff).toByte(),
            ((payload.size shr 8) and 0xff).toByte(),
            (payload.size and 0xff).toByte()
        ))
        output.write(payload)
        return output.toByteArray()
    }

    private fun versionedTag(major: Int, frames: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(byteArrayOf(0x49, 0x44, 0x33, major.toByte(), 0, 0))
        output.write(synchsafe(frames.size))
        output.write(frames)
        return output.toByteArray()
    }

    @Test
    fun readsId3v23AndV22TextFrames() {
        val v23 = Id3MetadataParser.parse(versionedTag(
            3, frameV23("TIT2", byteArrayOf(3) + "Versión 2.3".toByteArray())
        ))
        val v22 = Id3MetadataParser.parse(versionedTag(
            2, frameV22("TT2", byteArrayOf(3) + "Versión 2.2".toByteArray())
        ))

        assertEquals("Versión 2.3", v23["TITLE"])
        assertEquals("Versión 2.2", v22["TITLE"])
    }

    @Test
    fun readsCommonTagsAndIsrc() {
        val result = Id3MetadataParser.parse(tag(
            frame("TIT2", byteArrayOf(3) + "Título".toByteArray()),
            frame("TPE1", byteArrayOf(3) + "Artista".toByteArray()),
            frame("TALB", byteArrayOf(3) + "Álbum".toByteArray()),
            frame("TSRC", byteArrayOf(3) + "USRC17607839".toByteArray()),
            frame("TRCK", byteArrayOf(3) + "4/12".toByteArray()),
            frame("TPOS", byteArrayOf(3) + "2/3".toByteArray()),
            frame("TXXX", byteArrayOf(3) + "BPM".toByteArray() + byteArrayOf(0) + "124".toByteArray())
        ))

        assertEquals("Título", result["TITLE"])
        assertEquals("Artista", result["ARTIST"])
        assertEquals("Álbum", result["ALBUM"])
        assertEquals("USRC17607839", result["ISRC"])
        assertEquals("4", result["TRACKNUMBER"])
        assertEquals("12", result["TRACKTOTAL"])
        assertEquals("2", result["DISCNUMBER"])
        assertEquals("3", result["DISCTOTAL"])
        assertEquals("124", result["BPM"])
    }

    @Test
    fun readsUnsynchronizedLyrics() {
        val uslt = byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(0) +
            "Descripción".toByteArray() + byteArrayOf(0) + "Primera línea\nSegunda línea".toByteArray()
        val result = Id3MetadataParser.parse(tag(frame("USLT", uslt)))

        assertEquals("Primera línea\nSegunda línea", result["UNSYNCEDLYRICS"])
        assertEquals("Primera línea\nSegunda línea", result["LYRICS"])
    }

    @Test
    fun readsSynchronizedLyricsAndConvertsMpegFrameTimestamps() {
        val sylt = ByteArrayOutputStream().apply {
            write(3)
            write("eng".toByteArray())
            write(2) // MPEG frames
            write(1) // Lyrics content type
            write(0) // Empty descriptor
            write("Línea uno".toByteArray())
            write(0)
            write(byteArrayOf(0, 0, 0, 75)) // 1 second at 75 frames/sec
            write("Línea dos".toByteArray())
            write(0)
            write(byteArrayOf(0, 0, 0, 150.toByte())) // 2 seconds
        }.toByteArray()
        val result = Id3MetadataParser.parse(tag(frame("SYLT", sylt)))

        assertEquals("[00:01.00]Línea uno\n[00:02.00]Línea dos", result["SYNCEDLYRICS"])
        assertEquals(result["SYNCEDLYRICS"], result["LYRICS"])
    }

    @Test
    fun rejectsMalformedOrOversizedTagsWithoutThrowing() {
        assertTrue(Id3MetadataParser.parse(byteArrayOf(1, 2, 3)).isEmpty())
        val oversized = byteArrayOf(0x49, 0x44, 0x33, 4, 0, 0, 0x7f, 0x7f, 0x7f, 0x7f)
        assertTrue(Id3MetadataParser.parse(oversized).isEmpty())
    }
}
