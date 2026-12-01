package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class PreserveCachedLibraryTest {
    @Test
    fun emptyScanKeepsPreviouslyCachedSongs() {
        val cached = listOf("one.flac", "two.flac")
        assertEquals(cached, preserveCachedTracksOnEmptyScan(emptyList<String>(), cached))
    }

    @Test
    fun nonEmptyScanUsesUpdatedLibrary() {
        val cached = listOf("one.flac")
        val scanned = listOf("one.flac", "two.flac")
        assertEquals(scanned, preserveCachedTracksOnEmptyScan(scanned, cached))
    }

    @Test
    fun emptyScanWithNoCacheRemainsEmpty() {
        assertEquals(emptyList<String>(), preserveCachedTracksOnEmptyScan(emptyList<String>(), emptyList<String>()))
    }

    @Test
    fun emptyProviderListingDoesNotPruneAnIndexedLibrary() {
        assertEquals(true, shouldPreserveIndexedLibraryAfterEmptyScan(0, 24))
    }

    @Test
    fun firstEmptyScanCanInitializeAnEmptyLibrary() {
        assertEquals(false, shouldPreserveIndexedLibraryAfterEmptyScan(0, 0))
    }

    @Test
    fun scanWithVisibleTracksCanPruneRemovedEntries() {
        assertEquals(false, shouldPreserveIndexedLibraryAfterEmptyScan(12, 24))
    }

    @Test
    fun sourceFingerprintDetectsModifiedTimestamp() {
        assertEquals(true, isTrackSourceChanged(100L, 2048L, 200L, 2048L))
    }

    @Test
    fun sourceFingerprintDetectsChangedFileSize() {
        assertEquals(true, isTrackSourceChanged(100L, 2048L, 100L, 4096L))
    }

    @Test
    fun unavailableSourceFingerprintDoesNotForceRepeatedReads() {
        assertEquals(false, isTrackSourceChanged(0L, 0L, 0L, 0L))
    }

    @Test
    fun unchangedSourceFingerprintIsSkipped() {
        assertEquals(false, isTrackSourceChanged(100L, 2048L, 100L, 2048L))
    }
}
