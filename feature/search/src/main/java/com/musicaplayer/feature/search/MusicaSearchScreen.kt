package com.musicaplayer.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeActionimport androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaEmptyState
import com.musicaplayer.feature.components.MusicaTrackRow

@Composable
fun MusicaSearchField(query: String, onQueryChange: (String) -> Unit, focusRequester: FocusRequester, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester),
        singleLine = true,
        label = { Text("Buscar en tu música") },
        placeholder = { Text("Canciones, artistas, álbumes, géneros o compositores") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Borrar búsqueda")
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedTextColor = MusicaColors.text, unfocusedTextColor = MusicaColors.text,
            focusedContainerColor = MusicaColors.surface, unfocusedContainerColor = MusicaColors.surface,
            focusedBorderColor = MusicaColors.accent, unfocusedBorderColor = MusicaColors.divider,
            focusedLeadingIconColor = MusicaColors.accent, unfocusedLeadingIconColor = MusicaColors.secondary,
            focusedLabelColor = MusicaColors.accent, unfocusedLabelColor = MusicaColors.secondary,
            focusedTrailingIconColor = MusicaColors.secondary, unfocusedTrailingIconColor = MusicaColors.secondary,
            cursorColor = MusicaColors.accent
        )
    )
}

@Composable
fun MusicaSearchResults(tracks: List<LocalMusicTrack>, query: String, onClearQuery: () -> Unit, favoriteUris: Set<String>, onFavorite: (LocalMusicTrack) -> Unit, onPlay: (LocalMusicTrack) -> Unit, modifier: Modifier = Modifier) {
    if (tracks.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Search,
            title = "No encontramos resultados",
            description = "Prueba con otro título, artista o álbum.",
            modifier = modifier,
            action = if (query.isNotBlank()) {
                { TextButton(onClick = onClearQuery) { Text("Borrar búsqueda") } }
            } else null
        )
    } else {
        LazyColumn(modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tracks, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = { onFavorite(track) }) { onPlay(track) }
            }
        }
    }
}
