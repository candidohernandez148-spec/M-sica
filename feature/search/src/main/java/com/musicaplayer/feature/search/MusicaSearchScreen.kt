package com.musicaplayer.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.feature.library.MusicaTrackRow

@Composable
fun MusicaSearchField(query: String, onQueryChange: (String) -> Unit, focusRequester: FocusRequester, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().height(64.dp).focusRequester(focusRequester),
        singleLine = true,
        placeholder = { Text("Buscar en tu música") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = MusicaColors.text, unfocusedTextColor = MusicaColors.text,
            focusedContainerColor = MusicaColors.surface, unfocusedContainerColor = MusicaColors.surface,
            focusedBorderColor = MusicaColors.accent, unfocusedBorderColor = MusicaColors.divider,
            focusedLeadingIconColor = MusicaColors.accent, unfocusedLeadingIconColor = MusicaColors.secondary,
            cursorColor = MusicaColors.accent
        )
    )
}

@Composable
fun MusicaSearchResults(tracks: List<LocalMusicTrack>, favoriteUris: Set<String>, onFavorite: (LocalMusicTrack) -> Unit, onPlay: (LocalMusicTrack) -> Unit, modifier: Modifier = Modifier) {
    if (tracks.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No se encontraron canciones", color = MusicaColors.secondary, fontSize = 13.sp)
        }
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tracks, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = { onFavorite(track) }, onClick = { onPlay(track) })
            }
        }
    }
}