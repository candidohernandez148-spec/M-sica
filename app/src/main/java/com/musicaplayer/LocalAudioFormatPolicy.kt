package com.musicaplayer

object LocalAudioFormatPolicy {
    val supportedExtensions: Set<String> = setOf("flac", "mp3")

    fun isSupportedFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return extension in supportedExtensions
    }
}
