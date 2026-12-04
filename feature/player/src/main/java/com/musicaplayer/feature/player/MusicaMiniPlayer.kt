package com.musicaplayer.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.sizeIn
import com.musicaplayer.ui.theme.bouncePress
import com.musicaplayer.feature.components.MusicaArtwork
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.ui.theme.Motion
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MusicaMiniPlayer(
    hazeState: HazeState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    title: String,
    artist: String,
    artworkBytes: ByteArray?,
    position: Float,
    duration: Float,
    isPlaying: Boolean,
    isPreparing: Boolean,
    shuffleEnabled: Boolean,
    showShuffleButton: Boolean = true,
    showPreviousButton: Boolean = false,
    showNextButton: Boolean = true,
    onOpen: () -> Unit,
    onShuffle: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onArtistClick: () -> Unit
) {
    MusicaGlassSurface(
            color = MusicaColors.accentSurface,
            shape = RoundedCornerShape(12.dp),
            hazeState = hazeState,
            modifier = Modifier.fillMaxWidth()
                .animateContentSize()
                .padding(top = 8.dp, bottom = 8.dp)
                .pointerInput(onNext, onPrevious) {
                    var horizontalDrag = 0f
                    var changedTrack = false
                    detectHorizontalDragGestures(
                        onDragStart = { horizontalDrag = 0f; changedTrack = false },
                        onHorizontalDrag = { change, dragAmount ->
                            horizontalDrag += dragAmount
                            if (!changedTrack && abs(horizontalDrag) > 44.dp.toPx()) {
                                if (horizontalDrag < 0f) onNext() else onPrevious()
                                changedTrack = true
                                change.consume()
                            }
                        },
                        onDragEnd = { horizontalDrag = 0f; changedTrack = false },
                        onDragCancel = { horizontalDrag = 0f; changedTrack = false }
                    )
                }
                .pointerInput(onOpen) {
                    var upwardDrag = 0f
                    var opened = false
                    detectVerticalDragGestures(
                        onDragStart = { upwardDrag = 0f; opened = false },
                        onVerticalDrag = { change, dragAmount ->
                            upwardDrag += dragAmount
                            if (!opened && upwardDrag < -40.dp.toPx()) {
                                opened = true
                                onOpen()
                                change.consume()
                            }
                        },
                        onDragEnd = { upwardDrag = 0f; opened = false },
                        onDragCancel = { upwardDrag = 0f; opened = false }
                    )
                }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = "Abrir reproductor: $title, $artist"
                }
                .clickable(onClick = onOpen)
                .then(with(sharedTransitionScope) {
                    Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(key = "playerContainer"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ -> Motion.SpringBounds }
                    )
                })
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 9.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = artworkBytes,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                        label = "mini player artwork"
                    ) { artwork ->
                        MusicaArtwork(
                            artwork,
                            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).then(with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    sharedContentState = rememberSharedContentState(key = "cover"),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ -> Motion.SpringBounds }
                                )
                            })
                        )
                    }
                    Column(
                        Modifier.weight(1f).padding(start = 12.dp, end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        AnimatedContent(
                            targetState = title,
                            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                            label = "mini player title"
                        ) { displayedTitle ->
                            Text(
                                displayedTitle,
                                color = MusicaColors.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            artist,
                            color = MusicaColors.secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable(role = Role.Button, onClick = onArtistClick)
                        )
                    }
                    if (showShuffleButton) {
                        IconButton(onClick = onShuffle, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).bouncePress()) {
                            Icon(
                                Icons.Default.Shuffle,
                                contentDescription = if (shuffleEnabled) "Desactivar reproducción aleatoria" else "Activar reproducción aleatoria",
                                tint = if (shuffleEnabled) MusicaColors.accent else MusicaColors.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onPlayPause,
                        enabled = !isPreparing,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).bouncePress(0.90f).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(MusicaColors.accent)
                    ) {
                        if (isPreparing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MusicaColors.background,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                tint = MusicaColors.background,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                    if (showPreviousButton) {
                        IconButton(onClick = onPrevious, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).bouncePress()) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = MusicaColors.text, modifier = Modifier.size(23.dp))
                        }
                    }
                    if (showNextButton) {
                        IconButton(onClick = onNext, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).bouncePress()) {
                            Icon(
                                Icons.Default.SkipNext,
                                contentDescription = "Siguiente",
                                tint = MusicaColors.text,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }
                val progress = if (duration > 0f) (position / duration).coerceIn(0f, 1f) else 0f
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(2.dp)
                        .clip(RoundedCornerShape(50)).background(MusicaColors.divider)
                ) {
                    Box(
                        Modifier.fillMaxWidth(progress).height(2.dp)
                            .clip(RoundedCornerShape(50)).background(MusicaColors.accent)
                    )
                }
                Spacer(Modifier.height(5.dp))
            }
    }
}
