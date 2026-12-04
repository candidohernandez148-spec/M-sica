package com.musicaplayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp4MetadataParserTest {
    private fun atom(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size + 8).array())
        out.write(type.toByteArray(Charsets.ISO_8859_1))
        out.write(payload)
        return out.toByteArray()
    }

    @Test
    fun readsM4aTextAndEmbeddedLyricsFromMoovIlst() {
        fun data(value: String): ByteArray =
            atom("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + value.toByteArray())
        val title = atom("\u00a9nam", data("M4A title"))
        val artist = atom("\u00a9ART", data("M4A artist"))
        val lyrics = atom("\u00a9lyr", data("Embedded lyrics"))
        val ilst = atom("ilst", title + artist + lyrics)
        val meta = atom("meta", byteArrayOf(0, 0, 0, 0) + ilst)
        val udta = atom("udta", meta)
        val moov = atom("moov", udta)

        val result = Mp4MetadataParser.parse(ByteArrayInputStream(moov))
        assertEquals("M4A title", result["TITLE"])
        assertEquals("M4A artist", result["ARTIST"])
        assertEquals("Embedded lyrics", result["LYRICS"])
    }

    @Test
    fun skipsLargeAudioPayloadAndRejectsMalformedAtoms() {
        val ftyp = atom("ftyp", "M4A ".toByteArray())
        val mdat = atom("mdat", ByteArray(4096))
        val moov = atom("moov", atom("udta", atom("meta", byteArrayOf(0, 0, 0, 0) + atom("ilst", byteArrayOf()))))
        val result = Mp4MetadataParser.parse(ByteArrayInputStream(ftyp + mdat + moov))
        assertTrue(result.isEmpty())
        assertTrue(Mp4MetadataParser.parse(ByteArrayInputStream(byteArrayOf(1, 2, 3))).isEmpty())
    }
}
