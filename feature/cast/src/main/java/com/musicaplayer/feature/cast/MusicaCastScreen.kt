package com.musicaplayer.feature.cast

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.musicaplayer.MusicaEmptyState

@Composable
fun MusicaCastScreen(modifier: Modifier = Modifier) {
    MusicaEmptyState(
        icon = Icons.Default.Cast,
        title = "Cast multi-dispositivo",
        description = "Configura destinos de reproducción remota para Plex, Jellyfin, Subsonic y Chromecast.",
        modifier = modifier
    )
}
