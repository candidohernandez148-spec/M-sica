package com.musicaplayer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFolderExclusionTest {
    @Test
    fun excludesExactFolderAndItsDescendants() {
        val excluded = setOf("Music/Live")
        assertTrue(isLibraryFolderExcluded("Music/Live", excluded))
        assertTrue(isLibraryFolderExcluded("Music/Live/2024", excluded))
        assertFalse(isLibraryFolderExcluded("Music/Live2", excluded))
        assertFalse(isLibraryFolderExcluded("Music/Studio", excluded))
    }

    @Test
    fun rootExclusionMatchesOnlyRootLevelFiles() {
        val excluded = setOf("")
        assertTrue(isLibraryFolderExcluded("", excluded))
        assertFalse(isLibraryFolderExcluded("Album", excluded))
        assertFalse(isLibraryFolderExcluded("Album/Disc 1", excluded))
    }

    @Test
    fun normalizesSeparatorsAndWhitespace() {
        assertTrue(isLibraryFolderExcluded("  Music//Live/  ", setOf("Music/Live")))
    }
}
