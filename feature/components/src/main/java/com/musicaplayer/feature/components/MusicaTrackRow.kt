package com.musicaplayer.feature.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.MusicaColors
import com.musicaplayer.ui.theme.bouncePress

@Composable
fun MusicaTrackRow(
    track: LocalMusicTrack,
    isFavorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    onArtistClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .animateContentSize()
            .bouncePress(0.985f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = "Reproducir ${track.title}", onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MusicaTrackArtwork(
            track.uri.toString(),
            Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)),
            shape = RoundedCornerShape(14.dp),
            maxDecodeDimension = 384
        )
        Column(
            Modifier.weight(1f).padding(start = 12.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                track.title,
                color = MusicaColors.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val artistName = track.albumArtist?.takeIf { it.isNotBlank() }
                    ?: track.artist.takeIf { it.isNotBlank() }
                if (artistName != null) {
                    Text(
                        artistName,
                        modifier = Modifier.weight(1f, fill = false).let { base ->
                            if (onArtistClick != null) {
                                base.clip(RoundedCornerShape(4.dp))
                                    .clickable(role = Role.Button, onClickLabel = "Abrir artista ${artistName}", onClick = onArtistClick)
                            } else base
                        },
                        color = MusicaColors.secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text("Artista desconocido", color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                }
                if (track.album.isNotBlank()) {
                    Text(" · ${track.album}", color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
            }
        }
        if (onFavorite != null) {
            IconButton(onClick = onFavorite, modifier = Modifier.size(48.dp)) {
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
