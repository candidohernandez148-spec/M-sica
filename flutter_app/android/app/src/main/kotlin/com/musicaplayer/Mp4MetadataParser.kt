package com.musicaplayer

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bounded ISO-BMFF/M4A metadata reader. It skips mdat payloads and buffers only moov. */
internal object Mp4MetadataParser {
    private const val MAX_MOOV_BYTES = 32 * 1024 * 1024
    private const val MAX_DEPTH = 8

    fun parse(input: InputStream): Map<String, String> {
        val result = linkedMapOf<String, String>()
        var atoms = 0
        while (atoms++ < 100_000) {
            val header = ByteArray(8)
            if (!readFully(input, header)) break
            var size = u32(header, 0)
            val type = String(header, 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8
            if (size == 1L) {
                val extended = ByteArray(8)
                if (!readFully(input, extended)) break
                size = ByteBuffer.wrap(extended).order(ByteOrder.BIG_ENDIAN).long
                headerSize = 16
            } else if (size == 0L) {
                break
            }
            val payloadSize = size - headerSize
            if (payloadSize < 0L) break
            if (type == "moov") {
                if (payloadSize > MAX_MOOV_BYTES) return result
                val moov = ByteArray(payloadSize.toInt())
                if (!readFully(input, moov)) return result
                walk(moov, 0, moov.size, 0, result)
                return result
            }
            skipFully(input, payloadSize)
        }
        return result
    }

    private fun walk(bytes: ByteArray, start: Int, end: Int, depth: Int, out: MutableMap<String, String>) {
        if (depth > MAX_DEPTH) return
        var offset = start
        while (offset + 8 <= end) {
            val size = u32(bytes, offset)
            val type = String(bytes, offset + 4, 4, Charsets.ISO_8859_1)
            var headerSize = 8
            val atomSize = when (size) {
                0L -> (end - offset).toLong()
                1L -> {
                    if (offset + 16 > end) return
                    headerSize = 16
                    ByteBuffer.wrap(bytes, offset + 8, 8).order(ByteOrder.BIG_ENDIAN).long
                }
                else -> size
            }
            if (atomSize < headerSize || atomSize > end - offset) return
            val payloadStart = offset + headerSize
            val atomEnd = offset + atomSize.toInt()
            when (type) {
                "moov", "udta", "ilst" -> walk(bytes, payloadStart, atomEnd, depth + 1, out)
                "meta" -> if (payloadStart + 4 <= atomEnd)
                    walk(bytes, payloadStart + 4, atomEnd, depth + 1, out)
                else -> parseItem(bytes, type, payloadStart, atomEnd, out)
            }
            offset = atomEnd
        }
    }

    private fun parseItem(bytes: ByteArray, type: String, start: Int, end: Int, out: MutableMap<String, String>) {
        var offset = start
        var freeformName: String? = null
        var freeformMean: String? = null
        while (offset + 8 <= end) {
            val size = u32(bytes, offset)
            val childType = String(bytes, offset + 4, 4, Charsets.ISO_8859_1)
            if (size < 8L || size > end - offset) return
            val childStart = offset + 8
            val childEnd = offset + size.toInt()
            when (childType) {
                "data" -> {
                    if (childStart + 8 <= childEnd) {
                        val valueStart = childStart + 8 // type indicator + locale
                        val key = if (type == "----") freeformName?.uppercase() else typeToKey(type)
                        if (key != null) {
                            val value = when (key) {
                                "TRACKNUMBER", "DISCNUMBER", "BPM" -> binaryNumber(bytes, valueStart, childEnd, key)
                                else -> decodeText(bytes, valueStart, childEnd)
                            }
                            if (!value.isNullOrBlank()) {
                                if (key == "TRACKNUMBER" || key == "DISCNUMBER") {
                                    out.putIfAbsent(key, value.substringBefore('/'))
                                    val total = value.substringAfter('/', "")
                                    if (total.isNotBlank()) {
                                        out.putIfAbsent(if (key == "TRACKNUMBER") "TRACKTOTAL" else "DISCTOTAL", total)
                                    }
                                } else {
                                    out.putIfAbsent(key, value)
                                }
                            }
                        }
                    }
                }
                "name" -> freeformName = decodeText(bytes, childStart + 4, childEnd)
                "mean" -> freeformMean = decodeText(bytes, childStart + 4, childEnd)
            }
            offset = childEnd
        }
        if (type == "----" && freeformMean != null && freeformName != null) {
            // Preserve custom iTunes fields such as ISRC and custom lyrics.
            val key = freeformName!!.uppercase()
            if (key in setOf("ISRC", "LYRICS", "UNSYNCEDLYRICS", "BPM", "BARCODE", "CATALOGNUMBER")) {
                // data values are inserted above using the freeform name.
            }
        }
    }

    private fun typeToKey(type: String): String? = when (type) {
        "\u00a9nam" -> "TITLE"
        "\u00a9ART" -> "ARTIST"
        "\u00a9alb" -> "ALBUM"
        "aART" -> "ALBUMARTIST"
        "\u00a9day" -> "DATE"
        "\u00a9gen" -> "GENRE"
        "\u00a9lyr" -> "LYRICS"
        "\u00a9cmt" -> "COMMENT"
        "\u00a9wrt" -> "COMPOSER"
        "\u00a9cpy" -> "COPYRIGHT"
        "tmpo" -> "BPM"
        "trkn" -> "TRACKNUMBER"
        "disk" -> "DISCNUMBER"
        else -> null
    }

    private fun binaryNumber(bytes: ByteArray, start: Int, end: Int, key: String): String? {
        if (start >= end) return null
        if (key == "TRACKNUMBER" || key == "DISCNUMBER") {
            if (start + 6 > end) return null
            val number = ((bytes[start + 2].toInt() and 0xff) shl 8) or (bytes[start + 3].toInt() and 0xff)
            val total = ((bytes[start + 4].toInt() and 0xff) shl 8) or (bytes[start + 5].toInt() and 0xff)
            return if (total > 0) "$number/$total" else number.toString()
        }
        if (start + 2 > end) return null
        return (((bytes[start].toInt() and 0xff) shl 8) or (bytes[start + 1].toInt() and 0xff)).toString()
    }

    private fun decodeText(bytes: ByteArray, start: Int, end: Int): String? {
        if (start >= end || start < 0 || end > bytes.size) return null
        return String(bytes, start, end - start, Charsets.UTF_8).trim('\u0000', ' ', '\r', '\n')
            .takeIf(String::isNotBlank)
    }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val count = input.read(target, offset, target.size - offset)
            if (count <= 0) return false
            offset += count
        }
        return true
    }

    private fun skipFully(input: InputStream, amount: Long) {
        var remaining = amount
        val scratch = ByteArray(8192)
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) remaining -= skipped
            else {
                val count = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (count < 0) return
                remaining -= count
            }
        }
    }
}
