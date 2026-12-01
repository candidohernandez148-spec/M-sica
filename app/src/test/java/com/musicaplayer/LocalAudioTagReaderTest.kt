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
    fun ignoresUnsupportedTagReaderRequests() {
        listOf("m4a", "alac", "wav", "ogg", "opus").forEach { extension ->
            val result = LocalAudioTagReader.read("not a flac file".byteInputStream(), extension)
            assertTrue("$extension should not be parsed", result.values.isEmpty())
            assertFalse("$extension should not return artwork", result.artwork != null)
        }
    }

    @Test
    fun readsMp3Id3TagsArtworkAndSynchronizedLyrics() {
        val frames = listOf(
            id3Frame("TIT2", textFrame("Tema MP3")),
            id3Frame("TPE1", textFrame("Artista MP3")),
            id3Frame("TALB", textFrame("Álbum MP3")),
            id3Frame("TPE2", textFrame("Artista del álbum")),
            id3Frame("TCON", textFrame("Rock")),
            id3Frame("TRCK", textFrame("3/12")),
            id3Frame("USLT", byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(0) + "Letra normal".toByteArray()),
            id3Frame("SYLT", byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(2, 1, 0) +
                "Línea sincronizada".toByteArray() + byteArrayOf(0) + be32(61_250)),
            id3Frame("APIC", byteArrayOf(3) + "image/png".toByteArray() + byteArrayOf(0, 3, 0) +
                byteArrayOf(8, 7, 6, 5))
        ).fold(ByteArrayOutputStream()) { out, frame -> out.apply { write(frame) } }.toByteArray()
        val result = LocalAudioTagReader.read(id3Tag(frames).inputStream(), "mp3")
        assertEquals("Tema MP3", result.title)
        assertEquals("Artista MP3", result.artist)
        assertEquals("Álbum MP3", result.album)
        assertEquals("Artista del álbum", result.albumArtist)
        assertEquals("Rock", result.genre)
        assertEquals("3/12", result.trackNumber)
        assertEquals("[01:01.25]Línea sincronizada", result.lyrics)
        assertEquals(61_250L, LocalLyricsParser.parse(result.lyrics).first().timeMs)
        assertTrue(result.artwork!!.contentEquals(byteArrayOf(8, 7, 6, 5)))
    }

    @Test
    fun readsMp3Id3v24SynchsafeFrameSizes() {
        val frames = id3FrameV24("TIT2", textFrame("ID3 versión 2.4")) +
            id3FrameV24(
                "SYLT",
                byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(2, 1, 0) +
                    "Primera línea".toByteArray() + byteArrayOf(0) + be32(2_500)
            )
        val result = LocalAudioTagReader.read(id3Tag(frames, version = 4).inputStream(), "mp3")
        assertEquals("ID3 versión 2.4", result.title)
        assertEquals("[00:02.50]Primera línea", result.lyrics)
    }

    @Test
    fun readsMp3UnsynchronizedLyricsWhenNoSyltFrameExists() {
        val frames = id3Frame(
            "USLT",
            byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(0) + "Solo texto".toByteArray()
        )
        val result = LocalAudioTagReader.read(id3Tag(frames).inputStream(), "mp3")
        assertEquals("Solo texto", result.lyrics)
        assertTrue(LocalLyricsParser.parse(result.lyrics).all { it.timeMs == null })
    }

    @Test
    fun ignoresMalformedAndUnsupportedMp3MetadataSafely() {
        val result = LocalAudioTagReader.read(byteArrayOf(1, 2, 3, 4).inputStream(), "mp3")
        assertTrue(result.values.isEmpty())
        assertTrue(result.artwork == null)
        val unsupported = LocalAudioTagReader.read("not an audio file".byteInputStream(), "wav")
        assertTrue(unsupported.values.isEmpty())
    }

    private fun textFrame(value: String): ByteArray = byteArrayOf(3) + value.toByteArray(Charsets.UTF_8)

    private fun id3Frame(id: String, body: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(id.toByteArray(Charsets.ISO_8859_1))
        write(be32(body.size))
        write(byteArrayOf(0, 0))
        write(body)
    }.toByteArray()

    private fun id3FrameV24(id: String, body: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(id.toByteArray(Charsets.ISO_8859_1))
        write(byteArrayOf(
            ((body.size shr 21) and 0x7F).toByte(),
            ((body.size shr 14) and 0x7F).toByte(),
            ((body.size shr 7) and 0x7F).toByte(),
            (body.size and 0x7F).toByte()
        ))
        write(byteArrayOf(0, 0))
        write(body)
    }.toByteArray()

    private fun id3Tag(frames: ByteArray, version: Int = 3): ByteArray {
        val size = frames.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), version.toByte(), 0, 0,
            ((size shr 21) and 0x7F).toByte(),
            ((size shr 14) and 0x7F).toByte(),
            ((size shr 7) and 0x7F).toByte(),
            (size and 0x7F).toByte()
        )
        return header + frames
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
