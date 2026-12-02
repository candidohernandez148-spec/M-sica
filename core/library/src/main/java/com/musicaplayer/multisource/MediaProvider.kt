package com.musicaplayer.multisource

import androidx.media3.common.MediaItem

enum class MediaProviderKind {
    LOCAL,
    PLEX,
    JELLYFIN,
    SUBSONIC,
    SMB,
    WEBDAV,
    CLOUD
}

enum class CloudService {
    GOOGLE_DRIVE,
    ONEDRIVE,
    DROPBOX
}

data class MediaProviderDescriptor(
    val id: String,
    val displayName: String,
    val kind: MediaProviderKind
)

data class ProviderTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val sourceId: String,
    val mediaItem: MediaItem
)

data class ProviderScanResult(
    val providerId: String,
    val tracks: List<ProviderTrack>,
    val refreshedAtEpochMs: Long = System.currentTimeMillis(),
    val fromNetwork: Boolean,
    val warnings: List<String> = emptyList()
)

interface MediaProvider {
    val descriptor: MediaProviderDescriptor

    suspend fun refresh(): ProviderScanResult
}
