package com.musicaplayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContainerCommentParserTest {
    private fun le32(value: Int): ByteArray = ByteBuffer.allocate(4)
        .order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()

    private fun vorbisComments(vararg entries: String): ByteArray {
        val vendor = "test".toByteArray()
        val out = ByteArrayOutputStream()
        out.write(le32(vendor.size))
        out.write(vendor)
        out.write(le32(entries.size))
        entries.forEach {
            val bytes = it.toByteArray()
            out.write(le32(bytes.size))
            out.write(bytes)
        }
        return out.toByteArray()
    }

    @Test
    fun extractsOpusTagsFromOggWithoutReadingAudioPackets() {
        val head = "OpusHead".toByteArray()
        val tags = "OpusTags".toByteArray() + vorbisComments("TITLE=Ogg title", "LYRICS=Embedded line")
        val body = head + tags
        val page = ByteArrayOutputStream()
        page.write("OggS".toByteArray())
        page.write(byteArrayOf(0, 2)) // version, header type
        page.write(ByteArray(20)) // granule position, serial, sequence, checksum
        page.write(2) // two lacing values
        page.write(byteArrayOf(head.size.toByte(), tags.size.toByte()))
        page.write(body)

        val result = ContainerCommentParser.readOggComments(ByteArrayInputStream(page.toByteArray()))
        assertNotNull(result)
        assertArrayEquals("fLaC".toByteArray(), result!!.copyOfRange(0, 4))
        assertTrue(result.size > 12)
    }

    @Test
    fun extractsWavInfoTagsAndWrapsThemForRustVorbisParser() {
        val info = ByteArrayOutputStream()
        val title = "WAV title\u0000".toByteArray()
        info.write("INAM".toByteArray())
        info.write(le32(title.size))
        info.write(title)
        val artist = "WAV artist\u0000".toByteArray()
        info.write("IART".toByteArray())
        info.write(le32(artist.size))
        info.write(artist)
        if ((title.size and 1) != 0) info.write(0)
        if ((artist.size and 1) != 0) info.write(0)

        val listPayload = "INFO".toByteArray() + info.toByteArray()
        val wav = ByteArrayOutputStream()
        wav.write("RIFF".toByteArray())
        wav.write(le32(4 + 8 + listPayload.size))
        wav.write("WAVE".toByteArray())
        wav.write("LIST".toByteArray())
        wav.write(le32(listPayload.size))
        wav.write(listPayload)
        if ((listPayload.size and 1) != 0) wav.write(0)

        val result = ContainerCommentParser.readWavInfo(ByteArrayInputStream(wav.toByteArray()))
        assertNotNull(result)
        assertArrayEquals("fLaC".toByteArray(), result!!.copyOfRange(0, 4))
    }

    @Test
    fun rejectsNonOggAndNonWaveInput() {
        assertTrue(ContainerCommentParser.readOggComments(ByteArrayInputStream(byteArrayOf(1, 2, 3))) == null)
        assertTrue(ContainerCommentParser.readWavInfo(ByteArrayInputStream(byteArrayOf(1, 2, 3))) == null)
    }
}
