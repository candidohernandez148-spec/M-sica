package com.musicaplayer

import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Extracts only embedded comment metadata from Ogg Vorbis/Opus and RIFF/WAVE.
 * Audio packets/chunks are skipped; all allocations are bounded.
 */
internal object ContainerCommentParser {
    private const val MAX_PACKET = 8 * 1024 * 1024
    private const val MAX_COMMENTS = 100_000

    fun readOggComments(input: InputStream): ByteArray? {
        val packet = ByteArrayOutputStream()
        var packetIndex = 0
        var pages = 0
        while (pages++ < 4096) {
            val header = ByteArray(27)
            if (!readFully(input, header)) break
            if (!header.copyOfRange(0, 4).contentEquals("OggS".toByteArray())) return null
            val segmentCount = header[26].toInt() and 0xff
            val lacing = ByteArray(segmentCount)
            if (!readFully(input, lacing)) return null
            for (segment in lacing) {
                val length = segment.toInt() and 0xff
                if (packet.size() + length > MAX_PACKET) return null
                val chunk = ByteArray(length)
                if (!readFully(input, chunk)) return null
                packet.write(chunk)
                if (length < 255) {
                    val bytes = packet.toByteArray()
                    val comments = when {
                        bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals("OpusTags".toByteArray()) ->
                            parseVorbisPacket(bytes, 8)
                        bytes.size >= 7 && bytes[0] == 3.toByte() &&
                            bytes.copyOfRange(1, 7).contentEquals("vorbis".toByteArray()) ->
                            parseVorbisPacket(bytes, 7)
                        else -> null
                    }
                    if (comments != null) return toSyntheticFlac(comments)
                    packet.reset()
                    packetIndex++
                    // The Vorbis comment packet is normally the second packet;
                    // OpusTags is the second packet after OpusHead.
                    if (packetIndex > 8) return null
                }
            }
        }
        return null
    }

    fun readWavInfo(input: InputStream): ByteArray? {
        val riff = ByteArray(12)
        if (!readFully(input, riff) ||
            !riff.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) ||
            !riff.copyOfRange(8, 12).contentEquals("WAVE".toByteArray())
        ) return null

        val comments = linkedMapOf<String, String>()
        var chunks = 0
        while (chunks++ < 4096) {
            val header = ByteArray(8)
            if (!readFully(input, header)) break
            val id = String(header, 0, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(header, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            if (id == "LIST" && size > MAX_PACKET.toLong()) return null
            if (id == "LIST" && size >= 4) {
                val kind = ByteArray(4)
                if (!readFully(input, kind)) return null
                var remaining = size - 4
                if (String(kind, Charsets.US_ASCII) == "INFO") {
                    while (remaining >= 8) {
                        val sub = ByteArray(8)
                        if (!readFully(input, sub)) return null
                        remaining -= 8
                        val subId = String(sub, 0, 4, Charsets.US_ASCII)
                        val subSize = ByteBuffer.wrap(sub, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
                        if (subSize > remaining || subSize > 1024L * 1024L) return null
                        val valueBytes = ByteArray(subSize.toInt())
                        if (!readFully(input, valueBytes)) return null
                        remaining -= subSize
                        if ((subSize and 1L) != 0L) {
                            if (input.read() < 0) return null
                            remaining--
                        }
                        val key = when (subId) {
                            "INAM" -> "TITLE"
                            "IART" -> "ARTIST"
                            "IPRD" -> "ALBUM"
                            "IGNR" -> "GENRE"
                            "ICRD" -> "DATE"
                            "ICMT" -> "COMMENT"
                            "ICOP" -> "COPYRIGHT"
                            "ISFT" -> "ENCODER"
                            "ITRK" -> "TRACKNUMBER"
                            else -> null
                        }
                        val value = valueBytes.toString(Charsets.UTF_8).trim('\u0000', ' ', '\r', '\n')
                        if (key != null && value.isNotBlank()) comments.putIfAbsent(key, value)
                    }
                } else {
                    skipFully(input, remaining)
                }
                if (remaining > 0) skipFully(input, remaining)
            } else if (id == "id3 ") {
                if (size > Id3MetadataParser.MAX_TAG_BYTES.toLong()) return null
                val data = ByteArray(size.toInt())
                if (!readFully(input, data)) return null
                comments.putAll(Id3MetadataParser.parse(data))
            } else if (id == "data") {
                return if (comments.isEmpty()) null else toSyntheticFlac(comments)
            } else {
                skipFully(input, size)
            }
            if ((size and 1L) != 0L) skipFully(input, 1L)
        }
        return if (comments.isEmpty()) null else toSyntheticFlac(comments)
    }

    private fun parseVorbisPacket(packet: ByteArray, offset: Int): Map<String, String>? {
        if (offset < 0 || offset + 8 > packet.size) return null
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(offset)
        val vendorLength = buffer.int.toLong() and 0xffffffffL
        if (vendorLength > buffer.remaining() - 4L) return null
        buffer.position(buffer.position() + vendorLength.toInt())
        val count = buffer.int
        if (count < 0 || count > MAX_COMMENTS) return null
        val comments = linkedMapOf<String, String>()
        repeat(count) {
            if (buffer.remaining() < 4) return null
            val length = buffer.int.toLong() and 0xffffffffL
            if (length > buffer.remaining()) return null
            val bytes = ByteArray(length.toInt())
            buffer.get(bytes)
            val separator = bytes.indexOf('='.code.toByte())
            if (separator <= 0 || separator == bytes.lastIndex) return@repeat
            val key = bytes.copyOfRange(0, separator).toString(Charsets.UTF_8).trim().uppercase()
            val value = bytes.copyOfRange(separator + 1, bytes.size).toString(Charsets.UTF_8).trim()
            if (key.isNotBlank() && value.isNotBlank()) comments.putIfAbsent(key, value)
        }
        return comments
    }

    private fun toSyntheticFlac(comments: Map<String, String>): ByteArray? {
        val vendor = "Música metadata reader".toByteArray(Charsets.UTF_8)
        val entries = comments.map { (key, value) -> "${key.uppercase()}=$value".toByteArray(Charsets.UTF_8) }
            .filter { it.size <= 256 * 1024 }
        val block = ByteArrayOutputStream()
        writeLe32(block, vendor.size)
        block.write(vendor)
        writeLe32(block, entries.size)
        for (entry in entries) {
            writeLe32(block, entry.size)
            block.write(entry)
        }
        val payload = block.toByteArray()
        if (payload.size > 0xFFFFFF) return null
        return byteArrayOf(0x66, 0x4c, 0x61, 0x43, 0x84.toByte(),
            ((payload.size shr 16) and 0xff).toByte(),
            ((payload.size shr 8) and 0xff).toByte(),
            (payload.size and 0xff).toByte()) + payload
    }

    private fun writeLe32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xff); out.write((value ushr 8) and 0xff)
        out.write((value ushr 16) and 0xff); out.write((value ushr 24) and 0xff)
    }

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
                val read = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
                if (read < 0) return
                remaining -= read
            }
        }
    }
}
