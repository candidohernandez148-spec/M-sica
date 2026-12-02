package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateTrackDetectorTest {
    @Test
    fun groupsSameTitleArtistAndSimilarDuration() {
        val groups = DuplicateTrackDetector.findGroups(
            listOf(
                track("a", "Song", "Artist", 180_000),
                track("b", "song", "artist", 181_000),
                track("c", "Different", "Artist", 180_000)
            )
        )
        assertEquals(1, groups.size)
        assertEquals(setOf("a", "b"), groups.single().tracks.map { it.uri }.toSet())
    }

    @Test
    fun normalizesAccentsAndPunctuation() {
        val groups = DuplicateTrackDetector.findGroups(
            listOf(track("a", "Canción - Edit", "José", 200_000),
                track("b", "cancion edit", "Jose", 201_000))
        )
        assertEquals(1, groups.size)
    }

    @Test
    fun doesNotGroupDifferentArtistsOrDistantDurations() {
        val groups = DuplicateTrackDetector.findGroups(
            listOf(
                track("a", "Song", "Artist A", 180_000),
                track("b", "Song", "Artist B", 180_000),
                track("c", "Song", "Artist A", 190_000)
            )
        )
        assertTrue(groups.isEmpty())
    }

    @Test
    fun ignoresInvalidAndRepeatedUris() {
        val groups = DuplicateTrackDetector.findGroups(
            listOf(track("a", "Song", "Artist", 180_000),
                track("a", "Song", "Artist", 180_000),
                track("b", " ", "Artist", 180_000),
                track("c", "Song", "Artist", 0))
        )
        assertTrue(groups.isEmpty())
    }

    private fun track(uri: String, title: String, artist: String, duration: Long) =
        DuplicateCandidate(uri, title, artist, duration)
}
