package com.musicaplayer

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.util.Locale

/**
 * Read-only FLAC metadata reader with bounded Vorbis-comment and picture allocations.
 * It never writes to the source URI and caps every retained metadata block.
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
        if (extension.lowercase(Locale.ROOT) != "flac") return AudioTagData()
        val tags = linkedMapOf<String, MutableList<String>>()
        val artwork = readFlac(input, tags)
        return AudioTagData(tags.mapValues { it.value.toList() }, artwork)
    }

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
