package com.musicaplayer.feature.wear

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.musicaplayer.MusicaEmptyState

@Composable
fun MusicaWearScreen(modifier: Modifier = Modifier) {
    MusicaEmptyState(
        icon = Icons.Default.WatchLater,
        title = "Modo Wear",
        description = "Sincroniza controles esenciales para Android Wear y sesiones activas de MediaSession.",
        modifier = modifier
    )
}
