package com.musicaplayer

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Bounded ID3v2 parser for embedded MP3 tags. It supports v2.2, v2.3 and v2.4
 * text frames plus USLT/SYLT lyrics. Audio payload bytes are never parsed here.
 */
internal object Id3MetadataParser {
    private const val MAX_TAG_BYTES = 16 * 1024 * 1024

    fun parse(data: ByteArray): Map<String, String> {
        if (data.size < 10 || data[0] != 0x49.toByte() ||
            data[1] != 0x44.toByte() || data[2] != 0x33.toByte()
        ) return emptyMap()

        val major = data[3].toInt() and 0xff
        if (major !in 2..4) return emptyMap()
        val flags = data[5].toInt() and 0xff
        val tagSize = synchsafe(data, 6)
        if (tagSize < 0 || tagSize > MAX_TAG_BYTES || data.size < 10 + tagSize) return emptyMap()

        if (major == 2 && flags and 0x40 != 0) return emptyMap() // compressed v2.2 tags
        val source = data.copyOfRange(10, 10 + tagSize)
        val body = if (flags and 0x80 != 0) removeUnsynchronization(source) else source
        var offset = 0
        if (major >= 3 && flags and 0x40 != 0 && body.size >= 4) {
            val extendedSize = if (major == 4) synchsafe(body, 0)
                else ByteBuffer.wrap(body, 0, 4).order(ByteOrder.BIG_ENDIAN).int
            if (extendedSize > 0) offset = if (major == 4) extendedSize else 4 + extendedSize
        }
        if (offset < 0 || offset > body.size) return emptyMap()

        val tags = linkedMapOf<String, String>()
        while (offset < body.size) {
            val frameHeaderSize = if (major == 2) 6 else 10
            if (offset + frameHeaderSize > body.size) break
            val idLength = if (major == 2) 3 else 4
            val frameId = String(body, offset, idLength, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' }) break
            if (frameId.any { it.code !in 0x20..0x5a }) break

            val frameSize = when {
                major == 2 -> ((body[offset + 3].toInt() and 0xff) shl 16) or
                    ((body[offset + 4].toInt() and 0xff) shl 8) or
                    (body[offset + 5].toInt() and 0xff)
                major == 4 -> synchsafe(body, offset + 4)
                else -> ByteBuffer.wrap(body, offset + 4, 4).order(ByteOrder.BIG_ENDIAN).int
            }
            if (frameSize <= 0 || frameSize > body.size - offset - frameHeaderSize) break
            val frameStart = offset + frameHeaderSize
            var frame = body.copyOfRange(frameStart, frameStart + frameSize)
            offset = frameStart + frameSize

            if (major >= 3) {
                val formatFlags = body[frameStart - 1].toInt() and 0xff
                if ((major == 3 && formatFlags and 0xc0 != 0) ||
                    (major == 4 && formatFlags and 0x0c != 0)
                ) continue
                var prefixBytes = 0
                if (major == 3 && formatFlags and 0x20 != 0) prefixBytes++
                if (major == 4) {
                    if (formatFlags and 0x40 != 0) prefixBytes++
                    if (formatFlags and 0x02 != 0) frame = removeUnsynchronization(frame)
                    if (formatFlags and 0x01 != 0) prefixBytes += 4
                }
                if (prefixBytes > frame.size) continue
                if (prefixBytes > 0) frame = frame.copyOfRange(prefixBytes, frame.size)
            }

            when (frameId) {
                "TIT2", "TT2" -> text(frame)?.let { tags["TITLE"] = it }
                "TPE1", "TP1" -> text(frame)?.let { tags["ARTIST"] = it }
                "TALB", "TAL" -> text(frame)?.let { tags["ALBUM"] = it }
                "TPE2", "TP2" -> text(frame)?.let { tags["ALBUMARTIST"] = it }
                "TDRC", "TYER", "TYE" -> text(frame)?.let { tags["DATE"] = it }
                "TCON", "TCO" -> text(frame)?.let { tags["GENRE"] = it }
                "TRCK", "TRK" -> text(frame)?.let {
                    tags["TRACKNUMBER"] = it.substringBefore('/')
                    it.substringAfter('/', "").takeIf(String::isNotBlank)?.let { total -> tags["TRACKTOTAL"] = total }
                }
                "TPOS", "TPA" -> text(frame)?.let {
                    tags["DISCNUMBER"] = it.substringBefore('/')
                    it.substringAfter('/', "").takeIf(String::isNotBlank)?.let { total -> tags["DISCTOTAL"] = total }
                }
                "TSRC", "TRC" -> text(frame)?.let { tags["ISRC"] = it }
                "TCOM", "TCM" -> text(frame)?.let { tags["COMPOSER"] = it }
                "TEXT", "TXT" -> text(frame)?.let { tags["LYRICIST"] = it }
                "TPUB", "TPB" -> text(frame)?.let { tags["PUBLISHER"] = it }
                "TCOP", "TCR" -> text(frame)?.let { tags["COPYRIGHT"] = it }
                "TBPM", "TBP" -> text(frame)?.let { tags["BPM"] = it }
                "TXXX", "TXX" -> userText(frame)?.let { (key, value) -> tags[key.uppercase(Locale.ROOT)] = value }
                "USLT", "ULT" -> unsynchronizedLyrics(frame)?.let {
                    tags["UNSYNCEDLYRICS"] = it
                    if (tags["LYRICS"].isNullOrBlank()) tags["LYRICS"] = it
                }
                "SYLT", "SLT" -> synchronizedLyrics(frame)?.let {
                    tags["SYNCEDLYRICS"] = it
                    tags["LYRICS"] = it
                }
                "COMM", "COM" -> comment(frame)?.let { tags["COMMENT"] = it }
            }
            if (frameId == "USLT" || frameId == "ULT") tags[frameId] = tags["UNSYNCEDLYRICS"].orEmpty()
            else if (frameId == "SYLT" || frameId == "SLT") tags[frameId] = tags["SYNCEDLYRICS"].orEmpty()
            else if (frameId.startsWith("T") && frameId != "TXXX" && frameId != "TXX") {
                tags[frameId] = text(frame).orEmpty()
            }
        }
        return tags
    }

    private fun synchsafe(bytes: ByteArray, offset: Int): Int {
        if (offset < 0 || offset + 4 > bytes.size) return -1
        val a = bytes[offset].toInt() and 0xff
        val b = bytes[offset + 1].toInt() and 0xff
        val c = bytes[offset + 2].toInt() and 0xff
        val d = bytes[offset + 3].toInt() and 0xff
        if ((a or b or c or d) and 0x80 != 0) return -1
        return (a shl 21) or (b shl 14) or (c shl 7) or d
    }

    private fun removeUnsynchronization(source: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(source.size)
        var index = 0
        while (index < source.size) {
            val current = source[index]
            output.write(current.toInt())
            if (current == 0xff.toByte() && index + 1 < source.size && source[index + 1] == 0.toByte()) index++
            index++
        }
        return output.toByteArray()
    }

    private fun decode(bytes: ByteArray, start: Int, end: Int, encoding: Int): String {
        if (start >= end || start < 0 || end > bytes.size) return ""
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(bytes, start, end - start, charset)
    }

    private fun text(frame: ByteArray): String? {
        if (frame.isEmpty()) return null
        val value = decode(frame, 1, frame.size, frame[0].toInt() and 0xff)
            .replace('\u0000', ' ').trim()
        return value.takeIf(String::isNotBlank)
    }

    private fun terminatorEnd(bytes: ByteArray, start: Int, encoding: Int): Int {
        val wide = encoding == 1 || encoding == 2
        var index = start
        while (index < bytes.size) {
            if (bytes[index] == 0.toByte() &&
                (!wide || index + 1 >= bytes.size || bytes[index + 1] == 0.toByte())
            ) return if (wide) (index + 2).coerceAtMost(bytes.size) else index + 1
            index += if (wide) 2 else 1
        }
        return bytes.size
    }

    private fun userText(frame: ByteArray): Pair<String, String>? {
        if (frame.isEmpty()) return null
        val encoding = frame[0].toInt() and 0xff
        val end = terminatorEnd(frame, 1, encoding)
        val keyEnd = if (encoding == 1 || encoding == 2) (end - 2).coerceAtLeast(1) else (end - 1).coerceAtLeast(1)
        val key = decode(frame, 1, keyEnd, encoding).trim()
        val value = decode(frame, end, frame.size, encoding).replace('\u0000', ' ').trim()
        return if (key.isNotBlank() && value.isNotBlank()) key to value else null
    }

    private fun unsynchronizedLyrics(frame: ByteArray): String? = describedText(frame)

    private fun comment(frame: ByteArray): String? = describedText(frame)

    private fun describedText(frame: ByteArray): String? {
        if (frame.size < 5) return null
        val encoding = frame[0].toInt() and 0xff
        val start = terminatorEnd(frame, 4, encoding)
        val value = decode(frame, start, frame.size, encoding).replace('\u0000', ' ').trim()
        return value.takeIf(String::isNotBlank)
    }

    private fun synchronizedLyrics(frame: ByteArray): String? {
        if (frame.size < 10) return null
        val encoding = frame[0].toInt() and 0xff
        val timestampFormat = frame[4].toInt() and 0xff
        var cursor = terminatorEnd(frame, 6, encoding)
        val lines = mutableListOf<String>()
        while (cursor < frame.size) {
            val textEnd = terminatorEnd(frame, cursor, encoding)
            val textEndExclusive = if (encoding == 1 || encoding == 2) (textEnd - 2).coerceAtLeast(cursor) else (textEnd - 1).coerceAtLeast(cursor)
            val lyric = decode(frame, cursor, textEndExclusive, encoding).replace('\u0000', ' ').trim()
            cursor = textEnd
            if (cursor + 4 > frame.size) break
            val timestamp = ((frame[cursor].toLong() and 0xff) shl 24) or
                ((frame[cursor + 1].toLong() and 0xff) shl 16) or
                ((frame[cursor + 2].toLong() and 0xff) shl 8) or
                (frame[cursor + 3].toLong() and 0xff)
            cursor += 4
            if (lyric.isNotEmpty()) {
                val millis = if (timestampFormat == 2) timestamp * 1000L / 75L else timestamp
                val minutes = millis / 60_000L
                val seconds = (millis % 60_000L) / 1000.0
                lines += String.format(Locale.ROOT, "[%02d:%05.2f]%s", minutes, seconds, lyric)
            }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }
}
