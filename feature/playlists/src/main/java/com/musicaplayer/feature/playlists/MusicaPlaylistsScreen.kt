package com.musicaplayer.feature.playlists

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.LibraryCollectionsRepository
import com.musicaplayer.PlaylistEntity
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaEmptyState
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.feature.components.MusicaTrackArtwork
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role

@Composable
fun MusicaPlaylistsScreen(
    tracks: List<LocalMusicTrack>,
    collections: LibraryCollectionsRepository,
    onPlay: (LocalMusicTrack, List<LocalMusicTrack>) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var playlists by remember { mutableStateOf<List<PlaylistEntity>>(emptyList()) }
    var selectedPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var playlistUris by remember { mutableStateOf<List<String>>(emptyList()) }
    var showCreate by remember { mutableStateOf(false) }
    var showAddTracks by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var playlistToDelete by remember { mutableStateOf<PlaylistEntity?>(null) }
    var loadingPlaylists by remember { mutableStateOf(true) }
    var loadingTracks by remember { mutableStateOf(false) }

    fun refreshPlaylists() {
        scope.launch {
            playlists = collections.playlists()
            loadingPlaylists = false
        }
    }
    fun refreshPlaylistTracks(playlist: PlaylistEntity) {
        scope.launch {
            val uris = collections.playlistTrackUris(playlist.id)
            if (selectedPlaylist?.id == playlist.id) {
                playlistUris = uris
                loadingTracks = false
            }
        }
    }

    LaunchedEffect(collections) { refreshPlaylists() }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (selectedPlaylist != null) {
                IconButton(onClick = { selectedPlaylist = null; playlistUris = emptyList() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = MusicaColors.accent)
                }
            }
            Text(
                selectedPlaylist?.name ?: "Tus listas",
                color = MusicaColors.text,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selectedPlaylist == null) {
                IconButton(onClick = { playlistName = ""; showCreate = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Crear lista", tint = MusicaColors.accent)
                }
            } else {
                IconButton(onClick = { showAddTracks = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Añadir canciones", tint = MusicaColors.accent)
                }
            }
        }

        if (selectedPlaylist == null) {
            if (loadingPlaylists) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MusicaColors.accent)
                }
            } else if (playlists.isEmpty()) {
                MusicaEmptyState(
                    icon = Icons.Default.LibraryMusic,
                    title = "Crea tu primera lista",
                    description = "Reúne tus canciones favoritas y escúchalas cuando quieras.",
                    modifier = Modifier.weight(1f),
                    action = {
                        Button(onClick = { playlistName = ""; showCreate = true }) { Text("Crear lista") }
                    }
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        MusicaGlassSurface(
                            color = MusicaColors.surface,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(role = Role.Button) {
                                selectedPlaylist = playlist
                                playlistUris = emptyList()
                                loadingTracks = true
                                refreshPlaylistTracks(playlist)
                            }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(MusicaColors.accentSurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent)
                                }
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(playlist.name, color = MusicaColors.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("Lista local", color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
                                }
                                IconButton(onClick = { playlistToDelete = playlist }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar lista ${playlist.name}", tint = MusicaColors.secondary)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val playlistTracks = remember(playlistUris, tracks) {
                val byUri = tracks.associateBy { it.uri.toString() }
                playlistUris.mapNotNull { uri -> byUri[uri] }
            }
            if (loadingTracks) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MusicaColors.accent)
                }
            } else if (playlistTracks.isEmpty()) {
                MusicaEmptyState(
                    icon = Icons.Default.LibraryMusic,
                    title = "Esta lista está vacía",
                    description = "Añade canciones de tu biblioteca para empezar a escuchar.",
                    modifier = Modifier.weight(1f),
                    action = { Button(onClick = { showAddTracks = true }) { Text("Añadir canciones") } }
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(playlistTracks, key = { it.uri.toString() }) { track ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicaTrackArtwork(track.uri.toString(), Modifier.size(48.dp))
                            Column(Modifier.weight(1f).clickable { onPlay(track, playlistTracks) }.padding(start = 12.dp)) {
                                Text(track.title, color = MusicaColors.text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onPlay(track, playlistTracks) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir", tint = MusicaColors.accent)
                            }
                            IconButton(onClick = {
                                val playlist = selectedPlaylist
                                if (playlist != null) scope.launch {
                                    collections.removeTrack(playlist.id, track.uri.toString())
                                    if (selectedPlaylist?.id == playlist.id) refreshPlaylistTracks(playlist)
                                }
                            }) { Icon(Icons.Default.Close, contentDescription = "Quitar de la lista", tint = MusicaColors.secondary) }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = MusicaColors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            title = { Text("Nueva lista") },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    singleLine = true,
                    label = { Text("Nombre") }
                )
            },
            confirmButton = {
                TextButton(enabled = playlistName.isNotBlank(), onClick = {
                    scope.launch {
                        collections.createPlaylist(playlistName.trim())
                        showCreate = false
                        refreshPlaylists()
                    }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } }
        )
    }

    playlistToDelete?.let { playlist ->
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            containerColor = MusicaColors.surface,
            title = { Text("¿Eliminar lista?") },
            text = { Text("Se eliminará «${playlist.name}» de Música. Tus archivos no se borrarán.") },
            confirmButton = {
                TextButton(onClick = {
                    playlistToDelete = null
                    scope.launch {
                        collections.deletePlaylist(playlist.id)
                        refreshPlaylists()
                    }
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { playlistToDelete = null }) { Text("Cancelar") } }
        )
    }

    if (showAddTracks && selectedPlaylist != null) {
        val playlist = selectedPlaylist!!
        AlertDialog(
            onDismissRequest = { showAddTracks = false },
            containerColor = MusicaColors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            title = { Text("Añadir canciones") },
            text = {
                val addedUris = remember(playlistUris) { playlistUris.toHashSet() }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(tracks, key = { it.uri.toString() }) { track ->
                        val alreadyAdded = track.uri.toString() in addedUris
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !alreadyAdded) {
                                scope.launch {
                                    collections.addTrack(playlist.id, track.uri.toString())
                                    if (selectedPlaylist?.id == playlist.id) refreshPlaylistTracks(playlist)
                                }
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(track.title, color = MusicaColors.text, maxLines = 1)
                                Text(track.artist, color = MusicaColors.secondary, fontSize = 12.sp)
                            }
                            Text(if (alreadyAdded) "Añadida" else "Añadir", color = MusicaColors.accent, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddTracks = false }) { Text("Cerrar") } }
        )
    }
}
