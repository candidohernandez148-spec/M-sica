package com.musicaplayer
import org.junit.Assert.assertEquals
import org.junit.Test
class LrcParserTest {
    @Test fun parsesMultipleTimestampsAndSorts() {
        val result = LrcParser.parse("[00:02.50][00:01.00]Hola\n[01:03.125]Mundo")
        assertEquals(listOf(1_000L, 2_500L, 63_125L), result.map { it.timeMs })
        assertEquals("Hola", result[0].text)
    }
    @Test fun appliesOffsetAndFindsActiveLine() {
        val lines = LrcParser.parse("[offset:500]\n[00:01.00]Inicio\n[00:02.00]Final")
        assertEquals(1_500L, lines.first().timeMs)
        assertEquals(1, LrcParser.activeIndex(lines, 2_600L))
    }
    @Test fun ignoresUntimedLines() { assertEquals(0, LrcParser.parse("texto sin tiempo").size) }
}
