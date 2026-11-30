package com.musicaplayer

/** This build indexes and reads FLAC files only. */
object LocalAudioFormatPolicy {
    val supportedExtensions: Set<String> = setOf("flac")

    fun isSupportedFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return extension in supportedExtensions
    }
}
