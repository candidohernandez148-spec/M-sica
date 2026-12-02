package com.musicaplayer.feature.folders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaEmptyState
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.feature.components.MusicaTrackRow
import com.musicaplayer.ui.theme.bouncePress

@Composable
fun MusicaFoldersScreen(
    folders: List<Pair<String, List<LocalMusicTrack>>>,
    selectedFolder: String?,
    folderTracks: List<LocalMusicTrack>,
    favoriteUris: Set<String>,
    onOpenFolder: (String) -> Unit,
    onBack: () -> Unit,
    onFavorite: (LocalMusicTrack) -> Unit,
    onPlay: (LocalMusicTrack) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedFolder != null) {
        Column(modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                Text("Todas las carpetas", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(folderTracks, key = { it.uri.toString() }) { track ->
                    MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = { onFavorite(track) }) { onPlay(track) }
                }
            }
        }
    } else if (folders.isEmpty()) {
        MusicaEmptyState(
            icon = Icons.Default.FolderOpen,
            title = "No hay carpetas para mostrar",
            description = "Elige una carpeta de música en Ajustes para añadir canciones.",
            modifier = modifier
        )
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(folders, key = { it.first }) { folder ->
                MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().bouncePress(0.985f).clickable { onOpenFolder(folder.first) }) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(MusicaColors.accentSurface), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(24.dp))
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(folder.first.ifBlank { "Carpeta raíz" }, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${folder.second.size} pistas", color = MusicaColors.secondary, fontSize = 12.sp)
                        }
                        IconButton(onClick = { onDelete(folder.first) }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar carpeta de la aplicación", tint = MusicaColors.secondary, modifier = Modifier.size(20.dp))
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}