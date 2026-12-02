package com.musicaplayer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MusicaTrackRow(
    track: LocalMusicTrack,
    isFavorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicaTrackArtwork(
            track.uri.toString(),
            Modifier.size(46.dp).clip(RoundedCornerShape(10.dp))
        )
        Column(
            Modifier.weight(1f).padding(start = 12.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                track.title,
                color = MusicaColors.text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Artista desconocido" },
                color = MusicaColors.secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onFavorite != null) {
            IconButton(onClick = onFavorite, modifier = Modifier.size(36.dp)) {
                Icon(
                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
                    tint = if (isFavorite) MusicaColors.accent else MusicaColors.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun MusicaLyricsPanel(lyrics: String?, positionMs: Long, lyricsOffsetMs: Long, modifier: Modifier = Modifier) {
    val lines = remember(lyrics) { LocalLyricsParser.parse(lyrics) }
    val listState = rememberLazyListState()
    val activeIndex = remember(lines, positionMs, lyricsOffsetMs) {
        LocalLyricsParser.activeLineIndex(lines, positionMs, lyricsOffsetMs)
    }
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) listState.animateScrollToItem(activeIndex)
    }
    if (lines.isEmpty()) {
        Column(modifier.fillMaxWidth().padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Esta canción no tiene letras incrustadas", color = MusicaColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Se muestran las letras incrustadas en los metadatos de la canción. No se buscan archivos externos.", color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
    } else {
        LazyColumn(state = listState, modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(lines) { index, line ->
                Text(
                    line.text,
                    color = if (index == activeIndex) MusicaColors.accent else MusicaColors.text.copy(alpha = 0.72f),
                    fontSize = if (index == activeIndex) 19.sp else 16.sp,
                    fontWeight = if (index == activeIndex) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
        }
    }
}
