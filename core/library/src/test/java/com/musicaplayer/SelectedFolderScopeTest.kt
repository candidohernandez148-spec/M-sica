package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedFolderScopeTest {
    @Test
    fun primaryVolumeIsMappedToExternalPrimary() {
        assertEquals(
            SelectedFolderScope("external_primary", "music/flac"),
            selectedFolderScope("primary:Music/FLAC")
        )
    }

    @Test
    fun removableVolumeIsPreserved() {
        assertEquals(
            SelectedFolderScope("a1b2-c3d4", "audio"),
            selectedFolderScope("A1B2-C3D4:Audio")
        )
    }

    @Test
    fun acceptsSelectedFolderAndDescendantsOnly() {
        val scope = SelectedFolderScope("external_primary", "music/flac")
        assertTrue(isMediaStoreTrackInSelectedFolder("Music/FLAC/", "external_primary", scope))
        assertTrue(isMediaStoreTrackInSelectedFolder("Music/FLAC/Live", "external_primary", scope))
        assertFalse(isMediaStoreTrackInSelectedFolder("Music/MP3", "external_primary", scope))
        assertFalse(isMediaStoreTrackInSelectedFolder("Podcasts/Music/FLAC", "external_primary", scope))
    }

    @Test
    fun rejectsSamePathOnAnotherVolume() {
        val scope = SelectedFolderScope("a1b2-c3d4", "music")
        assertFalse(isMediaStoreTrackInSelectedFolder("Music/FLAC", "external_primary", scope))
    }

    @Test
    fun selectedVolumeRootIncludesItsFolders() {
        val scope = SelectedFolderScope("external_primary", "")
        assertTrue(isMediaStoreTrackInSelectedFolder("Music/FLAC", "external_primary", scope))
    }
}
