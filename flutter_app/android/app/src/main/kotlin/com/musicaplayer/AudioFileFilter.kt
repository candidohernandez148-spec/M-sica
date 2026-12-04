package com.musicaplayer

/**
 * File-name gate for the local audio library.
 *
 * Artwork is read only from metadata embedded inside an accepted audio file;
 * standalone images, videos, documents, archives and sidecar lyric files are
 * never library entries.
 */
internal object AudioFileFilter {
    private val supportedExtensions = setOf(
        "flac",
        "mp3",
        "alac",
        "wav",
        "ogg",
        "opus",
        "m4a",
        "aac",
        "aif",
        "aiff",
    )

    fun isSupportedAudioFileName(fileName: String?): Boolean {
        if (fileName.isNullOrBlank()) return false
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return extension in supportedExtensions
    }
}
