package com.musicaplayer

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioTagReaderTest {
    @Test
    fun readsFlacVorbisCommentsAndEmbeddedLyrics() {
        val comments = vorbisComments(
            "TITLE=Tema FLAC",
            "ARTIST=Artista",
            "ALBUM=Disco",
            "LYRICS=[00:01.00]Primera línea"
        )
        val result = LocalAudioTagReader.read(
            ("fLaC".toByteArray() + flacBlock(4, comments, last = true)).inputStream(),
            "flac"
        )
        assertEquals("Tema FLAC", result.title)
        assertEquals("Artista", result.artist)
        assertEquals("Disco", result.album)
        assertEquals("[00:01.00]Primera línea", result.lyrics)
        assertEquals(1_000L, LocalLyricsParser.parse(result.lyrics).first().timeMs)
    }

    @Test
    fun prefersEmbeddedSynchronizedLyricsOverUnsynchronizedLyrics() {
        val comments = vorbisComments(
            "LYRICS=Texto sin sincronizar",
            "SYNCEDLYRICS=[00:01.00]Línea sincronizada"
        )
        val result = LocalAudioTagReader.read(
            ("fLaC".toByteArray() + flacBlock(4, comments, last = true)).inputStream(),
            "flac"
        )
        assertEquals("[00:01.00]Línea sincronizada", result.lyrics)
        assertEquals(1_000L, LocalLyricsParser.parse(result.lyrics).first().timeMs)
    }

    @Test
    fun joinsRepeatedArtistCreditsAndRemovesDuplicates() {
        val comments = vorbisComments(
            "ARTIST=Artista A",
            "ARTIST=Artista B",
            "ARTIST=artista a",
            "ALBUMARTIST=Grupo principal",
            "ALBUM_ARTIST=Invitado"
        )
        val result = LocalAudioTagReader.read(
            ("fLaC".toByteArray() + flacBlock(4, comments, last = true)).inputStream(),
            "flac"
        )
        assertEquals("Artista A, Artista B", result.artist)
        assertEquals("Grupo principal, Invitado", result.albumArtist)
    }

    @Test
    fun prefersFrontCoverPictureOverOtherPictureTypes() {
        fun picture(type: Int, image: ByteArray): ByteArray = ByteArrayOutputStream().apply {
            write(be32(type))
            val mime = "image/png".toByteArray()
            write(be32(mime.size)); write(mime)
            write(be32(0))
            write(be32(1)); write(be32(1)); write(be32(24)); write(be32(0))
            write(be32(image.size)); write(image)
        }.toByteArray()

        val otherImage = byteArrayOf(1, 2, 3)
        val frontCover = byteArrayOf(9, 8, 7, 6)
        val stream = "fLaC".toByteArray() +
            flacBlock(6, picture(4, otherImage), last = false) +
            flacBlock(6, picture(3, frontCover), last = true)
        val result = LocalAudioTagReader.read(stream.inputStream(), "flac")
        assertTrue(result.artwork!!.contentEquals(frontCover))
    }

    @Test
    fun readsFlacEmbeddedPictureBlock() {
        val image = byteArrayOf(1, 2, 3, 4, 5)
        val picture = ByteArrayOutputStream().apply {
            write(be32(3))
            val mime = "image/png".toByteArray()
            write(be32(mime.size)); write(mime)
            write(be32(0))
            write(be32(1)); write(be32(1)); write(be32(24)); write(be32(0))
            write(be32(image.size)); write(image)
        }.toByteArray()
        val result = LocalAudioTagReader.read(
            ("fLaC".toByteArray() + flacBlock(6, picture, last = true)).inputStream(),
            "flac"
        )
        assertNotNull(result.artwork)
        assertTrue(result.artwork!!.contentEquals(image))
    }

    @Test
    fun ignoresEveryNonFlacTagReaderRequest() {
        listOf("mp3", "m4a", "alac", "wav", "ogg", "opus").forEach { extension ->
            val result = LocalAudioTagReader.read("not a flac file".byteInputStream(), extension)
            assertTrue("$extension should not be parsed", result.values.isEmpty())
            assertFalse("$extension should not return artwork", result.artwork != null)
        }
    }

    private fun vorbisComments(vararg values: String): ByteArray {
        val out = ByteArrayOutputStream()
        val vendor = "Música".toByteArray()
        out.write(le32(vendor.size)); out.write(vendor); out.write(le32(values.size))
        values.forEach { value ->
            val bytes = value.toByteArray()
            out.write(le32(bytes.size)); out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun flacBlock(type: Int, body: ByteArray, last: Boolean): ByteArray {
        val header = type or (if (last) 0x80 else 0)
        return byteArrayOf(
            header.toByte(),
            ((body.size shr 16) and 255).toByte(),
            ((body.size shr 8) and 255).toByte(),
            (body.size and 255).toByte()
        ) + body
    }

    private fun be32(value: Int): ByteArray = byteArrayOf(
        (value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte()
    )

    private fun le32(value: Int): ByteArray = byteArrayOf(
        value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte()
    )
}
