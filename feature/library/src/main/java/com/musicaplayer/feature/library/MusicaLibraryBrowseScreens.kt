package com.musicaplayer.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.feature.components.MusicaTrackArtwork
import com.musicaplayer.feature.components.MusicaTrackRow
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaEmptyState
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.ui.theme.bouncePress
import androidx.compose.ui.semantics.Role

@Composable
fun MusicaLibraryFilterBar(
    selectedSection: String,
    onSelectSection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val chips = listOf(
        "Listas" to "Playlists",
        "Artistas" to "Artistas",
        "Álbumes" to "Álbumes",
        "Pistas" to "Canciones",
        "Carpetas" to "Carpetas",
        "Favoritos" to "Favoritos",
        "Géneros" to "Géneros"
    )
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        chips.forEach { (target, label) ->
            val selected = selectedSection == target
            Box(
                Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(50))
                    .background(if (selected) MusicaColors.accent else MusicaColors.elevated)
                    .clickable(role = Role.Tab) { onSelectSection(target) }
                    .padding(horizontal = 15.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (selected) Color.White else MusicaColors.text,
                    fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
fun MusicaLibraryCategoriesScreen(
    onOpenCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val categories = listOf(
        Triple("Favoritos", "Favoritos", Color(0xFFB83280)),
        Triple("Canciones", "Pistas", Color(0xFF2563EB)),
        Triple("Playlists", "Listas", Color(0xFF7C3AED)),
        Triple("Álbumes", "Álbumes", Color(0xFFDB2777)),
        Triple("Artistas", "Artistas", Color(0xFF0F766E)),
        Triple("Carpetas", "Carpetas", Color(0xFFD97706)),
        Triple("Géneros", "Géneros", Color(0xFF4F46E5)),
        Triple("Duplicados", "Duplicados", Color(0xFFB45309)),
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        gridItems(categories, key = { it.first }) { item ->
            val icon = when (item.first) {
                "Favoritos" -> Icons.Default.Favorite
                "Canciones" -> Icons.Default.MusicNote
                "Álbumes" -> Icons.Default.Album
                "Artistas" -> Icons.Default.Person
                "Géneros" -> Icons.Default.Category
                "Carpetas" -> Icons.Default.FolderOpen
                "Duplicados" -> Icons.Default.ContentCopy
                else -> Icons.Default.LibraryMusic
            }
            MusicaGlassSurface(
                color = MusicaColors.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp)
                    .bouncePress(0.985f).clip(RoundedCornerShape(18.dp))
                    .clickable(role = Role.Button) { onOpenCategory(item.second) }
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(item.third.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = item.third, modifier = Modifier.size(22.dp))
                    }
                    Text(item.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun MusicaAlbumGrid(
    albums: List<Pair<Pair<String, String>, List<LocalMusicTrack>>>,
    onOpenAlbum: (Pair<String, String>) -> Unit,
    modifier: Modifier = Modifier
) {
    if (albums.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Album,
            title = "Todavía no hay álbumes",
            description = "Los álbumes aparecerán cuando las canciones incluyan esa información en sus etiquetas."
        )
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            gridItems(albums, key = { it.first.toString() }) { album ->
                val first = album.second.firstOrNull()
                if (first != null) {
                    Column(
                        Modifier.fillMaxWidth().bouncePress(0.985f)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button) { onOpenAlbum(album.first) }
                    ) {
                        MusicaTrackArtwork(first.uri.toString(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(20.dp), maxDecodeDimension = 512)
                        Text(album.first.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                        Text(album.first.second, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun MusicaArtistList(
    artists: List<Pair<String, List<LocalMusicTrack>>>,
    onOpenArtist: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (artists.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Person,
            title = "Todavía no hay artistas",
            description = "Los artistas aparecerán cuando la biblioteca tenga canciones con sus etiquetas."
        )
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(artists, key = { it.first }) { artist ->
                val first = artist.second.firstOrNull()
                if (first != null) {
                    Row(
                        Modifier.fillMaxWidth().bouncePress(0.985f).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button) { onOpenArtist(artist.first) }.padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MusicaTrackArtwork(first.uri.toString(), Modifier.size(58.dp), RoundedCornerShape(18.dp), maxDecodeDimension = 384)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(artist.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${artist.second.map { it.album }.distinct().size} álbumes · ${artist.second.size} pistas", color = MusicaColors.secondary, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun MusicaGenreList(
    genres: List<Pair<String, List<LocalMusicTrack>>>,
    onOpenGenre: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (genres.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Category,
            title = "Todavía no hay géneros",
            description = "Los géneros aparecerán cuando tus canciones incluyan esa información."
        )
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(genres, key = { it.first }) { genre ->
                MusicaGlassSurface(
                    color = MusicaColors.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().bouncePress(0.985f).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { onOpenGenre(genre.first) }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Category, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(24.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(genre.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${genre.second.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun MusicaFavoritesScreen(
    tracks: List<LocalMusicTrack>,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    modifier: Modifier = Modifier
) {
    if (tracks.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Favorite,
            title = "Tus favoritos aparecerán aquí",
            description = "Toca el corazón de una canción para guardarla.",
            modifier = modifier
        )
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tracks, key = { it.uri.toString() }) { track ->
                MusicaTrackRow(track, isFavorite = true, onFavorite = { onFavorite(track) }) {
                    onPlay(track)
                }
            }
        }
    }
}


@Composable
fun MusicaComposerList(
    composers: List<Pair<String, List<LocalMusicTrack>>>,
    onOpenComposer: (String) -> Unit,
    modifier: Modifier = Modifier,
    gridLayout: Boolean = false
) {
    if (composers.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.Person,
            title = "No hay compositores en tu biblioteca",
            description = "Se mostrarán aquí cuando los archivos incluyan el campo de compositor en sus metadatos.",
            modifier = modifier
        )
    } else {
        if (gridLayout) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                gridItems(composers, key = { it.first }) { composer ->
                    val first = composer.second.firstOrNull()
                    Column(
                        Modifier.fillMaxWidth().bouncePress(0.985f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(role = Role.Button) { onOpenComposer(composer.first) }
                    ) {
                        if (first != null) MusicaTrackArtwork(first.uri.toString(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(18.dp), maxDecodeDimension = 384)
                        Text(composer.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                        Text("${composer.second.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp)
                    }
                }
            }
        } else {
            LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(composers, key = { it.first }) { composer ->
                    val first = composer.second.firstOrNull()
                    Row(
                        Modifier.fillMaxWidth().bouncePress(0.985f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(role = Role.Button) { onOpenComposer(composer.first) }
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (first != null) MusicaTrackArtwork(first.uri.toString(), Modifier.size(54.dp), RoundedCornerShape(16.dp), maxDecodeDimension = 384)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(composer.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${composer.second.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}
