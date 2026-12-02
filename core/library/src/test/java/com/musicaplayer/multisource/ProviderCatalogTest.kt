package com.musicaplayer.multisource

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCatalogTest {
    @Test
    fun cloudProvidersUseDistinctSourceIds() {
        val ids = listOf(
            CloudProvider(CloudService.GOOGLE_DRIVE).descriptor.id,
            CloudProvider(CloudService.ONEDRIVE).descriptor.id,
            CloudProvider(CloudService.DROPBOX).descriptor.id
        )

        assertEquals(3, ids.toSet().size)
        assertTrue(ids.contains("cloud-google_drive"))
        assertTrue(ids.contains("cloud-onedrive"))
        assertTrue(ids.contains("cloud-dropbox"))
    }

    @Test
    fun restAndNasProvidersExposeExpectedKinds() {
        assertEquals(MediaProviderKind.PLEX, PlexProvider().descriptor.kind)
        assertEquals(MediaProviderKind.JELLYFIN, JellyfinProvider().descriptor.kind)
        assertEquals(MediaProviderKind.SUBSONIC, SubsonicProvider().descriptor.kind)
        assertEquals(MediaProviderKind.SMB, SmbProvider().descriptor.kind)
        assertEquals(MediaProviderKind.WEBDAV, WebDavProvider().descriptor.kind)
    }
}
