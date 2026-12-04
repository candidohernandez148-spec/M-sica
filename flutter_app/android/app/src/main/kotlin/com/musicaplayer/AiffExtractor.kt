package com.musicaplayer

import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import java.io.EOFException
import java.math.BigInteger
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Extracts uncompressed integer PCM from AIFF and PCM AIFC files.
 * Compressed AIFC codecs are rejected instead of being misidentified as PCM.
 */
@OptIn(UnstableApi::class)
@UnstableApi
internal class AiffExtractor : Extractor {
    private var output: ExtractorOutput? = null
    private var track: TrackOutput? = null
    private var initialized = false
    private var dataStart = 0L
    private var dataRemaining = 0L
    private var dataEnd = 0L
    private var totalFrames = 0L
    private var frameCount = 0L
    private var sampleRate = 0
    private var channels = 0
    private var bitsPerSample = 0
    private var bytesPerFrame = 0
    private var littleEndian = false
    private var durationUs = C.TIME_UNSET
    private var targetSampleBytes = 0

    override fun sniff(input: ExtractorInput): Boolean {
        val header = ByteArray(12)
        return try {
            input.peekFully(header, 0, header.size)
            input.resetPeekPosition()
            header.copyOfRange(0, 4).contentEquals("FORM".toByteArray()) &&
                (header.copyOfRange(8, 12).contentEquals("AIFF".toByteArray()) ||
                    header.copyOfRange(8, 12).contentEquals("AIFC".toByteArray()))
        } catch (_: EOFException) {
            input.resetPeekPosition()
            false
        }
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!initialized) parseHeader(input)
        if (dataRemaining <= 0L) return Extractor.RESULT_END_OF_INPUT

        val requested = min(targetSampleBytes.toLong(), dataRemaining).toInt()
        val aligned = requested - requested % bytesPerFrame
        if (aligned <= 0) return Extractor.RESULT_END_OF_INPUT
        val bytes = ByteArray(aligned)
        try {
            input.readFully(bytes, 0, aligned)
        } catch (_: EOFException) {
            return Extractor.RESULT_END_OF_INPUT
        }
        if (bitsPerSample == 8) {
            // AIFF stores signed 8-bit PCM; Android PCM 8-bit is unsigned.
            for (index in bytes.indices) bytes[index] = ((bytes[index].toInt() + 128) and 0xff).toByte()
        }
        val outputTrack = track ?: throw IllegalStateException("Extractor not initialized")
        outputTrack.sampleData(ParsableByteArray(bytes, aligned), aligned)
        val frames = aligned / bytesPerFrame
        val timeUs = Util.scaleLargeTimestamp(frameCount, C.MICROS_PER_SECOND, sampleRate.toLong())
        outputTrack.sampleMetadata(timeUs, C.BUFFER_FLAG_KEY_FRAME, aligned, 0, null)
        frameCount += frames
        dataRemaining -= aligned.toLong()
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        if (position == 0L) {
            initialized = false
            frameCount = 0
            dataRemaining = 0
        } else if (bytesPerFrame > 0 && position >= dataStart) {
            val aligned = dataStart + ((position - dataStart) / bytesPerFrame) * bytesPerFrame
            frameCount = (aligned - dataStart) / bytesPerFrame
            dataRemaining = (dataEnd - aligned).coerceAtLeast(0L)
        }
    }

    override fun release() = Unit

    private fun parseHeader(input: ExtractorInput) {
        val formHeader = ByteArray(12)
        input.readFully(formHeader, 0, formHeader.size)
        if (!formHeader.copyOfRange(0, 4).contentEquals("FORM".toByteArray())) {
            throw ParserException.createForMalformedContainer("Missing AIFF FORM header", null)
        }
        val formType = String(formHeader, 8, 4, Charsets.US_ASCII)
        if (formType != "AIFF" && formType != "AIFC") {
            throw ParserException.createForUnsupportedContainerFeature("Unsupported AIFF form: $formType")
        }

        var foundCommon = false
        while (true) {
            val chunkHeader = ByteArray(8)
            try {
                input.readFully(chunkHeader, 0, chunkHeader.size)
            } catch (_: EOFException) {
                throw ParserException.createForMalformedContainer("AIFF has no SSND audio chunk", null)
            }
            val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
            val chunkSize = unsignedInt(chunkHeader, 4)
            if (chunkSize > Int.MAX_VALUE.toLong()) {
                throw ParserException.createForUnsupportedContainerFeature("AIFF chunk is too large")
            }
            when (chunkId) {
                "COMM" -> {
                    if (chunkSize < 18L || (formType == "AIFC" && chunkSize < 22L)) {
                        throw ParserException.createForMalformedContainer("Invalid AIFF/AIFC COMM chunk", null)
                    }
                    val bytesToRead = min(chunkSize, 64L).toInt()
                    val common = ByteArray(bytesToRead)
                    input.readFully(common, 0, bytesToRead)
                    channels = unsignedShort(common, 0)
                    val declaredFrames = unsignedInt(common, 2)
                    totalFrames = declaredFrames
                    bitsPerSample = unsignedShort(common, 6)
                    sampleRate = extended80ToInt(common, 8)
                    val compression = if (formType == "AIFC" && common.size >= 22) {
                        String(common, 18, 4, Charsets.US_ASCII)
                    } else "NONE"
                    littleEndian = compression == "sowt"
                    if (compression !in setOf("NONE", "twos", "sowt")) {
                        throw ParserException.createForUnsupportedContainerFeature("Unsupported AIFC compression: $compression")
                    }
                    if (channels !in 1..8 || sampleRate !in 1..384000 ||
                        bitsPerSample !in setOf(8, 16, 24, 32)
                    ) {
                        throw ParserException.createForUnsupportedContainerFeature(
                            "Unsupported AIFF PCM layout: $channels channels, $sampleRate Hz, $bitsPerSample bits"
                        )
                    }
                    if (bitsPerSample >= 24 && Build.VERSION.SDK_INT < 31) {
                        throw ParserException.createForUnsupportedContainerFeature(
                            "24/32-bit PCM output requires Android 12 or newer"
                        )
                    }
                    bytesPerFrame = channels * (bitsPerSample / 8)
                    durationUs = Util.scaleLargeTimestamp(declaredFrames, C.MICROS_PER_SECOND, sampleRate.toLong())
                    val pcmEncoding = when (bitsPerSample) {
                        8 -> C.ENCODING_PCM_8BIT
                        16 -> if (littleEndian) C.ENCODING_PCM_16BIT else C.ENCODING_PCM_16BIT_BIG_ENDIAN
                        24 -> if (littleEndian) C.ENCODING_PCM_24BIT else C.ENCODING_PCM_24BIT_BIG_ENDIAN
                        else -> if (littleEndian) C.ENCODING_PCM_32BIT else C.ENCODING_PCM_32BIT_BIG_ENDIAN
                    }
                    val bitrate = sampleRate * bytesPerFrame * 8
                    val format = Format.Builder()
                        .setContainerMimeType("audio/aiff")
                        .setSampleMimeType(MimeTypes.AUDIO_RAW)
                        .setAverageBitrate(bitrate)
                        .setPeakBitrate(bitrate)
                        .setMaxInputSize(maxOf(bytesPerFrame, sampleRate * bytesPerFrame / 10))
                        .setChannelCount(channels)
                        .setSampleRate(sampleRate)
                        .setPcmEncoding(pcmEncoding)
                        .build()
                    track?.format(format)
                    track?.durationUs(durationUs)
                    foundCommon = true
                    val remaining = chunkSize - bytesToRead
                    if (remaining > 0) input.skipFully(remaining.toInt())
                    if ((chunkSize and 1L) != 0L) input.skipFully(1)
                }
                "SSND" -> {
                    if (!foundCommon || chunkSize < 8L) {
                        throw ParserException.createForMalformedContainer("AIFF SSND appeared before a valid COMM chunk", null)
                    }
                    val soundHeader = ByteArray(8)
                    input.readFully(soundHeader, 0, soundHeader.size)
                    val offset = unsignedInt(soundHeader, 0)
                    if (offset > chunkSize - 8L) throw ParserException.createForMalformedContainer("Invalid AIFF SSND offset", null)
                    if (offset > 0L) input.skipFully(offset.toInt())
                    dataStart = input.position
                    dataRemaining = chunkSize - 8L - offset
                    dataEnd = dataStart + dataRemaining
                    targetSampleBytes = maxOf(bytesPerFrame, sampleRate * bytesPerFrame / 10)
                    val seekableFrames = minOf(totalFrames, dataRemaining / bytesPerFrame)
                    durationUs = Util.scaleLargeTimestamp(seekableFrames, C.MICROS_PER_SECOND, sampleRate.toLong())
                    track?.durationUs(durationUs)
                    output?.endTracks()
                    output?.seekMap(AiffSeekMap(dataStart, seekableFrames, bytesPerFrame, sampleRate))
                    initialized = true
                    return
                }
                else -> input.skipFully((chunkSize + (chunkSize and 1L)).toInt())
            }
        }
    }

    private fun unsignedShort(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xff) shl 8) or (bytes[offset + 1].toInt() and 0xff)

    private fun unsignedInt(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private fun extended80ToInt(bytes: ByteArray, offset: Int): Int {
        val exponent = (((bytes[offset].toInt() and 0x7f) shl 8) or
            (bytes[offset + 1].toInt() and 0xff))
        if (exponent == 0) return 0
        val mantissaBytes = bytes.copyOfRange(offset + 2, offset + 10)
        val mantissa = BigInteger(1, mantissaBytes).toDouble() / 9.223372036854776E18
        val rate = Math.scalb(mantissa, exponent - 16383)
        return if (bytes[offset].toInt() and 0x80 != 0) -rate.roundToInt() else rate.roundToInt()
    }
}

@OptIn(UnstableApi::class)
@UnstableApi
internal class AiffSeekMap(
    private val dataStart: Long,
    private val totalFrames: Long,
    private val bytesPerFrame: Int,
    private val sampleRate: Int,
) : SeekMap {
    override fun isSeekable(): Boolean = totalFrames > 0 && bytesPerFrame > 0 && sampleRate > 0
    override fun getDurationUs(): Long =
        Util.scaleLargeTimestamp(totalFrames, C.MICROS_PER_SECOND, sampleRate.toLong())

    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        if (!isSeekable()) return SeekMap.SeekPoints(SeekPoint.START)
        val requestedFrame = Util.scaleLargeTimestamp(timeUs.coerceAtLeast(0L), sampleRate.toLong(), C.MICROS_PER_SECOND)
            .coerceIn(0L, (totalFrames - 1).coerceAtLeast(0L))
        val position = dataStart + requestedFrame * bytesPerFrame
        val actualTime = Util.scaleLargeTimestamp(requestedFrame, C.MICROS_PER_SECOND, sampleRate.toLong())
        return SeekMap.SeekPoints(SeekPoint(actualTime, position))
    }
}
