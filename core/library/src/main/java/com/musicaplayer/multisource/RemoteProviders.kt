package com.musicaplayer.multisource

abstract class PlaceholderRemoteProvider(
    override val descriptor: MediaProviderDescriptor,
    private val endpoint: String
) : MediaProvider {
    override suspend fun refresh(): ProviderScanResult = ProviderScanResult(
        providerId = descriptor.id,
        tracks = emptyList(),
        fromNetwork = true,
        warnings = listOf("${descriptor.displayName} pendiente de autenticación y sincronización ($endpoint)")
    )
}

class PlexProvider(
    endpoint: String = "https://plex.invalid"
) : PlaceholderRemoteProvider(
    descriptor = MediaProviderDescriptor(
        id = "plex",
        displayName = "Plex",
        kind = MediaProviderKind.PLEX
    ),
    endpoint = endpoint
)

class JellyfinProvider(
    endpoint: String = "https://jellyfin.invalid"
) : PlaceholderRemoteProvider(
    descriptor = MediaProviderDescriptor(
        id = "jellyfin",
        displayName = "Jellyfin",
        kind = MediaProviderKind.JELLYFIN
    ),
    endpoint = endpoint
)

class SubsonicProvider(
    endpoint: String = "https://subsonic.invalid"
) : PlaceholderRemoteProvider(
    descriptor = MediaProviderDescriptor(
        id = "subsonic",
        displayName = "Subsonic",
        kind = MediaProviderKind.SUBSONIC
    ),
    endpoint = endpoint
)

class SmbProvider(
    endpoint: String = "smb://nas/music"
) : PlaceholderRemoteProvider(
    descriptor = MediaProviderDescriptor(
        id = "smb",
        displayName = "SMB",
        kind = MediaProviderKind.SMB
    ),
    endpoint = endpoint
)

class WebDavProvider(
    endpoint: String = "https://webdav.invalid/music"
) : PlaceholderRemoteProvider(
    descriptor = MediaProviderDescriptor(
        id = "webdav",
        displayName = "WebDAV",
        kind = MediaProviderKind.WEBDAV
    ),
    endpoint = endpoint
)

class CloudProvider(
    private val service: CloudService
) : MediaProvider {
    override val descriptor = MediaProviderDescriptor(
        id = "cloud-${service.name.lowercase()}",
        displayName = when (service) {
            CloudService.GOOGLE_DRIVE -> "Google Drive"
            CloudService.ONEDRIVE -> "OneDrive"
            CloudService.DROPBOX -> "Dropbox"
        },
        kind = MediaProviderKind.CLOUD
    )

    override suspend fun refresh(): ProviderScanResult = ProviderScanResult(
        providerId = descriptor.id,
        tracks = emptyList(),
        fromNetwork = true,
        warnings = listOf("${descriptor.displayName} pendiente de autenticación OAuth y sincronización")
    )
}
