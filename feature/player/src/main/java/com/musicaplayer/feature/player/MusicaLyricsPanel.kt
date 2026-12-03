package com.musicaplayer.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalLyricsParser
import com.musicaplayer.MusicaColors
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.PaddingValues

@Composable
fun MusicaLyricsPanel(lyrics: String?, positionMs: Long, lyricsOffsetMs: Long, modifier: Modifier = Modifier) {
    val lines = remember(lyrics) { LocalLyricsParser.parse(lyrics) }
    val listState = rememberLazyListState()
    val activeIndex = remember(lines, positionMs, lyricsOffsetMs) {
        LocalLyricsParser.activeLineIndex(lines, positionMs, lyricsOffsetMs)
    }
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
    }
    if (lines.isEmpty()) {
        Column(modifier.fillMaxWidth().padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Esta canción no tiene letras incrustadas", color = MusicaColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text("Se muestran las letras incrustadas en los metadatos de la canción. No se buscan archivos externos.", color = MusicaColors.secondary, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        }
    } else {
        LazyColumn(state = listState, modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 24.dp)) {
            itemsIndexed(lines) { index, line ->
                Text(
                    line.text,
                    color = if (index == activeIndex) MusicaColors.accent else MusicaColors.text.copy(alpha = 0.72f),
                    fontSize = if (index == activeIndex) 19.sp else 16.sp,
                    fontWeight = if (index == activeIndex) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
        }
    }
}
