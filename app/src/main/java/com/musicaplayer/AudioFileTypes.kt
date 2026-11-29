package com.musicaplayer

import java.util.Locale

/** Formats intentionally supported by this player. MP3 is excluded. */
object AudioFileTypes {
    private val supportedExtensions = setOf("flac", "m4a", "alac", "wav", "ogg", "opus")

    fun isSupportedName(name: String?): Boolean =
        name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) in supportedExtensions

    fun isMp3(name: String?, mimeType: String?): Boolean =
        name?.substringAfterLast('.', "")?.equals("mp3", ignoreCase = true) == true ||
            mimeType.equals("audio/mpeg", ignoreCase = true) ||
            mimeType.equals("audio/mp3", ignoreCase = true)
}
