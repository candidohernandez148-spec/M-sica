package com.musicaplayer

/** Only local FLAC and MP3 files are indexed by this player. */
object LocalAudioFormatPolicy {
    val supportedExtensions: Set<String> = setOf("flac", "mp3" )

    fun isSupportedFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return extension in supportedExtensions
    }
}
