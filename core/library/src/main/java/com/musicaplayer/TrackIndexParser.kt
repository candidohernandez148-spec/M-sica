package com.musicaplayer

object TrackIndexParser {
    fun parse(value: String?): Int? =
        value?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}
