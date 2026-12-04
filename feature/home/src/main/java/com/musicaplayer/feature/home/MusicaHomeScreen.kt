package com.musicaplayer.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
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
import java.util.Calendar

@Composable
fun MusicaHomeScreen(
    tracks: List<LocalMusicTrack>,
    scanning: Boolean,
    scanMessage: String,
    dailyPlaylists: List<DailyPlaylistMix>,
    recentTracks: List<LocalMusicTrack>,
    favoriteUris: Set<String>,
    onChooseFolder: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlayTrack: (LocalMusicTrack, List<LocalMusicTrack>) -> Unit,
    onOpenArtist: (LocalMusicTrack) -> Unit,
    onOpenAlbum: (Pair<String, String>) -> Unit,
    onOpenSection: (String) -> Unit,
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
        val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Buenos días"
            in 12..18 -> "Buenas tardes"
            else -> "Buenas noches"
        }
        val highlights = tracks.take(15)
        val favoriteTracks = tracks.filter { it.uri.toString() in favoriteUris }
        val albumGroups = tracks.asSequence()
            .filter { it.album.isNotBlank() }
            .groupBy { it.album to (it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist) }
            .entries.sortedBy { it.key.first.lowercase() }
        val quickAlbums = albumGroups.map { it.key }
        val artistGroups = tracks.asSequence()
            .mapNotNull { track ->
                (track.albumArtist?.takeIf(String::isNotBlank) ?: track.artist.takeIf(String::isNotBlank))
                    ?.let { artist -> artist to track }
            }
            .groupBy({ it.first }, { it.second })
            .entries.sortedBy { it.key.lowercase() }
        var selectedHomeFilter by remember { mutableStateOf("Todo") }
        val homeFilters = listOf("Todo", "Mixes diarios", "Recientes")
        val shortcuts = listOf("Favoritos", "Mixes diarios", "Recientes", "Álbumes", "Artistas", "Canciones")
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)) {
                    Text(greeting.uppercase(), color = MusicaColors.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Text("Tu música,\na tu manera.", color = MusicaColors.text, fontSize = 30.sp, lineHeight = 35.sp, letterSpacing = (-0.8).sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    Text("${tracks.size} canciones en tu biblioteca", color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        homeFilters.forEach { filter ->
                            val selected = selectedHomeFilter == filter
                            Box(Modifier.clip(RoundedCornerShape(50))
                                .background(if (selected) MusicaColors.accent else MusicaColors.elevated)
                                .clickable(role = Role.Tab) { selectedHomeFilter = filter }
                                .padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Text(filter, color = if (selected) Color.White else MusicaColors.text,
                                    fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                    Text("Acceso rápido", color = MusicaColors.text, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 9.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        shortcuts.chunked(3).forEach { rowItems ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowItems.forEach { shortcut ->
                                    val tint = when (shortcut) {
                                        "Favoritos" -> Color(0xFFBE185D)
                                        "Mixes diarios" -> Color(0xFF6D28D9)
                                        "Recientes" -> Color(0xFF0369A1)
                                        "Álbumes" -> Color(0xFFB45309)
                                        "Artistas" -> Color(0xFF0F766E)
                                        else -> Color(0xFF4338CA)
                                    }
                                    val subtitle = when (shortcut) {
                                        "Favoritos" -> "${favoriteTracks.size} canciones"
                                        "Mixes diarios" -> "Selecciones locales"
                                        "Recientes" -> "${recentTracks.size} escuchadas"
                                        "Álbumes" -> "${quickAlbums.size} álbumes"
                                        "Artistas" -> "Tu colección"
                                        else -> "${tracks.size} canciones"
                                    }
                                    Column(Modifier.weight(1f).height(76.dp).clip(RoundedCornerShape(13.dp))
                                        .background(tint.copy(alpha = 0.22f))
                                        .clickable(role = Role.Button) {
                                            when (shortcut) {
                                                "Favoritos" -> onOpenSection("Favoritos")
                                                "Mixes diarios" -> selectedHomeFilter = "Mixes diarios"
                                                "Recientes" -> selectedHomeFilter = "Recientes"
                                                "Álbumes" -> onOpenSection("Álbumes")
                                                "Artistas" -> onOpenSection("Artistas")
                                                else -> onOpenSection("Pistas")
                                            }
                                        }.padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                        Text(shortcut, color = MusicaColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(subtitle, color = MusicaColors.secondary, fontSize = 10.sp,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            if (recentTracks.isNotEmpty() && selectedHomeFilter in listOf("Todo", "Recientes")) {
                item {
                    Text("Recientes", color = MusicaColors.text, fontSize = 19.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                }
                items(recentTracks.take(5), key = { "recent-${it.uri}" }) { track ->
                    MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = { onFavorite(track) }, onArtistClick = { onOpenArtist(track) }) {
                        onPlayTrack(track, recentTracks)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recomendadas", color = MusicaColors.text, fontSize = 19.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text("PARA TI", color = MusicaColors.accent, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (selectedHomeFilter == "Todo" || selectedHomeFilter == "Mixes diarios") {
            if (dailyPlaylists.isEmpty()) {
                item {
                    MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (scanning) {
                                CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(22.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    if (scanning) "Preparando tus selecciones diarias…" else "Aún no hay mixes disponibles",
                                    color = MusicaColors.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (scanning) "Estamos organizando tu música local." else "Añade más canciones o completa sus etiquetas para crear selecciones con tu biblioteca.",
                                    color = MusicaColors.secondary,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
            dailyPlaylists.firstOrNull()?.let { featured ->
                item(key = featured.key) {
                    val first = featured.tracks.firstOrNull()
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .background(Brush.linearGradient(listOf(MusicaColors.accentSurface, MusicaColors.surface)))
                            .bouncePress(0.985f)
                            .clickable(role = Role.Button, onClickLabel = "Reproducir ${featured.title}") { onPlayPlaylist(featured.tracks) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (first != null) {
                            MusicaTrackArtwork(first.uri.toString(), Modifier.size(100.dp), RoundedCornerShape(16.dp), maxDecodeDimension = 384)
                        } else {
                            Box(Modifier.size(100.dp).clip(RoundedCornerShape(16.dp)).background(MusicaColors.elevated), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent)
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text("SELECCIÓN DESTACADA", color = MusicaColors.accent, fontSize = 9.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
                            Text(featured.title, color = MusicaColors.text, fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp))
                            Text(featured.subtitle, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            Text("${featured.tracks.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                                Text("Escuchar", color = MusicaColors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            if (dailyPlaylists.size > 1) {
                item { Text("Mixes personales", color = MusicaColors.text, fontSize = 18.sp, letterSpacing = (-0.3).sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)) }
            }
            if (dailyPlaylists.size > 1) item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(dailyPlaylists.drop(1), key = { it.key }) { mix ->
                val first = mix.tracks.firstOrNull()
                MusicaGlassSurface(
                    color = MusicaColors.surface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.width(260.dp).bouncePress(0.985f).clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClickLabel = "Reproducir ${mix.title}") { onPlayPlaylist(mix.tracks) }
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
                            Text(mix.subtitle, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                            Text("${mix.tracks.size} canciones", color = MusicaColors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 5.dp))
                        }
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(26.dp))
                    }
                    }
                }
            }
            }
            }
            if (selectedHomeFilter == "Todo" && albumGroups.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tus álbumes", color = MusicaColors.text, fontSize = 18.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("VER TODO", color = MusicaColors.accent, fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(role = Role.Button) { onOpenSection("Álbumes") }
                                .padding(8.dp))
                    }
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(albumGroups.take(12), key = { it.value.first().uri.toString() }) { album ->
                            val first = album.value.first()
                            Column(
                                Modifier.width(144.dp).clip(RoundedCornerShape(14.dp))
                                    .clickable(role = Role.Button) { onOpenAlbum(album.key) }
                            ) {
                                MusicaTrackArtwork(first.uri.toString(), Modifier.size(144.dp),
                                    RoundedCornerShape(12.dp), maxDecodeDimension = 384)
                                Text(album.key.first, color = MusicaColors.text, fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                                Text(album.key.second, color = MusicaColors.secondary, fontSize = 11.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
            if (selectedHomeFilter == "Todo" && artistGroups.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Artistas que escuchas", color = MusicaColors.text, fontSize = 18.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("VER TODO", color = MusicaColors.accent, fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable(role = Role.Button) { onOpenSection("Artistas") }
                                .padding(8.dp))
                    }
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(artistGroups.take(12), key = { it.key }) { artist ->
                            val first = artist.value.first()
                            Column(
                                Modifier.width(112.dp).clip(RoundedCornerShape(14.dp))
                                    .clickable(role = Role.Button) { onOpenArtist(first) },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                MusicaTrackArtwork(first.uri.toString(), Modifier.size(104.dp),
                                    RoundedCornerShape(52.dp), maxDecodeDimension = 320)
                                Text(artist.key, color = MusicaColors.text, fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(top = 7.dp))
                            }
                        }
                    }
                }
            }
            if (selectedHomeFilter == "Todo") {
            item {
                Text(
                    "Tu biblioteca",
                    color = MusicaColors.text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                )
            }
            items(highlights, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(
                    track,
                    isFavorite = track.uri.toString() in favoriteUris,
                    onFavorite = { onFavorite(track) },
                    onArtistClick = { onOpenArtist(track) }
                ) {
                    onPlayTrack(track, highlights)
                }
            }
            }
            item { Box(Modifier.height(16.dp)) }
        }
    }
}
