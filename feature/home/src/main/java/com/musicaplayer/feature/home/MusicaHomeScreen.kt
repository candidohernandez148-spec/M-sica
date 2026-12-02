package com.musicaplayer.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.feature.components.MusicaTrackArtwork
import com.musicaplayer.feature.components.MusicaTrackRow
import com.musicaplayer.ui.theme.bouncePress

@Composable
fun MusicaHomeScreen(
    tracks: List<LocalMusicTrack>,
    scanning: Boolean,
    scanMessage: String,
    dailyPlaylists: List<DailyPlaylistMix>,
    favoriteUris: Set<String>,
    onChooseFolder: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlayTrack: (LocalMusicTrack, List<LocalMusicTrack>) -> Unit,
    onPlayPlaylist: (List<LocalMusicTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tracks.isEmpty()) {
        MusicaGlassSurface(
            color = MusicaColors.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.fillMaxSize().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (scanning) {
                    CircularProgressIndicator(color = MusicaColors.accent)
                } else {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(48.dp))
                }
                Text(
                    if (scanning) "Preparando tu biblioteca" else "Tu música empieza aquí",
                    color = MusicaColors.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 14.dp)
                )
                Text(scanMessage, color = MusicaColors.secondary, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                if (!scanning) {
                    Button(onClick = onChooseFolder, modifier = Modifier.padding(top = 14.dp)) {
                        Text("Elegir carpeta")
                    }
                }
            }
        }
    } else {
        val highlights = tracks.take(15)
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)) {
                    Text("Tu música, para cada momento", color = MusicaColors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Selecciones de tu biblioteca que se renuevan cada día", color = MusicaColors.secondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 5.dp))
                }
            }
            if (dailyPlaylists.isEmpty()) {
                item {
                    MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp)
                            Text("Preparando tus selecciones diarias…", color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
            items(dailyPlaylists, key = { it.key }) { mix ->
                val first = mix.tracks.firstOrNull()
                MusicaGlassSurface(
                    color = MusicaColors.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().bouncePress(0.985f).clickable { onPlayPlaylist(mix.tracks) }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (first != null) {
                            MusicaTrackArtwork(first.uri.toString(), Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)))
                        } else {
                            Box(Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)).background(MusicaColors.elevated), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent)
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 13.dp, end = 8.dp)) {
                            Text(mix.title, color = MusicaColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(mix.subtitle, color = MusicaColors.secondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                            Text("${mix.tracks.size} canciones", color = MusicaColors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 5.dp))
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(26.dp))
                    }
                }
            }
            item {
                Text(
                    "Escucha rápida",
                    color = MusicaColors.text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(highlights, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(
                    track,
                    isFavorite = track.uri.toString() in favoriteUris,
                    onFavorite = { onFavorite(track) }
                ) {
                    onPlayTrack(track, highlights)
                }
            }
        }
    }
}
