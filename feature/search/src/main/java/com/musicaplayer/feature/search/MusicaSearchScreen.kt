package com.musicaplayer.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaEmptyState
import com.musicaplayer.feature.components.MusicaTrackRow

private const val QUICK_FAVORITES_FILTER = "Favoritos"
private const val QUICK_FLAC_FILTER = "FLAC"
private const val QUICK_MP3_FILTER = "MP3"

@Composable
fun MusicaSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester),
        singleLine = true,
        placeholder = { Text("¿Qué quieres escuchar?", color = MusicaColors.secondary) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Borrar búsqueda")
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = MusicaColors.text, unfocusedTextColor = MusicaColors.text,
            focusedContainerColor = MusicaColors.elevated, unfocusedContainerColor = MusicaColors.surface,
            focusedBorderColor = MusicaColors.accent, unfocusedBorderColor = MusicaColors.divider,
            focusedLeadingIconColor = MusicaColors.accent, unfocusedLeadingIconColor = MusicaColors.secondary,
            focusedTrailingIconColor = MusicaColors.secondary, unfocusedTrailingIconColor = MusicaColors.secondary,
            cursorColor = MusicaColors.accent
        )
    )
}

@Composable
fun MusicaSearchResults(
    tracks: List<LocalMusicTrack>,
    query: String,
    onClearQuery: () -> Unit,
    favoriteUris: Set<String>,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    modifier: Modifier = Modifier,
    onQuickFilter: ((String) -> Unit)? = null
) {
    if (query.isBlank() && onQuickFilter != null) {
        val browseCards = remember(tracks, favoriteUris) {
            val topGenres = tracks.mapNotNull { it.genre?.trim()?.takeIf(String::isNotEmpty) }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4)
                .mapIndexed { index, entry ->
                    val palette = listOf(
                        listOf(Color(0xFF0284C7), Color(0xFF0369A1)),
                        listOf(Color(0xFF9333EA), Color(0xFF6B21A8)),
                        listOf(Color(0xFFE11D48), Color(0xFFBE123C)),
                        listOf(Color(0xFF4F46E5), Color(0xFF3730A3))
                    )[index % 4]
                    Triple(entry.key, entry.key, palette)
                }
            listOf(
                Triple("FLAC Lossless", QUICK_FLAC_FILTER, listOf(Color(0xFF2563EB), Color(0xFF1D4ED8))),
                Triple("Archivos MP3", QUICK_MP3_FILTER, listOf(Color(0xFF7C3AED), Color(0xFF5B21B6))),
                Triple("Tus favoritos", QUICK_FAVORITES_FILTER, listOf(Color(0xFFDB2777), Color(0xFF9D174D)))
            ) + topGenres
        }
        Column(modifier.padding(top = 12.dp)) {
            Text("Explorar tu colección", color = MusicaColors.text, fontSize = 17.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
            LazyVerticalGrid(
                modifier = Modifier.weight(1f),
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(browseCards, key = { it.first }) { (title, value, colors) ->
                    Box(
                        Modifier.fillMaxWidth().height(88.dp).clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(colors))
                            .clickable(role = Role.Button) { onQuickFilter(value) }.padding(14.dp),
                        contentAlignment = Alignment.TopStart
                    ) {
                        Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        return
    }
    if (tracks.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Search,
            title = "No encontramos resultados",
            description = "Prueba con otro título, artista o álbum.",
            modifier = modifier,
            action = if (query.isNotBlank()) {
                { TextButton(onClick = onClearQuery) { Text("Borrar búsqueda", color = MusicaColors.accent) } }
            } else null
        )
    } else {
        LazyColumn(modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tracks, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris,
                    onFavorite = { onFavorite(track) }) { onPlay(track) }
            }
        }
    }
}
