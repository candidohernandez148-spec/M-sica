package com.musicaplayer

import java.util.Locale

/** Only formats intentionally supported by this player. */
object AudioFileTypes {
    private val supportedExtensions = setOf("flac", "mp3")

    fun isSupportedName(name: String?): Boolean =
        name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) in supportedExtensions

    fun isSupported(name: String?, mimeType: String?): Boolean {
        val extension = name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT).orEmpty()
        if (extension.isNotBlank()) return extension in supportedExtensions
        return mimeType?.lowercase(Locale.ROOT) in setOf("audio/flac", "audio/mpeg", "audio/mp3")
    }

    fun isMp3(name: String?, mimeType: String?): Boolean =
        name?.substringAfterLast('.', "")?.equals("mp3", ignoreCase = true) == true ||
            mimeType.equals("audio/mpeg", ignoreCase = true) ||
            mimeType.equals("audio/mp3", ignoreCase = true)
}
