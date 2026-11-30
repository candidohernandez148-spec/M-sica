package com.musicaplayer

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

/**
 * Read-only, streaming tag reader for the formats enabled by the app.
 * It never writes to the source URI and caps every retained metadata block.
 */
data class AudioTagData(
    val values: Map<String, List<String>> = emptyMap(),
    val artwork: ByteArray? = null
) {
    fun first(vararg keys: String): String? = keys.asSequence()
        .mapNotNull { key -> values[key.uppercase(Locale.ROOT)]?.firstOrNull()?.trim() }
        .firstOrNull { it.isNotEmpty() }

    val title get() = first("TITLE", "©NAM")
    val artist get() = first("ARTIST", "PERFORMER", "©ART")
    val album get() = first("ALBUM", "©ALB")
    val albumArtist get() = first("ALBUMARTIST", "ALBUM ARTIST", "AART", "©AART")
    val genre get() = first("GENRE", "©GEN")
    val year get() = first("DATE", "YEAR", "©DAY")
    val trackNumber get() = first("TRACKNUMBER", "TRACK", "TRKN", "TRACK NO")
    val discNumber get() = first("DISCNUMBER", "DISC", "DISK", "DISKNUMBER")
    val composer get() = first("COMPOSER", "©WRT")
    val lyricist get() = first("LYRICIST", "TEXT")
    val lyrics get() = first("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS", "SYNCED LYRICS", "©LYR")
    val comment get() = first("COMMENT", "DESCRIPTION", "©CMT")
    val publisher get() = first("LABEL", "PUBLISHER", "©PUB")
    val copyright get() = first("COPYRIGHT", "©CPY")
}

object LocalAudioTagReader {
    private const val MAX_TAG_BLOCK = 8 * 1024 * 1024
    private const val MAX_TEXT = 200_000

    fun read(context: Context, uri: Uri, extension: String): AudioTagData {
        val stream = context.contentResolver.openInputStream(uri) ?: return AudioTagData()
        return stream.use { input ->
            runCatching { read(input, extension) }.getOrDefault(AudioTagData())
        }
    }

    internal fun read(input: InputStream, extension: String): AudioTagData {
        val tags = linkedMapOf<String, MutableList<String>>()
        var artwork: ByteArray? = null
        when (extension.lowercase(Locale.ROOT)) {
            "flac" -> artwork = readFlac(input, tags)
            "m4a", "alac" -> artwork = readMp4(input, tags)
            "ogg", "opus" -> artwork = readOgg(input, tags)
            "wav" -> artwork = readWav(input, tags)
        }
        return AudioTagData(tags.mapValues { it.value.toList() }, artwork)
    }

    private fun put(tags: MutableMap<String, MutableList<String>>, key: String, value: String) {
        val cleanKey = key.trim().uppercase(Locale.ROOT)
        val cleanValue = value.trim().take(MAX_TEXT)
        if (cleanKey.isNotEmpty() && cleanValue.isNotEmpty()) {
            tags.getOrPut(cleanKey) { mutableListOf() }.add(cleanValue)
        }
    }

    private fun parseComments(bytes: ByteArray, littleEndian: Boolean, tags: MutableMap<String, MutableList<String>>): ByteArray? {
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
        val vendorLength = readInt().coerceIn(0, bytes.size - offset)
        offset += vendorLength
        if (offset + 4 > bytes.size) return null
        val count = readInt().coerceIn(0, 20_000)
        var picture: ByteArray? = null
        repeat(count) {
            if (offset + 4 > bytes.size) return picture
            val length = readInt()
            if (length < 0 || length > bytes.size - offset) return picture
            val item = String(bytes, offset, length, Charsets.UTF_8)
            offset += length
            val split = item.indexOf('=')
            if (split > 0) {
                val key = item.substring(0, split).trim().uppercase(Locale.ROOT)
                val value = item.substring(split + 1)
                when (key) {
                    "METADATA_BLOCK_PICTURE" -> if (picture == null && value.length <= MAX_TAG_BLOCK * 2) {
                        picture = runCatching {
                            parseFlacPicture(android.util.Base64.decode(value, android.util.Base64.DEFAULT))
                        }.getOrNull()
                    }
                    "COVERART" -> if (picture == null && value.length <= MAX_TAG_BLOCK * 2) {
                        picture = runCatching { android.util.Base64.decode(value, android.util.Base64.DEFAULT) }.getOrNull()
                    }
                    else -> put(tags, key, value)
                }
            }
        }
        if (picture != null) put(tags, "HAS_COVER_ART", "true")
        return picture
    }

    private fun readFlac(input: InputStream, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        val data = DataInputStream(BufferedInputStream(input))
        val marker = ByteArray(4)
        if (runCatching { data.readFully(marker) }.isFailure || String(marker, Charsets.US_ASCII) != "fLaC") return null
        var picture: ByteArray? = null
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
                if (type == 4) picture = runCatching { parseComments(block, true, tags) }.getOrNull() ?: picture
                else if (picture == null) picture = parseFlacPicture(block)
            } else {
                skipFully(data, length.toLong())
            }
        }
        return picture
    }

    private fun parseFlacPicture(block: ByteArray): ByteArray? = runCatching {
        var p = 0
        fun u32(): Long {
            val n = ((block[p].toLong() and 255) shl 24) or ((block[p + 1].toLong() and 255) shl 16) or
                ((block[p + 2].toLong() and 255) shl 8) or (block[p + 3].toLong() and 255)
            p += 4
            return n
        }
        p += 4 // picture type
        val mime = u32().toInt()
        p += mime
        val description = u32().toInt()
        p += description
        p += 16 // width, height, color depth, indexed colors
        val size = u32().toInt()
        if (size <= 0 || size > MAX_TAG_BLOCK || p + size > block.size) null
        else block.copyOfRange(p, p + size)
    }.getOrNull()

    private fun readOgg(input: InputStream, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        val data = DataInputStream(BufferedInputStream(input))
        val packet = ByteArrayOutputStream()
        var packetsRead = 0
        while (packetsRead < 16) {
            val header = ByteArray(27)
            val first = data.read()
            if (first < 0) break
            header[0] = first.toByte()
            if (runCatching { data.readFully(header, 1, 26) }.isFailure) break
            if (String(header, 0, 4, Charsets.US_ASCII) != "OggS") break
            val segmentCount = header[26].toInt() and 255
            val lacing = ByteArray(segmentCount)
            if (runCatching { data.readFully(lacing) }.isFailure) break
            for (segment in lacing) {
                val size = segment.toInt() and 255
                if (packet.size() + size > MAX_TAG_BLOCK) return null
                val bytes = ByteArray(size)
                if (runCatching { data.readFully(bytes) }.isFailure) return null
                packet.write(bytes)
                if (size < 255) {
                    val bytesPacket = packet.toByteArray()
                    val start = when {
                        bytesPacket.size >= 8 && String(bytesPacket, 0, 8, Charsets.US_ASCII) == "OpusTags" -> 8
                        bytesPacket.size >= 7 && bytesPacket[0] == 3.toByte() &&
                            String(bytesPacket, 1, 6, Charsets.US_ASCII) == "vorbis" -> 7
                        else -> -1
                    }
                    if (start >= 0) {
                        return parseComments(bytesPacket.copyOfRange(start, bytesPacket.size), true, tags)
                    }
                    packet.reset()
                    packetsRead++
                }
            }
        }
        return null
    }

    private fun readWav(input: InputStream, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        val data = DataInputStream(BufferedInputStream(input))
        val riff = ByteArray(12)
        if (runCatching { data.readFully(riff) }.isFailure ||
            String(riff, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(riff, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        var artwork: ByteArray? = null
        var chunks = 0
        while (chunks++ < 512) {
            val idBytes = ByteArray(4)
            if (runCatching { data.readFully(idBytes) }.isFailure) break
            val id = String(idBytes, Charsets.US_ASCII)
            val sizeBytes = ByteArray(4)
            if (runCatching { data.readFully(sizeBytes) }.isFailure) break
            val size = le32(sizeBytes, 0).coerceAtLeast(0)
            if (size > MAX_TAG_BLOCK) { skipFully(data, size.toLong() + (size and 1)); continue }
            val chunk = ByteArray(size)
            data.readFully(chunk)
            if ((size and 1) != 0) data.read()
            when (id) {
                "LIST" -> if (chunk.size >= 4 && String(chunk, 0, 4, Charsets.US_ASCII) == "INFO") {
                    var p = 4
                    while (p + 8 <= chunk.size) {
                        val key = String(chunk, p, 4, Charsets.US_ASCII)
                        val length = le32(chunk, p + 4).coerceAtLeast(0)
                        p += 8
                        if (length > chunk.size - p) break
                        put(tags, wavInfoKey(key), String(chunk, p, length, Charsets.UTF_8).trimEnd('\u0000'))
                        p += length + (length and 1)
                    }
                }
                "ID3 " -> artwork = parseId3Lyrics(chunk, tags) ?: artwork
            }
        }
        return artwork
    }

    private fun wavInfoKey(key: String): String = when (key) {
        "INAM" -> "TITLE"; "IART" -> "ARTIST"; "IPRD" -> "ALBUM"
        "IGNR" -> "GENRE"; "ICRD" -> "DATE"; "ICMT" -> "COMMENT"
        "ISFT" -> "ENCODER"; "ICOP" -> "COPYRIGHT"; "IPUB" -> "PUBLISHER"
        else -> key
    }

    private fun parseId3Lyrics(bytes: ByteArray, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        if (bytes.size < 10 || String(bytes, 0, 3, Charsets.US_ASCII) != "ID3") return null
        val version = bytes[3].toInt() and 255
        val size = ((bytes[6].toInt() and 127) shl 21) or ((bytes[7].toInt() and 127) shl 14) or
            ((bytes[8].toInt() and 127) shl 7) or (bytes[9].toInt() and 127)
        var p = 10
        val end = (10 + size).coerceAtMost(bytes.size)
        var artwork: ByteArray? = null
        while (p + 10 <= end) {
            val id = String(bytes, p, 4, Charsets.US_ASCII)
            val length = if (version == 4) {
                ((bytes[p + 4].toInt() and 127) shl 21) or ((bytes[p + 5].toInt() and 127) shl 14) or
                    ((bytes[p + 6].toInt() and 127) shl 7) or (bytes[p + 7].toInt() and 127)
            } else be32(bytes, p + 4)
            p += 10
            if (length <= 0 || length > end - p) break
            when {
                id == "USLT" && length > 4 -> {
                    val encoding = bytes[p].toInt() and 255
                    val textStart = findId3Terminator(bytes, p + 4, p + length, encoding) ?: (p + 4)
                    val terminatorBytes = if (encoding == 1 || encoding == 2) 2 else 1
                    val text = decodeId3Text(bytes, (textStart + terminatorBytes).coerceAtMost(p + length), p + length, encoding)
                    put(tags, "LYRICS", text)
                }
                id == "SYLT" -> parseSynchronizedLyrics(bytes, p, p + length, tags)
                id == "APIC" -> if (artwork == null) artwork = parseId3Artwork(bytes, p, p + length)
                id == "COMM" && length > 5 -> {
                    val encoding = bytes[p].toInt() and 255
                    val descriptorEnd = findId3Terminator(bytes, p + 4, p + length, encoding)
                    if (descriptorEnd != null) {
                        val skip = if (encoding == 1 || encoding == 2) 2 else 1
                        put(tags, "COMMENT", decodeId3Text(bytes, descriptorEnd + skip, p + length, encoding))
                    }
                }
                id == "TXXX" && length > 1 -> {
                    val encoding = bytes[p].toInt() and 255
                    val descriptorEnd = findId3Terminator(bytes, p + 1, p + length, encoding)
                    if (descriptorEnd != null) {
                        val skip = if (encoding == 1 || encoding == 2) 2 else 1
                        val name = decodeId3Text(bytes, p + 1, descriptorEnd, encoding)
                        val value = decodeId3Text(bytes, descriptorEnd + skip, p + length, encoding)
                        put(tags, "ID3:$name", value)
                    }
                }
                id.startsWith("T") && id != "TXXX" && length > 1 -> {
                    val encoding = bytes[p].toInt() and 255
                    put(tags, id3TextKey(id), decodeId3Text(bytes, p + 1, p + length, encoding))
                }
            }
            p += length
        }
        return artwork
    }

    private fun id3TextKey(frame: String): String = when (frame) {
        "TIT2" -> "TITLE"; "TPE1" -> "ARTIST"; "TALB" -> "ALBUM"
        "TPE2" -> "ALBUMARTIST"; "TCON" -> "GENRE"; "TDRC", "TYER" -> "DATE"
        "TRCK" -> "TRACKNUMBER"; "TPOS" -> "DISCNUMBER"; "TCOM" -> "COMPOSER"
        "TEXT" -> "LYRICIST"; "TCOP" -> "COPYRIGHT"; "TPUB" -> "PUBLISHER"
        "TIT1" -> "GROUPING"; "TBPM" -> "BPM"; "TENC" -> "ENCODER"
        else -> "ID3:$frame"
    }

    private fun parseId3Artwork(bytes: ByteArray, start: Int, end: Int): ByteArray? = runCatching {
        if (start + 5 >= end) return@runCatching null
        val encoding = bytes[start].toInt() and 255
        var cursor = start + 1
        while (cursor < end && bytes[cursor] != 0.toByte()) cursor++
        if (cursor >= end) return@runCatching null
        cursor++ // MIME terminator
        if (cursor >= end) return@runCatching null
        cursor++ // picture type
        val descriptionEnd = findId3Terminator(bytes, cursor, end, encoding) ?: return@runCatching null
        cursor = descriptionEnd + if (encoding == 1 || encoding == 2) 2 else 1
        if (cursor >= end) null else bytes.copyOfRange(cursor, end)
    }.getOrNull()

    private fun parseSynchronizedLyrics(
        bytes: ByteArray,
        start: Int,
        end: Int,
        tags: MutableMap<String, MutableList<String>>
    ) {
        if (start + 6 >= end) return
        val encoding = bytes[start].toInt() and 255
        val timestampFormat = bytes[start + 4].toInt() and 255
        val descriptorEnd = findId3Terminator(bytes, start + 6, end, encoding) ?: return
        val terminatorBytes = if (encoding == 1 || encoding == 2) 2 else 1
        var cursor = descriptorEnd + terminatorBytes
        val lines = mutableListOf<String>()
        while (cursor < end) {
            val textEnd = findId3Terminator(bytes, cursor, end, encoding) ?: break
            val text = decodeId3Text(bytes, cursor, textEnd, encoding)
            cursor = textEnd + terminatorBytes
            if (cursor + 4 > end) break
            val timestamp = be32(bytes, cursor).toLong().coerceAtLeast(0L)
            cursor += 4
            val milliseconds = if (timestampFormat == 2) timestamp * 1000L / 75L else timestamp
            val minutes = milliseconds / 60_000L
            val seconds = (milliseconds % 60_000L) / 1000L
            val centiseconds = (milliseconds % 1000L) / 10L
            if (text.isNotBlank()) lines += "[%02d:%02d.%02d]%s".format(minutes, seconds, centiseconds, text)
        }
        if (lines.isNotEmpty()) put(tags, "SYNCEDLYRICS", lines.joinToString("\n"))
    }

    private fun findId3Terminator(bytes: ByteArray, start: Int, end: Int, encoding: Int): Int? {
        if (encoding == 1 || encoding == 2) {
            var index = start
            while (index + 1 < end) {
                if (bytes[index] == 0.toByte() && bytes[index + 1] == 0.toByte()) return index
                index += 2
            }
        } else {
            for (index in start until end) if (bytes[index] == 0.toByte()) return index
        }
        return null
    }

    private fun decodeId3Text(bytes: ByteArray, start: Int, end: Int, encoding: Int): String {
        val charset = when (encoding) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(bytes, start, (end - start).coerceAtLeast(0), charset)
            .trim('\u0000', '\uFEFF', ' ', '\r', '\n')
    }

    private fun readMp4(input: InputStream, tags: MutableMap<String, MutableList<String>>): ByteArray? {
        val data = DataInputStream(BufferedInputStream(input))
        var artwork: ByteArray? = null
        var atoms = 0
        while (atoms++ < 100_000) {
            val header = ByteArray(8)
            val first = data.read()
            if (first < 0) break
            header[0] = first.toByte()
            if (runCatching { data.readFully(header, 1, 7) }.isFailure) break
            var size = be32(header, 0).toLong() and 0xffffffffL
            val type = String(header, 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8
            if (size == 1L) {
                val extended = ByteArray(8)
                if (runCatching { data.readFully(extended) }.isFailure) break
                size = be64(extended, 0)
                headerSize = 16
            } else if (size == 0L) {
                break
            }
            val payloadSize = size - headerSize
            if (payloadSize < 0 || payloadSize > Int.MAX_VALUE) break
            val isContainer = type in setOf("moov", "udta", "meta", "ilst", "trak", "mdia", "minf", "stbl")
            if (isContainer && payloadSize <= 8L * 1024 * 1024) {
                val payload = ByteArray(payloadSize.toInt())
                if (runCatching { data.readFully(payload) }.isFailure) break
                val found = parseMp4Children(payload, type, tags, null, 0)
                if (found != null) artwork = found
            } else {
                skipFully(data, payloadSize)
            }
        }
        return artwork
    }

    private fun parseMp4Children(
        payload: ByteArray,
        parentType: String,
        tags: MutableMap<String, MutableList<String>>,
        itemKey: String?,
        depth: Int
    ): ByteArray? = parseMp4ChildrenRange(payload, 0, payload.size, parentType, tags, itemKey, depth)

    private fun parseMp4ChildrenRange(
        payload: ByteArray,
        start: Int,
        end: Int,
        parentType: String,
        tags: MutableMap<String, MutableList<String>>,
        itemKey: String?,
        depth: Int
    ): ByteArray? {
        if (depth > 10 || start < 0 || end > payload.size || start > end) return null
        var offset = start + if (parentType == "meta") 4 else 0
        var artwork: ByteArray? = null
        while (offset + 8 <= end) {
            var atomSize = be32(payload, offset).toLong() and 0xffffffffL
            val atomType = String(payload, offset + 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8
            if (atomSize == 1L) {
                if (offset + 16 > end) break
                atomSize = be64(payload, offset + 8)
                headerSize = 16
            } else if (atomSize == 0L) {
                atomSize = (end - offset).toLong()
            }
            if (atomSize < headerSize || atomSize > end - offset) break
            val bodyStart = offset + headerSize
            val bodyEnd = offset + atomSize.toInt()
            val bodyLength = bodyEnd - bodyStart
            val childKey = if (parentType == "ilst") atomType else itemKey
            when {
                atomType == "data" && itemKey != null && bodyLength >= 8 -> {
                    val dataType = be32(payload, bodyStart) and 0x00ffffff
                    val valueStart = bodyStart + 8
                    val valueLength = bodyEnd - valueStart
                    when (itemKey) {
                        "covr" -> if (artwork == null && valueLength > 0 && valueLength <= MAX_TAG_BLOCK) {
                            artwork = payload.copyOfRange(valueStart, bodyEnd)
                        }
                        "trkn" -> if (valueLength >= 6) {
                            val track = ((payload[valueStart + 2].toInt() and 255) shl 8) or
                                (payload[valueStart + 3].toInt() and 255)
                            put(tags, "TRKN", track.toString())
                        }
                        "disk" -> if (valueLength >= 6) {
                            val disc = ((payload[valueStart + 2].toInt() and 255) shl 8) or
                                (payload[valueStart + 3].toInt() and 255)
                            put(tags, "DISK", disc.toString())
                        }
                        else -> {
                            val text = when (dataType) {
                                2 -> String(payload, valueStart, valueLength, Charsets.UTF_16)
                                21, 22 -> payload.copyOfRange(valueStart, bodyEnd)
                                    .joinToString("") { "%02x".format(it) }
                                else -> String(payload, valueStart, valueLength, Charsets.UTF_8)
                            }.trim('\u0000', '\uFEFF', ' ', '\r', '\n')
                            put(tags, mp4Key(itemKey), text)
                        }
                    }
                }
                atomType in setOf("moov", "udta", "meta", "ilst", "trak", "mdia", "minf", "stbl") ||
                    parentType == "ilst" || atomType == "----" -> {
                    val found = parseMp4ChildrenRange(payload, bodyStart, bodyEnd, atomType, tags, childKey, depth + 1)
                    if (found != null && artwork == null) artwork = found
                }
            }
            offset = bodyEnd
        }
        return artwork
    }

    private fun mp4Key(atom: String): String = when (atom) {
        "©nam" -> "TITLE"; "©ART" -> "ARTIST"; "©alb" -> "ALBUM"
        "aART" -> "ALBUMARTIST"; "©gen" -> "GENRE"; "©day" -> "DATE"
        "©wrt" -> "COMPOSER"; "©lyr" -> "LYRICS"; "©cmt" -> "COMMENT"
        "©cpy" -> "COPYRIGHT"; "©pub" -> "PUBLISHER"
        "trkn" -> "TRACKNUMBER"; "disk" -> "DISCNUMBER"
        else -> atom
    }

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

    private fun le32(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8) or
            ((bytes[offset + 2].toInt() and 255) shl 16) or (bytes[offset + 3].toInt() shl 24)

    private fun be32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 255) shl 24) or ((bytes[offset + 1].toInt() and 255) shl 16) or
            ((bytes[offset + 2].toInt() and 255) shl 8) or (bytes[offset + 3].toInt() and 255)

    private fun be64(bytes: ByteArray, offset: Int): Long =
        (be32(bytes, offset).toLong() shl 32) or (be32(bytes, offset + 4).toLong() and 0xffffffffL)
}
