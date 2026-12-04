package com.musicaplayer.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.feature.components.MusicaTrackArtwork
import com.musicaplayer.feature.components.MusicaTrackRow
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.MusicaBackRow

@Composable
fun MusicaAlbumDetailScreen(
    title: String,
    artist: String,
    tracks: List<LocalMusicTrack>,
    favoriteUris: Set<String>,
    onBack: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coverTrack = tracks.firstOrNull()
    val albumYear = tracks.firstNotNullOfOrNull { it.year?.takeIf(String::isNotBlank) }
    Column(modifier.fillMaxSize()) {
        MusicaBackRow("Álbumes", onBack = onBack)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (coverTrack != null) {
                        MusicaTrackArtwork(
                            coverTrack.uri.toString(),
                            Modifier.size(208.dp).clip(RoundedCornerShape(16.dp)),
                            RoundedCornerShape(16.dp),
                            maxDecodeDimension = 640
                        )
                    }
                    Text("ÁLBUM", color = MusicaColors.accent, fontSize = 10.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp), textAlign = TextAlign.Center)
                    Text(title, color = MusicaColors.text, fontSize = 23.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                    Text(listOfNotNull(artist, albumYear, "${tracks.size} canciones").joinToString(" · "),
                        color = MusicaColors.secondary, fontSize = 13.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onShuffle, enabled = tracks.isNotEmpty(), modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Default.Shuffle, contentDescription = "Reproducir álbum aleatoriamente",
                                tint = MusicaColors.accent, modifier = Modifier.size(26.dp))
                        }
                        Box(Modifier.size(54.dp).clip(CircleShape).background(MusicaColors.accent),
                            contentAlignment = Alignment.Center) {
                            IconButton(onClick = { tracks.firstOrNull()?.let(onPlay) }, enabled = tracks.isNotEmpty(),
                                modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir álbum",
                                    tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                    }
                }
            }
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
    tracks: List<LocalMusicTrack>,
    albums: List<Pair<Pair<String, String>, List<LocalMusicTrack>>>,
    favoriteUris: Set<String>,
    onBack: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    onShuffle: () -> Unit,
    onOpenAlbum: (Pair<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize()) {
        MusicaBackRow("Todos los artistas", onBack = onBack)
        val representative = albums.firstOrNull()?.second?.firstOrNull() ?: tracks.firstOrNull()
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
                    Text("${albums.size} álbumes · ${tracks.size} canciones", color = MusicaColors.secondary, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
        if (tracks.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onShuffle) {
                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                    Text("Aleatorio", color = MusicaColors.accent, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        if (albums.isEmpty() && tracks.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Este artista todavía no tiene canciones en la biblioteca.", color = MusicaColors.secondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (albums.isNotEmpty()) {
                    item {
                        Text(
                            "Álbumes",
                            color = MusicaColors.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                        )
                    }
                    items(albums, key = { it.first.toString() }) { album ->
                        val first = album.second.firstOrNull()
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { onOpenAlbum(album.first) }
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (first != null) {
                                MusicaTrackArtwork(first.uri.toString(), Modifier.size(56.dp), RoundedCornerShape(12.dp), maxDecodeDimension = 320)
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(album.first.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${album.second.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
                if (tracks.isNotEmpty()) {
                    item {
                        Text(
                            "Canciones",
                            color = MusicaColors.text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                        )
                    }
                    items(tracks, key = { it.uri.toString() }) { track ->
                        MusicaTrackRow(
                            track,
                            isFavorite = track.uri.toString() in favoriteUris,
                            onFavorite = { onFavorite(track) }
                        ) { onPlay(track) }
                    }
                }
            }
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
        MusicaBackRow("Todos los géneros", onBack = onBack)
        Text(genreName, color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 10.dp))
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
                MusicaTrackArtwork(track.uri.toString(), Modifier.size(48.dp), RoundedCornerShape(12.dp), maxDecodeDimension = 256)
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
        MusicaBackRow("Todos los compositores", onBack = onBack)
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
