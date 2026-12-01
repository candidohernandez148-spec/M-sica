package com.musicaplayer

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.util.Locale

/**
 * Read-only FLAC Vorbis-comment and MP3 ID3v2 metadata reader.
 * It never writes to the source URI and caps every retained metadata block and picture.
 */
data class AudioTagData(
    val values: Map<String, List<String>> = emptyMap(),
    val artwork: ByteArray? = null
) {
    fun first(vararg keys: String): String? = keys.asSequence()
        .mapNotNull { key -> values[key.uppercase(Locale.ROOT)]?.firstOrNull()?.trim() }
        .firstOrNull { it.isNotEmpty() }

    /** Preserve repeated FLAC artist credits while removing case-insensitive duplicates. */
    fun joined(vararg keys: String): String? = keys.asSequence()
        .flatMap { key -> values[key.uppercase(Locale.ROOT)].orEmpty().asSequence() }
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinctBy { it.lowercase(Locale.ROOT) }
        .joinToString(", ")
        .takeIf(String::isNotEmpty)

    val title get() = first("TITLE", "©NAM")
    val artist get() = joined("ARTIST", "PERFORMER", "©ART")
    val album get() = first("ALBUM", "©ALB")
    val albumArtist get() = joined("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST", "AART", "©AART")
    val genre get() = first("GENRE", "©GEN")
    val year get() = first("DATE", "YEAR", "©DAY")
    val trackNumber get() = first("TRACKNUMBER", "TRACK", "TRKN", "TRACK NO")
    val trackTotal get() = first("TRACKTOTAL", "TOTALTRACKS")
    val discNumber get() = first("DISCNUMBER", "DISC", "DISK", "DISKNUMBER")
    val discTotal get() = first("DISCTOTAL", "TOTALDISCS")
    val isrc get() = first("ISRC")
    val replayGainTrack get() = first("REPLAYGAIN_TRACK_GAIN")
    val replayGainAlbum get() = first("REPLAYGAIN_ALBUM_GAIN")
    val composer get() = first("COMPOSER", "©WRT")
    val lyricist get() = first("LYRICIST", "TEXT")
    val lyrics get() = first("SYNCEDLYRICS", "SYNCED LYRICS", "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "©LYR")
    val comment get() = first("COMMENT", "DESCRIPTION", "©CMT")
    val publisher get() = first("LABEL", "PUBLISHER", "©PUB")
    val copyright get() = first("COPYRIGHT", "©CPY")
}

object LocalAudioTagReader {
    private const val MAX_TAG_BLOCK = 12 * 1024 * 1024
    private const val MAX_ARTWORK_BYTES = 8 * 1024 * 1024
    private const val MAX_TEXT = 64 * 1024

    fun read(context: Context, uri: Uri, extension: String): AudioTagData {
        if (!LocalAudioFormatPolicy.isSupportedFileName("audio.$extension")) return AudioTagData()
        val stream = context.contentResolver.openInputStream(uri) ?: return AudioTagData()
        return stream.use { input ->
            runCatching { read(input, extension) }.getOrDefault(AudioTagData())
        }
    }

    internal fun read(input: InputStream, extension: String): AudioTagData {
        val tags = linkedMapOf<String, MutableList<String>>()
        val artwork = when (extension.lowercase(Locale.ROOT)) {
            "flac" -> readFlac(input, tags)
            "mp3" -> readId3(input, tags)
            else -> return AudioTagData()
        }
        return AudioTagData(tags.mapValues { it.value.toList() }, artwork)
    }

    private fun readId3(input: InputStream, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        val header = ByteArray(10)
        if (runCatching { DataInputStream(input).readFully(header) }.isFailure) return null
        if (String(header, 0, 3, Charsets.ISO_8859_1) != "ID3") return null
        val major = header[3].toInt() and 255
        if (major !in 2..4) return null
        val flags = header[5].toInt() and 255
        val tagSize = synchsafeInt(header, 6) ?: return null
        if (tagSize !in 1..MAX_TAG_BLOCK) return null
        val raw = ByteArray(tagSize)
        if (runCatching { DataInputStream(input).readFully(raw) }.isFailure) return null
        val body = if ((flags and 0x80) != 0) removeUnsynchronization(raw) else raw
        var offset = 0
        if ((flags and 0x40) != 0 && body.size >= 4) {
            val extendedSize = if (major == 4) synchsafeInt(body, 0) else int32(body, 0)
            if (extendedSize != null && extendedSize > 0) {
                offset = if (major == 4) extendedSize else 4 + extendedSize
                if (offset !in 0..body.size) offset = 0
            }
        }
        var picture: ParsedPicture? = null
        val headerSize = if (major == 2) 6 else 10
        while (offset + headerSize <= body.size) {
            val idLength = if (major == 2) 3 else 4
            val frameId = String(body, offset, idLength, Charsets.ISO_8859_1)
            if (frameId.all { it == '\u0000' } || !frameId.all { it.isLetterOrDigit() }) break
            val frameSize = if (major == 2) {
                ((body[offset + 3].toInt() and 255) shl 16) or
                    ((body[offset + 4].toInt() and 255) shl 8) or (body[offset + 5].toInt() and 255)
            } else if (major == 4) {
                synchsafeInt(body, offset + 4) ?: break
            } else {
                int32(body, offset + 4) ?: break
            }
            if (frameSize < 0 || frameSize > body.size - offset - headerSize) break
            val frameFlags = if (major == 2) 0 else (body[offset + 9].toInt() and 255)
            var frame = body.copyOfRange(offset + headerSize, offset + headerSize + frameSize)
            offset += headerSize + frameSize
            // Compressed/encrypted frames cannot be safely decoded without extra transforms.
            if ((major == 3 && (frameFlags and 0xC0) != 0) ||
                (major == 4 && (frameFlags and 0x0C) != 0)
            ) continue
            if (major == 3 && (frameFlags and 0x20) != 0) {
                if (frame.isEmpty()) continue
                frame = frame.copyOfRange(1, frame.size)
            }
            if (major == 4 && (frameFlags and 0x40) != 0) {
                if (frame.isEmpty()) continue
                frame = frame.copyOfRange(1, frame.size)
            }
            if (major == 4 && (frameFlags and 0x01) != 0) {
                if (frame.size < 4) continue
                frame = frame.copyOfRange(4, frame.size)
            }
            if (major == 4 && (flags and 0x80) == 0 && (frameFlags and 0x02) != 0) {
                frame = removeUnsynchronization(frame)
            }
            when (frameId) {
                "TIT2", "TT2" -> putId3Text(tags, "TITLE", frame)
                "TPE1", "TP1" -> putId3Text(tags, "ARTIST", frame)
                "TALB", "TAL" -> putId3Text(tags, "ALBUM", frame)
                "TPE2", "TP2" -> putId3Text(tags, "ALBUMARTIST", frame)
                "TCON", "TCO" -> putId3Text(tags, "GENRE", frame)
                "TDRC", "TYER", "TYE" -> putId3Text(tags, "DATE", frame)
                "TRCK", "TRK" -> putId3Text(tags, "TRACKNUMBER", frame)
                "TPOS", "TPA" -> putId3Text(tags, "DISCNUMBER", frame)
                "TCOM", "TCM" -> putId3Text(tags, "COMPOSER", frame)
                "TEXT", "TXT" -> putId3Text(tags, "LYRICIST", frame)
                "TSRC" -> putId3Text(tags, "ISRC", frame)
                "TPUB", "TPB" -> putId3Text(tags, "PUBLISHER", frame)
                "TCOP", "TCR" -> putId3Text(tags, "COPYRIGHT", frame)
                "TXXX", "TXX" -> parseId3UserText(frame, tags)
                "COMM", "COM" -> parseId3Comment(frame, tags)
                "USLT", "ULT" -> parseId3UnsynchronizedLyrics(frame, tags)
                "SYLT", "SLT" -> parseId3SynchronizedLyrics(frame, tags)
                "APIC", "PIC" -> {
                    val candidate = parseId3Picture(frame, major == 2)
                    picture = preferPicture(picture, candidate)
                }
            }
        }
        if (picture != null) put(tags, "HAS_COVER_ART", "true")
        return picture?.bytes
    }

    private fun synchsafeInt(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        val a = bytes[offset].toInt() and 255
        val b = bytes[offset + 1].toInt() and 255
        val c = bytes[offset + 2].toInt() and 255
        val d = bytes[offset + 3].toInt() and 255
        if ((a or b or c or d) and 0x80 != 0) return null
        return (a shl 21) or (b shl 14) or (c shl 7) or d
    }

    private fun int32(bytes: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        return ((bytes[offset].toInt() and 255) shl 24) or
            ((bytes[offset + 1].toInt() and 255) shl 16) or
            ((bytes[offset + 2].toInt() and 255) shl 8) or
            (bytes[offset + 3].toInt() and 255)
    }

    private fun removeUnsynchronization(bytes: ByteArray): ByteArray {
        // Remove the inserted zero byte after 0xFF, without altering ordinary data.
        val compact = ByteArray(bytes.size)
        var target = 0
        var index = 0
        while (index < bytes.size) {
            compact[target++] = bytes[index]
            if ((bytes[index].toInt() and 255) == 0xFF && index + 1 < bytes.size &&
                bytes[index + 1].toInt() == 0
            ) index++
            index++
        }
        return compact.copyOf(target)
    }

    private fun charsetForId3(encoding: Int): java.nio.charset.Charset = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun findEncodedTerminator(bytes: ByteArray, start: Int, encoding: Int): Int {
        val step = if (encoding == 1 || encoding == 2) 2 else 1
        var index = start
        while (index + step <= bytes.size) {
            if (bytes[index].toInt() == 0 && (step == 1 || bytes[index + 1].toInt() == 0)) return index
            index += step
        }
        return bytes.size
    }

    private fun decodeId3String(bytes: ByteArray, start: Int, end: Int, encoding: Int): String =
        if (start >= end) "" else String(bytes, start, end - start, charsetForId3(encoding))
            .trim('\u0000', '\uFEFF', ' ', '\t', '\r', '\n')

    private fun putId3Text(tags: MutableMap<String, MutableList<String>>, key: String, frame: ByteArray) {
        if (frame.isEmpty()) return
        val encoding = frame[0].toInt() and 255
        val text = decodeId3String(frame, 1, frame.size, encoding)
        text.split('\u0000').map(String::trim).filter(String::isNotEmpty).forEach { put(tags, key, it) }
    }

    private fun readId3Description(frame: ByteArray, start: Int, encoding: Int): Pair<String, Int> {
        val end = findEncodedTerminator(frame, start, encoding)
        val next = (end + if (encoding == 1 || encoding == 2) 2 else 1).coerceAtMost(frame.size)
        return decodeId3String(frame, start, end, encoding) to next
    }

    private fun parseId3UserText(frame: ByteArray, tags: MutableMap<String, MutableList<String>>) {
        if (frame.size < 2) return
        val encoding = frame[0].toInt() and 255
        val (description, valueStart) = readId3Description(frame, 1, encoding)
        val value = decodeId3String(frame, valueStart, frame.size, encoding)
        val key = description.trim().uppercase(Locale.ROOT)
        val target = when (key) {
            "ALBUM ARTIST", "ALBUMARTIST", "ALBUM_ARTIST" -> "ALBUMARTIST"
            "REPLAYGAIN_TRACK_GAIN" -> "REPLAYGAIN_TRACK_GAIN"
            "REPLAYGAIN_ALBUM_GAIN" -> "REPLAYGAIN_ALBUM_GAIN"
            "ISRC" -> "ISRC"
            "LYRICS" -> "LYRICS"
            else -> key.takeIf { it.isNotBlank() }
        }
        if (target != null) put(tags, target, value)
    }

    private fun parseId3Comment(frame: ByteArray, tags: MutableMap<String, MutableList<String>>) {
        if (frame.size < 5) return
        val encoding = frame[0].toInt() and 255
        val (_, textStart) = readId3Description(frame, 4, encoding)
        val value = decodeId3String(frame, textStart, frame.size, encoding)
        put(tags, "COMMENT", value)
    }

    private fun parseId3UnsynchronizedLyrics(frame: ByteArray, tags: MutableMap<String, MutableList<String>>) {
        if (frame.size < 5) return
        val encoding = frame[0].toInt() and 255
        val (_, textStart) = readId3Description(frame, 4, encoding)
        put(tags, "UNSYNCEDLYRICS", decodeId3String(frame, textStart, frame.size, encoding))
    }

    private fun parseId3SynchronizedLyrics(frame: ByteArray, tags: MutableMap<String, MutableList<String>>) {
        if (frame.size < 7) return
        val encoding = frame[0].toInt() and 255
        val timestampFormat = frame[4].toInt() and 255
        val contentType = frame[5].toInt() and 255
        val (_, start) = readId3Description(frame, 6, encoding)
        if (timestampFormat !in 1..2 || contentType != 1) return
        var offset = start
        val lines = mutableListOf<String>()
        while (offset < frame.size) {
            val end = findEncodedTerminator(frame, offset, encoding)
            if (end >= frame.size || end + (if (encoding == 1 || encoding == 2) 2 else 1) + 4 > frame.size) break
            val text = decodeId3String(frame, offset, end, encoding)
            offset = end + if (encoding == 1 || encoding == 2) 2 else 1
            val timestamp = int32(frame, offset)?.toLong()?.and(0xFFFFFFFFL) ?: break
            offset += 4
            if (text.isNotBlank()) {
                val millis = if (timestampFormat == 2) timestamp else timestamp * 1000L / 75L
                val minutes = millis / 60_000L
                val seconds = (millis % 60_000L) / 1_000L
                val centiseconds = (millis % 1_000L) / 10L
                lines += "[%02d:%02d.%02d]%s".format(Locale.ROOT, minutes, seconds, centiseconds, text)
            }
        }
        if (lines.isNotEmpty()) put(tags, "SYNCEDLYRICS", lines.joinToString("\n"))
    }

    private fun parseId3Picture(frame: ByteArray, v22: Boolean): ParsedPicture? = runCatching {
        if (frame.size < 5) return null
        val encoding = frame[0].toInt() and 255
        var offset = 1
        if (v22) {
            require(frame.size >= 6)
            offset += 3 // Three-byte image format (JPG/PNG).
        } else {
            while (offset < frame.size && frame[offset].toInt() != 0) offset++
            require(offset < frame.size)
            offset++
        }
        val pictureType = frame[offset++].toInt() and 255
        val (_, imageStart) = readId3Description(frame, offset, encoding)
        val imageSize = frame.size - imageStart
        require(imageSize in 1..MAX_ARTWORK_BYTES)
        ParsedPicture(pictureType, frame.copyOfRange(imageStart, frame.size))
    }.getOrNull()

    private fun put(tags: MutableMap<String, MutableList<String>>, key: String, value: String) {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        val cleanValue = value.trim().take(MAX_TEXT)
        if (cleanKey.isNotEmpty() && cleanValue.isNotEmpty()) {
            tags.getOrPut(cleanKey) { mutableListOf() }.add(cleanValue)
        }
    }

    private data class ParsedPicture(val type: Int, val bytes: ByteArray)

    private fun preferPicture(current: ParsedPicture?, candidate: ParsedPicture?): ParsedPicture? =
        when {
            candidate == null -> current
            current == null -> candidate
            candidate.type == 3 && current.type != 3 -> candidate
            else -> current
        }

    private fun parseComments(
        bytes: ByteArray,
        littleEndian: Boolean,
        tags: MutableMap<String, MutableList<String>>
    ): ParsedPicture? {
        var offset = 0
        fun readInt(): Int {
            if (offset + 4 > bytes.size) throw IllegalArgumentException("Truncated comment block")
            val value = if (littleEndian) {
                (bytes[offset].toInt() and 255) or
                    ((bytes[offset + 1].toInt() and 255) shl 8) or
                    ((bytes[offset + 2].toInt() and 255) shl 16) or
                    ((bytes[offset + 3].toInt() and 255) shl 24)
            } else {
                ((bytes[offset].toInt() and 255) shl 24) or
                    ((bytes[offset + 1].toInt() and 255) shl 16) or
                    ((bytes[offset + 2].toInt() and 255) shl 8) or
                    (bytes[offset + 3].toInt() and 255)
            }
            offset += 4
            return value
        }
        val vendorLength = readInt()
        if (vendorLength < 0 || vendorLength > bytes.size - offset) return null
        offset += vendorLength
        if (offset + 4 > bytes.size) return null
        val count = readInt().coerceIn(0, 20_000)
        var picture: ParsedPicture? = null
        repeat(count) {
            if (offset + 4 > bytes.size) return picture
            val length = readInt()
            if (length < 0 || length > bytes.size - offset) return picture
            val itemStart = offset
            val itemEnd = offset + length
            var separator = itemStart
            while (separator < itemEnd && bytes[separator] != '='.code.toByte()) separator++
            if (separator < itemEnd) {
                val key = String(bytes, itemStart, separator - itemStart, Charsets.UTF_8)
                    .trim().uppercase(Locale.ROOT)
                val valueStart = separator + 1
                val valueLength = itemEnd - valueStart
                when (key) {
                    "METADATA_BLOCK_PICTURE" -> if (valueLength in 1..MAX_TAG_BLOCK) {
                        val candidate = runCatching {
                            val decoded = android.util.Base64.decode(
                                bytes, valueStart, valueLength, android.util.Base64.DEFAULT
                            )
                            parseFlacPicture(decoded)
                        }.getOrNull()
                        picture = preferPicture(picture, candidate)
                    }
                    "COVERART" -> if (picture == null && valueLength in 1..MAX_TAG_BLOCK) {
                        picture = runCatching {
                            android.util.Base64.decode(
                                bytes, valueStart, valueLength, android.util.Base64.DEFAULT
                            ).takeIf { it.size <= MAX_ARTWORK_BYTES }?.let { ParsedPicture(0, it) }
                        }.getOrNull()
                    }
                    else -> if (valueLength <= MAX_TEXT * 4) {
                        put(tags, key, String(bytes, valueStart, valueLength, Charsets.UTF_8))
                    }
                }
            }
            offset = itemEnd
        }
        if (picture != null) put(tags, "HAS_COVER_ART", "true")
        return picture
    }

    private fun readFlac(input: InputStream, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        val data = DataInputStream(BufferedInputStream(input))
        val marker = ByteArray(4)
        if (runCatching { data.readFully(marker) }.isFailure || String(marker, Charsets.US_ASCII) != "fLaC") return null
        var picture: ParsedPicture? = null
        var finished = false
        while (!finished) {
            val header = runCatching { data.readUnsignedByte() }.getOrNull() ?: break
            finished = (header and 0x80) != 0
            val type = header and 0x7f
            val length = (data.readUnsignedByte() shl 16) or (data.readUnsignedByte() shl 8) or data.readUnsignedByte()
            if (length < 0) break
            if (type == 4 || type == 6) {
                if (length > MAX_TAG_BLOCK) { skipFully(data, length.toLong()); continue }
                val block = ByteArray(length)
                data.readFully(block)
                if (type == 4) {
                    picture = preferPicture(picture, runCatching { parseComments(block, true, tags) }.getOrNull())
                } else if (type == 6) {
                    picture = preferPicture(picture, parseFlacPicture(block))
                }
            } else {
                skipFully(data, length.toLong())
            }
        }
        return picture?.bytes
    }

    private fun parseFlacPicture(block: ByteArray): ParsedPicture? = runCatching {
        var p = 0
        fun u32(): Long {
            require(p >= 0 && p + 4 <= block.size) { "Truncated FLAC picture block" }
            val n = ((block[p].toLong() and 255) shl 24) or ((block[p + 1].toLong() and 255) shl 16) or
                ((block[p + 2].toLong() and 255) shl 8) or (block[p + 3].toLong() and 255)
            p += 4
            return n
        }
        val pictureType = u32().toInt()
        val mimeLength = u32().toInt()
        require(mimeLength >= 0 && mimeLength <= block.size - p)
        p += mimeLength
        val descriptionLength = u32().toInt()
        require(descriptionLength >= 0 && descriptionLength <= block.size - p)
        p += descriptionLength
        require(p + 16 <= block.size)
        p += 16 // width, height, color depth, indexed colors
        val size = u32().toInt()
        require(size in 1..MAX_ARTWORK_BYTES && size <= block.size - p)
        ParsedPicture(pictureType, block.copyOfRange(p, p + size))
    }.getOrNull()

    private fun skipFully(input: InputStream, amount: Long) {
        var remaining = amount
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) remaining -= skipped
            else {
                if (input.read() < 0) return
                remaining--
            }
        }
    }

}
