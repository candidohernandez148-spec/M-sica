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
        description = "Esta sección está preparada para organizar audiolibros locales. Todavía no hay un catálogo de audiolibros implementado.",
        modifier = modifier
    )
}
