package com.musicaplayer

import java.util.Locale

/**
 * The library is intentionally audio-only. ALAC is normally carried by M4A,
 * so codec support is determined from the M4A container rather than a .alac
 * filename extension.
 */
internal object AudioFilePolicy {
    private val supportedExtensions = setOf(
        "flac", "mp3", "wav", "ogg", "opus", "m4a", "aac", "aif", "aiff"
    )

    fun extensionOf(fileName: String?): String? {
        if (fileName.isNullOrBlank()) return null
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.lastIndex) return null
        return fileName.substring(dot + 1).lowercase(Locale.ROOT)
    }

    fun isSupportedExtension(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in supportedExtensions

    fun isSupportedAudioName(fileName: String?): Boolean =
        extensionOf(fileName)?.let(::isSupportedExtension) == true
}
