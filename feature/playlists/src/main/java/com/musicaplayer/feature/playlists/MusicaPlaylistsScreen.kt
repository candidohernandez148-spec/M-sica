package com.musicaplayer.feature.playlists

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.LibraryCollectionsRepository
import com.musicaplayer.PlaylistEntity
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.feature.components.MusicaTrackArtwork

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

    fun refreshPlaylists() {
        scope.launch { playlists = collections.playlists() }
    }
    fun refreshPlaylistTracks(playlist: PlaylistEntity) {
        scope.launch { playlistUris = collections.playlistTrackUris(playlist.id) }
    }

    LaunchedEffect(collections) { refreshPlaylists() }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (selectedPlaylist != null) {
                IconButton(onClick = { selectedPlaylist = null; playlistUris = emptyList() }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = MusicaColors.accent)
                }
            }
            Text(
                selectedPlaylist?.name ?: "Tus listas",
                color = MusicaColors.text,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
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
            if (playlists.isEmpty()) {
                Text("Crea una lista para organizar tu música local.", color = MusicaColors.secondary, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        MusicaGlassSurface(
                            color = MusicaColors.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedPlaylist = playlist
                                refreshPlaylistTracks(playlist)
                            }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(playlist.name, color = MusicaColors.text, fontWeight = FontWeight.SemiBold)
                                    Text("Lista local", color = MusicaColors.secondary, fontSize = 12.sp)
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        collections.deletePlaylist(playlist.id)
                                        refreshPlaylists()
                                    }
                                }) { Icon(Icons.Default.Delete, contentDescription = "Eliminar lista", tint = MusicaColors.secondary) }
                            }
                        }
                    }
                }
            }
        } else {
            val playlistTracks = playlistUris.mapNotNull { uri -> tracks.firstOrNull { it.uri.toString() == uri } }
            if (playlistTracks.isEmpty()) {
                Text("Esta lista está vacía. Añade canciones de tu biblioteca.", color = MusicaColors.secondary, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(playlistTracks, key = { it.uri.toString() }) { track ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicaTrackArtwork(track.uri.toString(), Modifier.size(48.dp))
                            Column(Modifier.weight(1f).clickable { onPlay(track, playlistTracks) }) {
                                Text(track.title, color = MusicaColors.text, fontWeight = FontWeight.Medium, maxLines = 1)
                                Text(track.artist, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1)
                            }
                            IconButton(onClick = { onPlay(track, playlistTracks) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir", tint = MusicaColors.accent)
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    collections.removeTrack(selectedPlaylist!!.id, track.uri.toString())
                                    refreshPlaylistTracks(selectedPlaylist!!)
                                }
                            }) { Icon(Icons.Default.Delete, contentDescription = "Quitar de la lista", tint = MusicaColors.secondary) }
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
                TextButton(onClick = {
                    scope.launch {
                        if (playlistName.isNotBlank()) collections.createPlaylist(playlistName)
                        showCreate = false
                        refreshPlaylists()
                    }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancelar") } }
        )
    }

    if (showAddTracks && selectedPlaylist != null) {
        AlertDialog(
            onDismissRequest = { showAddTracks = false },
            containerColor = MusicaColors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            title = { Text("Añadir canciones") },
            text = {
                LazyColumn {
                    items(tracks, key = { it.uri.toString() }) { track ->
                        val alreadyAdded = track.uri.toString() in playlistUris
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (!alreadyAdded) {
                                    scope.launch {
                                        collections.addTrack(selectedPlaylist!!.id, track.uri.toString())
                                        refreshPlaylistTracks(selectedPlaylist!!)
                                    }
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
