package com.musicaplayer

import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

/**
 * Reads lyrics stored in the Vorbis Comment metadata block of a FLAC stream.
 * Supports the common LYRICS, UNSYNCEDLYRICS and SYNCEDLYRICS fields.
 */
object FlacVorbisCommentReader {
    private val lyricKeys = listOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "LYRICSENG", "UNSYNCEDLYRICSENG")

    fun readLyrics(input: InputStream): String {
        val marker = ByteArray(4)
        if (!readFully(input, marker) || !marker.contentEquals(byteArrayOf(0x66, 0x4C, 0x61, 0x43))) return ""
        while (true) {
            val header = ByteArray(4)
            if (!readFully(input, header)) return ""
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
            if (length > 16 * 1024 * 1024) return ""
            if (type == 4) {
                val block = ByteArray(length)
                if (!readFully(input, block)) return ""
                return parseCommentBlock(block)
            }
            if (!skipFully(input, length)) return ""
            if (last) return ""
        }
    }

    private fun parseCommentBlock(block: ByteArray): String {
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

        readText() ?: return "" // vendor string
        val count = readLeInt() ?: return ""
        if (count < 0 || count > 100_000) return ""
        val values = LinkedHashMap<String, String>()
        repeat(count) {
            val comment = readText() ?: return@repeat
            val separator = comment.indexOf('=')
            if (separator > 0) {
                val key = comment.substring(0, separator).uppercase()
                if (key in lyricKeys && values[key].isNullOrBlank()) {
                    values[key] = comment.substring(separator + 1).replace("\\r\\n", "\\n").trim()
                }
            }
        }
        return lyricKeys.firstNotNullOfOrNull { values[it]?.takeIf(String::isNotBlank) }.orEmpty()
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
            if (skipped > 0) {
                remaining -= skipped
            } else {
                val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (count < 0) return false
                remaining -= count
            }
        }
        return true
    }
}
