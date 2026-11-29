package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLyricsParserTest {
    @Test
    fun parsesLrcTimestampsAndMultipleTimesPerLine() {
        val lines = LocalLyricsParser.parse("[00:01.20][00:02.3]Hello\n[ar:Artist]\n[00:04.00]World")
        assertEquals(3, lines.size)
        assertEquals(1200L, lines[0].timeMs)
        assertEquals(2300L, lines[1].timeMs)
        assertEquals("Hello", lines[0].text)
        assertEquals("World", lines[2].text)
    }

    @Test
    fun keepsPlainTextLines() {
        val lines = LocalLyricsParser.parse("First line\nSecond line")
        assertEquals(2, lines.size)
        assertTrue(lines.all { it.timeMs == null })
    }

    @Test
    fun findsCurrentTimedLine() {
        val lines = LocalLyricsParser.parse("[00:01.00]One\n[00:03.00]Two")
        assertEquals(0, LocalLyricsParser.activeLineIndex(lines, 2000))
        assertEquals(1, LocalLyricsParser.activeLineIndex(lines, 4000))
    }

    @Test
    fun positiveOffsetDelaysLyricsAndNegativeOffsetAdvancesThem() {
        val lines = LocalLyricsParser.parse("[00:01.00]One\n[00:03.00]Two")
        assertEquals(0, LocalLyricsParser.activeLineIndex(lines, 3200, 500))
        assertEquals(1, LocalLyricsParser.activeLineIndex(lines, 2600, -500))
    }

    @Test
    fun offsetBeforeFirstLineKeepsFirstTimedLineSelected() {
        val lines = LocalLyricsParser.parse("[00:01.00]One\n[00:03.00]Two")
        assertEquals(0, LocalLyricsParser.activeLineIndex(lines, 500, 5000))
    }
}
