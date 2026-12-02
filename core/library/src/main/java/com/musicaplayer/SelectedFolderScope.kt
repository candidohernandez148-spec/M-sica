package com.musicaplayer

import java.util.Locale

data class SelectedFolderScope(
    val volumeName: String,
    val relativePath: String
)

fun selectedFolderScope(documentId: String): SelectedFolderScope? {
    val separator = documentId.indexOf(':')
    if (separator <= 0) return null

    val rawVolume = documentId.substring(0, separator).trim()
    if (rawVolume.isBlank()) return null
    val volume = if (rawVolume.equals("primary", ignoreCase = true)) {
        "external_primary"
    } else {
        rawVolume.lowercase(Locale.ROOT)
    }
    val path = normalizeMediaStorePath(documentId.substring(separator + 1))
    return SelectedFolderScope(volume, path)
}

fun isMediaStoreTrackInSelectedFolder(
    relativePath: String?,
    volumeName: String?,
    scope: SelectedFolderScope
): Boolean {
    val actualVolume = volumeName?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (actualVolume.isBlank() || actualVolume != scope.volumeName) return false

    val actualPath = normalizeMediaStorePath(relativePath.orEmpty())
    if (scope.relativePath.isBlank()) return true
    return actualPath == scope.relativePath || actualPath.startsWith(scope.relativePath + "/")
}

private fun normalizeMediaStorePath(path: String): String =
    path.trim().replace('\\', '/').trim('/').replace(Regex("/+"), "/").lowercase(Locale.ROOT)
