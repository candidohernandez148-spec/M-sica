package com.musicaplayer

import java.util.Locale

/** Formats intentionally supported by this player. MP3 is excluded. */
object AudioFileTypes {
    private val supportedExtensions = setOf("flac", "m4a", "alac", "wav", "ogg", "opus")

    fun isSupportedName(name: String?): Boolean =
        name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) in supportedExtensions

    fun isSupported(name: String?, mimeType: String?): Boolean {
        val extension = name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        if (extension.isNotBlank()) return extension in supportedExtensions
        return mimeType?.lowercase(Locale.ROOT) in setOf(
            "audio/flac", "audio/mp4", "audio/x-m4a", "audio/wav", "audio/x-wav", "audio/ogg", "application/ogg", "audio/opus"
        )
    }

    fun isMp3(name: String?, mimeType: String?): Boolean =
        name?.substringAfterLast('.', "")?.equals("mp3", ignoreCase = true) == true ||
            mimeType.equals("audio/mpeg", ignoreCase = true) ||
            mimeType.equals("audio/mp3", ignoreCase = true)
}
