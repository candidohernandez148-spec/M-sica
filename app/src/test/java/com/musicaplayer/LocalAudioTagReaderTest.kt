package com.musicaplayer

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioTagReaderTest {
    @Test
    fun readsFlacVorbisCommentsAndEmbeddedLyrics() {
        val comments = vorbisComments("TITLE=Tema FLAC", "ARTIST=Artista", "LYRICS=[00:01.00]Primera línea")
        val block = byteArrayOf(0x84.toByte(), ((comments.size shr 16) and 255).toByte(),
            ((comments.size shr 8) and 255).toByte(), (comments.size and 255).toByte()) + comments
        val result = LocalAudioTagReader.read(("fLaC".toByteArray() + block).inputStream(), "flac")
        assertEquals("Tema FLAC", result.title)
        assertEquals("Artista", result.artist)
        assertEquals("[00:01.00]Primera línea", result.lyrics)
        assertEquals(1_000L, LocalLyricsParser.parse(result.lyrics).first().timeMs)
    }

    @Test
    fun readsOpusTagsFromOggPage() {
        val packet = "OpusTags".toByteArray() + vorbisComments("TITLE=Tema Opus", "ALBUM=Disco")
        require(packet.size < 255)
        val pageHeader = ByteArray(27).apply {
            "OggS".toByteArray().copyInto(this, 0)
            this[26] = 1
        }
        val page = ByteArrayOutputStream().apply {
            write(pageHeader)
            write(packet.size)
            write(packet)
        }.toByteArray()
        val result = LocalAudioTagReader.read(page.inputStream(), "opus")
        assertEquals("Tema Opus", result.title)
        assertEquals("Disco", result.album)
    }

    @Test
    fun readsWavInfoMetadata() {
        val info = ByteArrayOutputStream().apply {
            write("INFO".toByteArray())
            write(wavInfo("INAM", "Tema WAV"))
            write(wavInfo("IART", "Artista WAV"))
        }.toByteArray()
        val list = "LIST".toByteArray() + le32(info.size) + info + if (info.size % 2 == 1) byteArrayOf(0) else byteArrayOf()
        val body = "WAVE".toByteArray() + list
        val riff = "RIFF".toByteArray() + le32(body.size) + body
        val result = LocalAudioTagReader.read(riff.inputStream(), "wav")
        assertEquals("Tema WAV", result.title)
        assertEquals("Artista WAV", result.artist)
    }

    @Test
    fun readsM4aIlstLyricsAndArtwork() {
        val title = atom("©nam", atom("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + "Tema M4A".toByteArray()))
        val lyrics = atom("©lyr", atom("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + "[00:02.00]Letra".toByteArray()))
        val coverBytes = byteArrayOf(1, 2, 3, 4)
        val cover = atom("covr", atom("data", byteArrayOf(0, 0, 0, 13, 0, 0, 0, 0) + coverBytes))
        val ilst = atom("ilst", title + lyrics + cover)
        val meta = atom("meta", byteArrayOf(0, 0, 0, 0) + ilst)
        val moov = atom("moov", atom("udta", meta))
        val result = LocalAudioTagReader.read(moov.inputStream(), "m4a")
        assertEquals("Tema M4A", result.title)
        assertEquals("[00:02.00]Letra", result.lyrics)
        assertNotNull(result.artwork)
        assertTrue(result.artwork!!.contentEquals(coverBytes))
    }

    private fun vorbisComments(vararg values: String): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeInt(value: Int) {
            out.write(byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte()))
        }
        val vendor = "Música".toByteArray()
        writeInt(vendor.size); out.write(vendor); writeInt(values.size)
        values.forEach { value ->
            val bytes = value.toByteArray()
            writeInt(bytes.size); out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun atom(type: String, body: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
        val size = body.size + 8
        return byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte()) +
            typeBytes + body
    }

    private fun le32(value: Int): ByteArray =
        byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())

    private fun wavInfo(key: String, value: String): ByteArray {
        val text = value.toByteArray() + byteArrayOf(0)
        return key.toByteArray() + le32(text.size) + text + if (text.size % 2 == 1) byteArrayOf(0) else byteArrayOf()
    }
}
