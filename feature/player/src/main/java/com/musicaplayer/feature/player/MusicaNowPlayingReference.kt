package com.musicaplayer.feature.player

import androidx.activity.compose.BackHandler

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.musicaplayer.feature.components.MusicaArtwork
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.MusicaSectionHeader
import com.musicaplayer.MusicaUiPreferences
import com.musicaplayer.rememberMusicaPlayerBackdrop
import com.musicaplayer.edgeSwipeToBack
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import com.musicaplayer.ui.theme.Motion
import androidx.media3.session.MediaController
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Tune
import java.util.Locale

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MusicaNowPlayingReference(
    player: MediaController,
    hazeState: HazeState,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    title: String,
    artist: String,
    artworkBytes: ByteArray?,
    lyrics: String?,
    lyricsOffsetMs: Int,
    position: Float,
    duration: Float,
    audioFormat: String,
    isFavorite: Boolean,
    isPlaying: Boolean,
    onFavorite: () -> Unit,
    onArtistClick: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    uiPreferences: MusicaUiPreferences,
    showQueue: Boolean,
    showLyrics: Boolean,
    queueVersion: Int,
    onQueue: () -> Unit,
    onLyrics: (Boolean) -> Unit,
    onBack: () -> Unit,
    audioSettings: @Composable (() -> Unit) -> Unit
) {
    var showAudioSettings by remember { mutableStateOf(false) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPosition by remember { mutableFloatStateOf(position) }
    var volume by remember { mutableFloatStateOf(player.volume.coerceIn(0f, 1f)) }
    var shuffleEnabled by remember { mutableStateOf(player.shuffleModeEnabled) }
    var repeatMode by remember { mutableIntStateOf(player.repeatMode) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                shuffleEnabled = shuffleModeEnabled
            }
            override fun onRepeatModeChanged(newRepeatMode: Int) {
                repeatMode = newRepeatMode
            }
            override fun onVolumeChanged(newVolume: Float) {
                volume = newVolume.coerceIn(0f, 1f)
            }
        }
        shuffleEnabled = player.shuffleModeEnabled
        repeatMode = player.repeatMode
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val playerContainerSharedModifier = with(sharedTransitionScope) {
        Modifier.sharedElement(
            sharedContentState = rememberSharedContentState(key = "playerContainer"),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ -> Motion.SpringBounds }
        )
    }
    val coverSharedModifier = with(sharedTransitionScope) {
        Modifier.sharedElement(
            sharedContentState = rememberSharedContentState(key = "cover"),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ -> Motion.SpringBounds }
        )
    }
    val contentAlpha = remember { androidx.compose.animation.core.Animatable(0f) }
    val contentOffset = remember { androidx.compose.animation.core.Animatable(28f) }
    LaunchedEffect(Unit) {
        contentAlpha.animateTo(1f, androidx.compose.animation.core.tween(Motion.DURATION_SLOW, easing = Motion.Emphasized))
        contentOffset.animateTo(0f, Motion.SpringBouncy)
    }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val artworkSize = minOf(screenHeight * 0.36f, screenWidth * 0.82f, (screenWidth - 52.dp).coerceAtLeast(0.dp)).coerceAtMost(320.dp)
    val displayedPosition = if (isSeeking) seekPosition else position
    val handleBack: () -> Unit = {
        when {
            showQueue -> onQueue()
            showLyrics -> onLyrics(false)
            else -> onBack()
        }
    }
    BackHandler(enabled = showQueue || showLyrics) {
        handleBack()
    }


    LaunchedEffect(position) {
        if (!isSeeking) seekPosition = position
    }
    LaunchedEffect(player) {
        volume = player.volume.coerceIn(0f, 1f)
    }

    Column(
        Modifier.fillMaxSize()
            .then(playerContainerSharedModifier)
            .edgeSwipeToBack(showQueue to showLyrics) { handleBack() }
            .clip(RoundedCornerShape(32.dp))
            .hazeEffect(state = hazeState) {
                backgroundColor = MusicaColors.background
                blurRadius = 30.dp
                noiseFactor = 0.05f
            }
            .background(rememberMusicaPlayerBackdrop(artworkBytes))
            .statusBarsPadding()
            .navigationBarsPadding()
            .then(if (showLyrics || showQueue) Modifier else Modifier.verticalScroll(rememberScrollState()))
            .graphicsLayer { alpha = contentAlpha.value; translationY = contentOffset.value }
            .padding(horizontal = 26.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = handleBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = MusicaColors.text)
            }
            Text(
                "REPRODUCIENDO DESDE TU BIBLIOTECA",
                color = MusicaColors.accent,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.size(48.dp))
        }

        AnimatedContent(
            targetState = when {
                showQueue -> 2
                showLyrics -> 1
                else -> 0
            },
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn(tween(240)) + slideInHorizontally(tween(280)) { it / 14 }) togetherWith
                    (fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { -it / 20 })
            },
            label = "Música player pages"
        ) { page ->
            if (page == 0) {
                Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height((screenHeight * 0.035f).coerceIn(16.dp, 32.dp)))
            AnimatedContent(
                targetState = artworkBytes,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(150)) },
                label = "now playing artwork"
            ) { artwork ->
                MusicaArtwork(
                    artwork,
                    Modifier.size(artworkSize)
                        .shadow(24.dp, RoundedCornerShape(26.dp))
                        .then(coverSharedModifier)
                        .pointerInput(uiPreferences.artworkTapAction, uiPreferences.artworkDoubleTapAction) {
                            detectTapGestures(
                                onTap = {
                                    when (uiPreferences.artworkTapAction) {
                                        "pause" -> if (player.isPlaying) player.pause() else player.play()
                                        "favorite" -> onFavorite()
                                    }
                                },
                                onDoubleTap = {
                                    when (uiPreferences.artworkDoubleTapAction) {
                                        "pause" -> if (player.isPlaying) player.pause() else player.play()
                                        "favorite" -> onFavorite()
                                    }
                                }
                            )
                        }
                        .pointerInput(uiPreferences.artworkSwipeAction) {
                            var dragDistance = 0f
                            var handled = false
                            detectHorizontalDragGestures(
                                onDragStart = { dragDistance = 0f; handled = false },
                                onHorizontalDrag = { change, amount ->
                                    dragDistance += amount
                                    if (!handled && abs(dragDistance) > 52.dp.toPx()) {
                                        if (uiPreferences.artworkSwipeAction == "skip") {
                                            if (dragDistance < 0f) onNext() else onPrevious()
                                            handled = true
                                            change.consume()
                                        }
                                    }
                                },
                                onDragEnd = { dragDistance = 0f; handled = false },
                                onDragCancel = { dragDistance = 0f; handled = false }
                            )
                        },
                    RoundedCornerShape(26.dp),
                    maxDecodeDimension = 1600
                )
            }
            Spacer(Modifier.height((screenHeight * 0.04f).coerceIn(22.dp, 36.dp)))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    AnimatedContent(
                        targetState = title,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(130)) },
                        label = "now playing title"
                    ) { displayedTitle ->
                        Text(
                            displayedTitle,
                            color = MusicaColors.text,
                            fontSize = 24.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            softWrap = true,
                            overflow = TextOverflow.Clip
                        )
                    }
                    Text(
                        artist,
                        color = MusicaColors.secondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp).clickable(enabled = artist.isNotBlank()) { onArtistClick() }
                    )
                }
                IconButton(onClick = onFavorite, modifier = Modifier.offset(y = (-7).dp)) {
                    Icon(
                        if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
                        tint = if (isFavorite) MusicaColors.accent else MusicaColors.text,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    Icons.Default.GraphicEq,
                    contentDescription = null,
                    tint = MusicaColors.secondary,
                    modifier = Modifier.size(13.dp)
                )
                MusicaGlassSurface(
                    color = MusicaColors.accentSurface,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.padding(start = 6.dp)
                ) {
                    Text(
                        audioFormat,
                        color = MusicaColors.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Slider(
                value = if (duration > 0f) displayedPosition.coerceIn(0f, duration) else 0f,
                onValueChange = { isSeeking = true; seekPosition = it },
                onValueChangeFinished = { player.seekTo(seekPosition.toLong()); isSeeking = false },
                valueRange = 0f..duration.coerceAtLeast(1f),
                modifier = Modifier.semantics { contentDescription = "Posición de reproducción" },
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = MusicaColors.accent,
                    activeTrackColor = MusicaColors.accent,
                    inactiveTrackColor = MusicaColors.secondary.copy(alpha = 0.28f)
                )
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatNowPlayingTime(displayedPosition), color = MusicaColors.secondary, fontSize = 12.sp)
                Text("-${formatNowPlayingTime((duration - displayedPosition).coerceAtLeast(0f))}", color = MusicaColors.secondary, fontSize = 12.sp)
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiPreferences.nowPlayingShowShuffle) {
                    IconButton(onClick = { player.shuffleModeEnabled = !shuffleEnabled }) {
                        Icon(Icons.Default.Shuffle, contentDescription = if (shuffleEnabled) "Desactivar reproducción aleatoria" else "Activar reproducción aleatoria", tint = if (shuffleEnabled) MusicaColors.accent else MusicaColors.text, modifier = Modifier.size(25.dp))
                    }
                }
                if (uiPreferences.nowPlayingShowPrevious) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(54.dp)) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = MusicaColors.text, modifier = Modifier.size(40.dp))
                    }
                }
                Box(
                    Modifier.size(70.dp).shadow(12.dp, RoundedCornerShape(50)).clip(RoundedCornerShape(50)).background(MusicaColors.accent),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(onClick = { if (isPlaying) player.pause() else player.play() }, modifier = Modifier.fillMaxSize()) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (isPlaying) "Pausar" else "Reproducir", tint = MusicaColors.background, modifier = Modifier.size(38.dp))
                    }
                }
                if (uiPreferences.nowPlayingShowNext) {
                    IconButton(onClick = onNext, modifier = Modifier.size(54.dp)) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", tint = MusicaColors.text, modifier = Modifier.size(40.dp))
                    }
                }
                if (uiPreferences.nowPlayingShowRepeat) {
                    IconButton(onClick = {
                        player.repeatMode = when (repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                    }) {
                        val icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat
                        val repeatDescription = when (repeatMode) {
                            Player.REPEAT_MODE_ALL -> "Repetición de la cola activada"
                            Player.REPEAT_MODE_ONE -> "Repetición de una canción activada"
                            else -> "Repetición desactivada"
                        }
                        Icon(icon, contentDescription = repeatDescription, tint = if (repeatMode == Player.REPEAT_MODE_OFF) MusicaColors.text else MusicaColors.accent, modifier = Modifier.size(24.dp))
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = null, tint = MusicaColors.secondary, modifier = Modifier.size(21.dp))
                Slider(
                    value = volume,
                    onValueChange = { volume = it; player.volume = it },
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp).semantics { contentDescription = "Volumen" },
                    colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = MusicaColors.accent,
                        activeTrackColor = MusicaColors.accent.copy(alpha = 0.78f),
                        inactiveTrackColor = MusicaColors.secondary.copy(alpha = 0.22f)
                    )
                )
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = MusicaColors.secondary, modifier = Modifier.size(21.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiPreferences.nowPlayingShowLyrics) {
                    IconButton(onClick = { onLyrics(true) }) {
                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Letras", tint = if (lyrics.isNullOrBlank()) MusicaColors.secondary else MusicaColors.text, modifier = Modifier.size(27.dp))
                    }
                }
                if (uiPreferences.nowPlayingShowAudio) {
                    IconButton(onClick = { showAudioSettings = true }) {
                        Icon(Icons.Default.Tune, contentDescription = "Audio y salida", tint = MusicaColors.text, modifier = Modifier.size(27.dp))
                    }
                }
                if (uiPreferences.nowPlayingShowQueue) {
                    IconButton(onClick = onQueue) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Cola de reproducción", tint = MusicaColors.text, modifier = Modifier.size(27.dp))
                    }
                }
            }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // La carátula comparte identidad con la del reproductor y se transforma
                    // a este encabezado compacto durante la transición entre páginas.
                    Row(
                        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MusicaArtwork(
                            artworkBytes,
                            Modifier.size(56.dp)
                                .shadow(10.dp, RoundedCornerShape(14.dp))
                                .then(coverSharedModifier),
                            RoundedCornerShape(14.dp),
                            maxDecodeDimension = 320
                        )
                        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
                            Text(
                                if (page == 2) "A continuación" else "Letras",
                                color = MusicaColors.text,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "$title · $artist",
                                color = MusicaColors.secondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            if (page == 2) onQueue()
                            onLyrics(page != 1)
                        }) {
                            Icon(
                                Icons.Default.ChatBubbleOutline,
                                contentDescription = if (page == 1) "Cerrar letras" else "Abrir letras",
                                tint = if (page == 1) MusicaColors.accent else MusicaColors.text
                            )
                        }
                        IconButton(onClick = {
                            onLyrics(false)
                            onQueue()
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = if (page == 2) "Cerrar cola" else "Abrir cola",
                                tint = if (page == 2) MusicaColors.accent else MusicaColors.text
                            )
                        }
                    }

                    if (page == 2) {
                        val queueCount = player.mediaItemCount
                        if (queueCount == 0) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("La cola está vacía", color = MusicaColors.secondary)
                            }
                        } else {
                            val queueListState = rememberLazyListState()
                            LaunchedEffect(queueVersion, player.currentMediaItemIndex, queueCount) {
                                val currentIndex = player.currentMediaItemIndex
                                if (currentIndex in 0 until queueCount) {
                                    queueListState.animateScrollToItem(currentIndex)
                                }
                            }
                            androidx.compose.foundation.lazy.LazyColumn(
                                state = queueListState,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                items(queueCount, key = { it }) { index ->
                                    val item = player.getMediaItemAt(index)
                                    val current = index == player.currentMediaItemIndex
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                            .background(if (current) MusicaColors.elevated else Color.Transparent)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.mediaMetadata.title?.toString() ?: "Pista",
                                                color = if (current) MusicaColors.accent else MusicaColors.text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                item.mediaMetadata.artist?.toString().orEmpty(),
                                                color = MusicaColors.secondary,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { player.seekTo(index, 0L); player.play() }) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir pista", tint = MusicaColors.text)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        MusicaLyricsPanel(
                            lyrics,
                            position.toLong(),
                            lyricsOffsetMs.toLong(),
                            Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
    if (showAudioSettings) audioSettings { showAudioSettings = false }
}

private fun formatNowPlayingTime(milliseconds: Float): String {
    val total = (milliseconds / 1000).toInt().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}
