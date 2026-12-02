package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLyricsParserTest {
    @Test
    fun parsesEmbeddedTimedLyricsAndMultipleTimestamps() {
        val lines = LocalLyricsParser.parse("[00:01.20][00:02.50]Primera línea\n[00:03.00]Segunda línea")
        assertEquals(listOf(1200L, 2500L, 3000L), lines.map { it.timeMs })
        assertEquals(listOf("Primera línea", "Primera línea", "Segunda línea"), lines.map { it.text })
    }

    @Test
    fun preservesUntimedLyricsAndIgnoresMetadataHeaders() {
        val lines = LocalLyricsParser.parse("[ar:Artista]\n[ti:Título]\nPrimera línea\nSegunda línea")
        assertEquals(listOf("Primera línea", "Segunda línea"), lines.map { it.text })
        assertTrue(lines.all { it.timeMs == null })
    }

    @Test
    fun activeLineIndexAppliesOffsetAndKeepsFirstLineBeforeStart() {
        val lines = LocalLyricsParser.parse("[00:01.00]Uno\n[00:02.00]Dos")
        assertEquals(0, LocalLyricsParser.activeLineIndex(lines, 500L))
        assertEquals(0, LocalLyricsParser.activeLineIndex(lines, 1500L, 600))
        assertEquals(1, LocalLyricsParser.activeLineIndex(lines, 2600L))
    }
}
