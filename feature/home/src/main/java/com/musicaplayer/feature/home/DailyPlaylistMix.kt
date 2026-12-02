package com.musicaplayer.feature.home

import com.musicaplayer.LocalMusicTrack

data class DailyPlaylistMix(
    val key: String,
    val title: String,
    val subtitle: String,
    val tracks: List<LocalMusicTrack>
)
