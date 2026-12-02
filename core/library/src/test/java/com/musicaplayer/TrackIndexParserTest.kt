package com.musicaplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackIndexParserTest {
    @Test fun parsesSimpleAndTotalTrackTags() {
        assertEquals(3, TrackIndexParser.parse("3"))
        assertEquals(3, TrackIndexParser.parse("03/12"))
        assertEquals(2, TrackIndexParser.parse("2/2"))
    }

    @Test fun rejectsMissingOrInvalidTrackTags() {
        assertNull(TrackIndexParser.parse(null))
        assertNull(TrackIndexParser.parse(""))
        assertNull(TrackIndexParser.parse("unknown"))
        assertNull(TrackIndexParser.parse("0/10"))
    }
}
