package com.musicaplayer.feature.audiobooks

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.musicaplayer.MusicaEmptyState

@Composable
fun MusicaAudiobooksScreen(modifier: Modifier = Modifier) {
    MusicaEmptyState(
        icon = Icons.Default.Book,
        title = "Audiolibros",
        description = "Gestiona capítulos y progreso de reproducción por fuente en una cola dedicada.",
        modifier = modifier
    )
}
