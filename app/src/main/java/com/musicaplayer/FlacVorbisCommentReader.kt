package com.musicaplayer

import java.io.InputStream
import java.nio.charset.StandardCharsets

/** Reads Vorbis Comments from FLAC streams and exposes lyrics/ReplayGain helpers. */
object FlacVorbisCommentReader {
    private val lyricKeys = listOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "LYRICSENG", "UNSYNCEDLYRICSENG")

    fun readComments(input: InputStream): Map<String, String> {
        val marker = ByteArray(4)
        if (!readFully(input, marker) || !marker.contentEquals(byteArrayOf(0x66, 0x4C, 0x61, 0x43))) return emptyMap()
        while (true) {
            val header = ByteArray(4)
            if (!readFully(input, header)) return emptyMap()
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
            if (length > 16 * 1024 * 1024) return emptyMap()
            if (type == 4) {
                val block = ByteArray(length)
                if (!readFully(input, block)) return emptyMap()
                return parseCommentBlock(block)
            }
            if (!skipFully(input, length)) return emptyMap()
            if (last) return emptyMap()
        }
    }

    fun lyricsFromComments(comments: Map<String, String>): String =
        lyricKeys.firstNotNullOfOrNull { comments[it]?.replace("\\r\\n", "\\n")?.trim()?.takeIf(String::isNotBlank) }.orEmpty()

    fun replayGainTrackDb(comments: Map<String, String>): Float? =
        comments["REPLAYGAIN_TRACK_GAIN"]?.trim()?.removeSuffix("dB")?.trim()?.toFloatOrNull()
            ?.takeIf { it.isFinite() && it in -60f..24f }

    fun readLyrics(input: InputStream): String = lyricsFromComments(readComments(input))

    private fun parseCommentBlock(block: ByteArray): Map<String, String> {
        var offset = 0
        fun readLeInt(): Int? {
            if (offset + 4 > block.size) return null
            val value = (block[offset].toInt() and 0xFF) or
                ((block[offset + 1].toInt() and 0xFF) shl 8) or
                ((block[offset + 2].toInt() and 0xFF) shl 16) or
                ((block[offset + 3].toInt() and 0xFF) shl 24)
            offset += 4
            return value
        }
        fun readText(): String? {
            val size = readLeInt() ?: return null
            if (size < 0 || size > block.size - offset) return null
            val value = String(block, offset, size, StandardCharsets.UTF_8)
            offset += size
            return value
        }
        readText() ?: return emptyMap()
        val count = readLeInt() ?: return emptyMap()
        if (count < 0 || count > 100_000) return emptyMap()
        val values = LinkedHashMap<String, String>()
        repeat(count) {
            val comment = readText() ?: return@repeat
            val separator = comment.indexOf('=')
            if (separator > 0) values.putIfAbsent(comment.substring(0, separator).uppercase(), comment.substring(separator + 1))
        }
        return values
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val count = input.read(target, offset, target.size - offset)
            if (count < 0) return false
            offset += count
        }
        return true
    }

    private fun skipFully(input: InputStream, length: Int): Boolean {
        var remaining = length
        val buffer = ByteArray(8192)
        while (remaining > 0) {
            val skipped = input.skip(remaining.toLong()).toInt()
            if (skipped > 0) remaining -= skipped else {
                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (count < 0) return false
                remaining -= count
            }
        }
        return true
    }
}
