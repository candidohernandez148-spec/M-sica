package com.musicaplayer

/** Parses common track/disc tags such as "3", "03/12", or "2/2". */
object TrackIndexParser {
    fun parse(value: String?): Int? =
        value?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}
