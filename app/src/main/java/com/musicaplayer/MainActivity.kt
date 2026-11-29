package com.musicaplayer

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var connectedController by mutableStateOf<MediaController?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(11, 13, 14)
        window.navigationBarColor = android.graphics.Color.rgb(11, 13, 14)
        val token = SessionToken(this, ComponentName(this, MornyePlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({
                runCatching { future.get() }.onSuccess { connectedController = it }
            }, mainExecutor)
        }
        setContent {
            MaterialTheme(
                colorScheme = androidx.compose.material3.darkColorScheme(
                    primary = MornyeColors.accent,
                    onPrimary = MornyeColors.background,
                    background = MornyeColors.background,
                    surface = MornyeColors.surface,
                    surfaceVariant = MornyeColors.elevated,
                    onSurface = MornyeColors.text,
                    onSurfaceVariant = MornyeColors.secondary
                )
            ) {
                val player = connectedController
                if (player == null) {
                    Box(Modifier.fillMaxSize().background(MornyeColors.background), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MornyeColors.accent)
                    }
                } else {
                    MornyeMusicApp(player)
                }
            }
        }
    }

    override fun onDestroy() {
        controllerFuture?.let(MediaController::releaseFuture)
        connectedController = null
        super.onDestroy()
    }
}

@Composable
private fun MornyeMusicApp(player: MediaController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val library = remember(context) { LocalMusicLibrary(context) }
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<LocalMusicTrack>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf("Selecciona una carpeta de música para comenzar") }
    var showPlayer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var currentTitle by remember { mutableStateOf(player.mediaMetadata.title?.toString() ?: "Nada reproduciéndose") }
    var currentArtist by remember { mutableStateOf(player.mediaMetadata.artist?.toString() ?: "Tu música local") }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(0f) }

    fun scan(uri: Uri) {
        scope.launch {
            scanning = true
            scanMessage = "Leyendo tu biblioteca…"
            val found = library.scan(uri)
            tracks = found
            scanning = false
            scanMessage = if (found.isEmpty()) "No se encontraron archivos compatibles en esta carpeta" else "${found.size} pistas en tu biblioteca"
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            library.rememberTree(uri)
            scan(uri)
        }
    }

    LaunchedEffect(Unit) {
        library.savedTreeUri()?.let(::scan)
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentTitle = mediaItem?.mediaMetadata?.title?.toString() ?: "Nada reproduciéndose"
                currentArtist = mediaItem?.mediaMetadata?.artist?.toString() ?: "Tu música local"
                position = 0f
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, isPlaying, showPlayer) {
        while (true) {
            if (player.isPlaying) position = player.currentPosition.coerceAtLeast(0).toFloat()
            duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            delay(500)
        }
    }

    if (showPlayer) {
        MornyeNowPlaying(
            player = player,
            title = currentTitle,
            artist = currentArtist,
            position = position,
            duration = duration,
            showQueue = showQueue,
            onQueue = { showQueue = !showQueue },
            onBack = { showPlayer = false }
        )
        return
    }

    Column(
        Modifier.fillMaxSize().background(MornyeColors.background).padding(horizontal = 20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Mornye", color = MornyeColors.text, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                Text("Tu música, en tu dispositivo", color = MornyeColors.secondary, fontSize = 13.sp)
            }
            IconButton(onClick = { folderPicker.launch(library.savedTreeUri()) }) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Seleccionar carpeta", tint = MornyeColors.accent)
            }
        }
        MornyeSectionHeader("Biblioteca", action = if (tracks.isNotEmpty()) "${tracks.size} pistas" else null)
        if (scanning) {
            Surface(color = MornyeColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = MornyeColors.accent, strokeWidth = 2.dp)
                    Text(scanMessage, color = MornyeColors.secondary, modifier = Modifier.padding(start = 14.dp))
                }
            }
        } else if (tracks.isEmpty()) {
            Surface(color = MornyeColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Tu biblioteca empieza aquí", color = MornyeColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(scanMessage, color = MornyeColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Surface(color = MornyeColors.elevated, shape = RoundedCornerShape(50), modifier = Modifier.padding(top = 18.dp).clickable { folderPicker.launch(null) }) {
                        Text("Elegir carpeta", color = MornyeColors.accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                }
            }
        } else {
            Text(scanMessage, color = MornyeColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(tracks, key = { it.uri.toString() }) { track ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val index = tracks.indexOf(track)
                                player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                                player.prepare()
                                player.play()
                            }.padding(horizontal = 8.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(9.dp)).background(MornyeColors.elevated), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.secondary)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(track.title, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${track.artist} · ${track.album}", color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(track.uri.lastPathSegment?.substringAfterLast('.', "")?.uppercase() ?: "AUDIO", color = MornyeColors.secondary, fontSize = 10.sp)
                    }
                }
            }
        }
        if (player.mediaItemCount > 0) {
            Surface(
                color = MornyeColors.elevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp).clickable { showPlayer = true }
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(9.dp)).background(MornyeColors.surface), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(currentTitle, color = MornyeColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(currentArtist, color = MornyeColors.secondary, fontSize = 11.sp, maxLines = 1)
                    }
                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Reproducir o pausar", tint = MornyeColors.text)
                    }
                    IconButton(onClick = { player.seekToNextMediaItem() }) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", tint = MornyeColors.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun MornyeNowPlaying(
    player: MediaController,
    title: String,
    artist: String,
    position: Float,
    duration: Float,
    showQueue: Boolean,
    onQueue: () -> Unit,
    onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(MornyeColors.background).padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = MornyeColors.text) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("REPRODUCIENDO", color = MornyeColors.secondary, fontSize = 10.sp, letterSpacing = 2.sp)
                Text("Biblioteca local", color = MornyeColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            IconButton(onClick = onQueue) { Icon(Icons.Default.QueueMusic, contentDescription = "Cola", tint = MornyeColors.text) }
        }
        if (showQueue) {
            MornyeSectionHeader("A continuación")
            LazyColumn(Modifier.weight(1f)) {
                items((0 until player.mediaItemCount).toList()) { index ->
                    val item = player.getMediaItemAt(index)
                    Row(Modifier.fillMaxWidth().clickable { player.seekTo(index, 0L); player.play() }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.mediaMetadata.title?.toString() ?: "Pista", color = if (index == player.currentMediaItemIndex) MornyeColors.accent else MornyeColors.text, fontSize = 14.sp)
                            Text(item.mediaMetadata.artist?.toString() ?: "", color = MornyeColors.secondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(300.dp).clip(RoundedCornerShape(24.dp)).background(MornyeColors.elevated), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.secondary, modifier = Modifier.size(92.dp))
            }
            Spacer(Modifier.height(30.dp))
            Text(title, color = MornyeColors.text, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = MornyeColors.secondary, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(22.dp))
            Slider(
                value = if (duration > 0) position.coerceIn(0f, duration) else 0f,
                onValueChange = { player.seekTo(it.toLong()) },
                valueRange = 0f..(duration.coerceAtLeast(1f)),
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = MornyeColors.text,
                    activeTrackColor = MornyeColors.text,
                    inactiveTrackColor = MornyeColors.divider
                )
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(position), color = MornyeColors.secondary, fontSize = 11.sp)
                Text("-${formatTime((duration - position).coerceAtLeast(0f))}", color = MornyeColors.secondary, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.seekToPreviousMediaItem() }, modifier = Modifier.size(54.dp)) { Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = MornyeColors.text, modifier = Modifier.size(34.dp)) }
                Surface(color = MornyeColors.text, shape = RoundedCornerShape(50), modifier = Modifier.size(68.dp).clickable { if (player.isPlaying) player.pause() else player.play() }) {
                    Box(contentAlignment = Alignment.Center) { Icon(if (player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Reproducir o pausar", tint = MornyeColors.background, modifier = Modifier.size(36.dp)) }
                }
                IconButton(onClick = { player.seekToNextMediaItem() }, modifier = Modifier.size(54.dp)) { Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", tint = MornyeColors.text, modifier = Modifier.size(34.dp)) }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

private fun formatTime(milliseconds: Float): String {
    val total = (milliseconds / 1000).toInt().coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
