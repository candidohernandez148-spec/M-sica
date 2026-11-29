package com.musicaplayer

/** Product allowlist: MP3 and all unlisted formats are intentionally excluded. */
object LocalAudioFormatPolicy {
    val supportedExtensions: Set<String> = setOf("flac", "m4a", "alac", "wav", "ogg", "opus")

    fun isSupportedFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return extension in supportedExtensions
    }
}
