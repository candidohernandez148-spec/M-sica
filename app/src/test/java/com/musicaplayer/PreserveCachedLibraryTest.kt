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
}
