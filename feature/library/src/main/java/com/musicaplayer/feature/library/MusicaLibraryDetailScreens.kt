package com.musicaplayer.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.feature.components.MusicaTrackArtwork
import com.musicaplayer.feature.components.MusicaTrackRow
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface

@Composable
fun MusicaAlbumDetailScreen(
    title: String,
    artist: String,
    tracks: List<LocalMusicTrack>,
    favoriteUris: Set<String>,
    onBack: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
            Text("Todos los álbumes", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
        }
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(title, color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(artist, color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tracks, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = { onFavorite(track) }) {
                    onPlay(track)
                }
            }
        }
    }
}

@Composable
fun MusicaArtistDetailScreen(
    artistName: String,
    albums: List<Pair<Pair<String, String>, List<LocalMusicTrack>>>,
    onBack: () -> Unit,
    onShuffle: () -> Unit,
    onOpenAlbum: (Pair<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
            Text("Todos los artistas", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
        }
        val representative = albums.firstOrNull()?.second?.firstOrNull()
        MusicaGlassSurface(
            color = MusicaColors.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (representative != null) {
                    MusicaTrackArtwork(representative.uri.toString(), Modifier.size(104.dp), RoundedCornerShape(16.dp), maxDecodeDimension = 512)
                } else {
                    Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(42.dp))
                    }
                }
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("ARTISTA", color = MusicaColors.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text(artistName, color = MusicaColors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    Text("${albums.size} álbumes · ${albums.sumOf { it.second.size }} canciones", color = MusicaColors.secondary, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
        if (albums.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onShuffle) {
                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                    Text("Aleatorio", color = MusicaColors.accent, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        if (albums.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Este artista todavía no tiene álbumes en la biblioteca.", color = MusicaColors.secondary, fontSize = 13.sp)
            }
        } else {
            MusicaAlbumGrid(albums, onOpenAlbum, Modifier.weight(1f))
        }
    }
}

@Composable
fun MusicaGenreDetailScreen(
    genreName: String,
    tracks: List<LocalMusicTrack>,
    favoriteUris: Set<String>,
    onBack: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
            Text("Todos los géneros", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
        }
        Text(genreName, color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tracks, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = { onFavorite(track) }) {
                    onPlay(track)
                }
            }
        }
    }
}

@Composable
fun MusicaMetadataListScreen(
    tracks: List<LocalMusicTrack>,
    onEdit: (LocalMusicTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(tracks, key = { it.uri.toString() }) { track ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicaTrackArtwork(track.uri.toString(), Modifier.size(48.dp))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(track.title, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${track.artist} · ${track.album}", color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onEdit(track) }) {
                    Icon(Icons.Default.Edit, contentDescription = "Editar metadatos", tint = MusicaColors.accent)
                }
            }
        }
    }
}


@Composable
fun MusicaComposerDetailScreen(
    composerName: String,
    tracks: List<LocalMusicTrack>,
    favoriteUris: Set<String>,
    onBack: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
            Text("Todos los compositores", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
        }
        Text(
            composerName,
            color = MusicaColors.text,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        if (tracks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No hay canciones disponibles para este compositor.", color = MusicaColors.secondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(tracks, key = { it.uri.toString() }) { track ->
                    MusicaTrackRow(
                        track,
                        isFavorite = track.uri.toString() in favoriteUris,
                        onFavorite = { onFavorite(track) }
                    ) {
                        onPlay(track)
                    }
                }
            }
        }
    }
}
