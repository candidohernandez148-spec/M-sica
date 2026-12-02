package com.musicaplayer.multisource

import com.musicaplayer.LocalMusicLibrary
import com.musicaplayer.LocalMusicTrack

class LocalProvider(
    private val library: LocalMusicLibrary
) : MediaProvider {
    override val descriptor = MediaProviderDescriptor(
        id = "local",
        displayName = "Dispositivo",
        kind = MediaProviderKind.LOCAL
    )

    override suspend fun refresh(): ProviderScanResult {
        val scanned = runCatching { library.scanMediaStore() }
            .recoverCatching { library.cachedTracks() }
            .getOrDefault(emptyList())

        return ProviderScanResult(
            providerId = descriptor.id,
            tracks = scanned.map { it.toProviderTrack(descriptor.id) },
            fromNetwork = false
        )
    }
}

private fun LocalMusicTrack.toProviderTrack(sourceId: String): ProviderTrack = ProviderTrack(
    id = uri.toString(),
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    sourceId = sourceId,
    mediaItem = mediaItem
)
