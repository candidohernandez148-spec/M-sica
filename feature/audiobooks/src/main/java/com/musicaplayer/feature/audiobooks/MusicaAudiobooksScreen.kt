package com.musicaplayer.feature.audiobooks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaEmptyState
import com.musicaplayer.MusicaGlassSurface

@Composable
fun MusicaAudiobooksScreen(
    tracks: List<LocalMusicTrack>,
    layoutMode: String,
    onPlay: (LocalMusicTrack, List<LocalMusicTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    val books = remember(tracks) {
        tracks.filter(::isAudiobookTrack)
            .groupBy { track ->
                track.album.takeIf(String::isNotBlank)
                    ?: track.folderPath.substringAfterLast('/').ifBlank { track.title }
            }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
            .toList()
    }
    var selectedBook by remember { mutableStateOf<String?>(null) }
    val selectedTracks = books.firstOrNull { it.first == selectedBook }?.second.orEmpty()

    if (selectedBook != null) {
        Column(modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().clickable { selectedBook = null }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MusicaColors.accent)
                Text("Todos los audiolibros", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            Text(selectedBook.orEmpty(), color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(selectedTracks, key = { it.uri.toString() }) { track ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPlay(track, selectedTracks) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Book, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(track.title, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1)
                        }
                        IconButton(onClick = { onPlay(track, selectedTracks) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir capítulo", tint = MusicaColors.accent)
                        }
                    }
                }
            }
        }
    } else if (books.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Book,
            title = "No hay audiolibros locales",
            description = "Añade archivos a una carpeta llamada Audiolibros o Audiobooks, o usa el género Audiolibro / Audiobook en sus metadatos.",
            modifier = modifier
        )
    } else if (layoutMode == "grid") {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            gridItems(books, key = { it.first }) { book ->
                AudiobookCard(book.first, book.second.size, { selectedBook = book.first }, { onPlay(book.second.first(), book.second) })
            }
        }
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(books, key = { it.first }) { book ->
                AudiobookCard(book.first, book.second.size, { selectedBook = book.first }, { onPlay(book.second.first(), book.second) })
            }
        }
    }
}

@Composable
private fun AudiobookCard(
    title: String,
    trackCount: Int,
    onOpen: () -> Unit,
    onPlay: () -> Unit
) {
    MusicaGlassSurface(
        color = MusicaColors.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Book, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(34.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("$trackCount capítulos", color = MusicaColors.secondary, fontSize = 12.sp)
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir audiolibro", tint = MusicaColors.accent)
            }
        }
    }
}

private fun isAudiobookTrack(track: LocalMusicTrack): Boolean {
    val genre = track.genre.orEmpty().lowercase()
    val folder = track.folderPath.lowercase()
    return genre.contains("audiobook") || genre.contains("audiolibro") || genre.contains("spoken word") ||
        folder.split('/').any { it == "audiobooks" || it == "audiolibros" || it == "audiobook" || it == "audiolibro" }
}
