package com.musicaplayer

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import androidx.media3.common.PlaybackException
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.flow.collect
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
                runCatching { future.get() }.onSuccess { controller ->
                    if (!isFinishing && !isDestroyed) connectedController = controller
                    else runCatching { controller.release() }
                }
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
                } else MornyeMusicApp(player)
            }
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        connectedController = null
        super.onDestroy()
    }
}

@Composable
private fun MornyeMusicApp(player: MediaController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val library = remember(context) { LocalMusicLibrary(context) }
    val scope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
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
    var queueVersion by remember { mutableStateOf(0) }
    var section by remember { mutableStateOf("Pistas") }
    var activeTab by remember { mutableStateOf("Inicio") }
    var query by remember { mutableStateOf("") }
    var selectedAlbum by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var favoriteUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var playbackPreferences by remember { mutableStateOf(PlaybackPreferences()) }
    var editingTrack by remember { mutableStateOf<LocalMusicTrack?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editArtist by remember { mutableStateOf("") }
    var editAlbum by remember { mutableStateOf("") }
    var editGenre by remember { mutableStateOf("") }
    var metadataSaveError by remember { mutableStateOf<String?>(null) }
    var crashReport by remember { mutableStateOf(CrashReporter.read(context)) }
    var showCrashReport by remember { mutableStateOf(crashReport != null) }
    val audioPermission = remember { if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE }
    var hasAudioPermission by remember { mutableStateOf(context.checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED) }

    fun scan(uri: Uri) {
        scope.launch {
            scanning = true
            scanMessage = "Añadiendo y actualizando canciones…"
            try {
                val found = library.scan(uri)
                tracks = found
                scanMessage = if (found.isEmpty()) "No se encontraron archivos compatibles en esta carpeta" else "${found.size} pistas en tu biblioteca"
            } catch (error: Exception) {
                scanMessage = when (error) {
                    is SecurityException -> "Se perdió el permiso de la carpeta. Selecciónala nuevamente."
                    else -> "No se pudo leer esta carpeta. Comprueba el acceso e inténtalo otra vez."
                }
            } finally {
                scanning = false
            }
        }
    }

    fun scanAllAudio() {
        scope.launch {
            scanning = true
            scanMessage = "Buscando canciones nuevas en el dispositivo y la tarjeta SD…"
            try {
                val found = library.scanMediaStore()
                tracks = found
                scanMessage = if (found.isEmpty()) {
                    "No se encontraron FLAC compatibles. Comprueba que la tarjeta SD esté montada y que Android haya indexado la música."
                } else {
                    "${found.size} pistas encontradas en el dispositivo y la tarjeta SD"
                }
            } catch (_: SecurityException) {
                hasAudioPermission = false
                scanMessage = "Falta el permiso para leer música. Concédelo para buscar tus FLAC."
            } catch (_: Exception) {
                scanMessage = "No se pudo explorar la biblioteca. Puedes seleccionar la carpeta de la tarjeta SD manualmente."
            } finally {
                scanning = false
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            scanAllAudio()
        } else {
            scanMessage = "Permiso de música denegado. Puedes concederlo en Ajustes o elegir la carpeta de la tarjeta SD."
            library.savedTreeUri()?.let { savedUri ->
                val persisted = runCatching {
                    context.contentResolver.persistedUriPermissions.any {
                        it.uri == savedUri && it.isReadPermission
                    }
                }.getOrDefault(false)
                if (persisted) scan(savedUri)
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            library.rememberTree(uri)
            scan(uri)
        }
    }

    LaunchedEffect(context) {
        PlaybackSettings.observe(context).collect { playbackPreferences = it }
    }

    LaunchedEffect(Unit) {
        favoriteUris = runCatching { library.collections.favoriteUris().toSet() }
            .getOrDefault(emptySet())

        // Restore the persisted library immediately; opening the app must not
        // trigger a full scan of shared storage on every launch.
        val cached = runCatching { library.cachedTracks() }.getOrDefault(emptyList())
        if (cached.isNotEmpty()) {
            tracks = cached
            scanMessage = "${cached.size} pistas en tu biblioteca"
        } else if (hasAudioPermission) {
            // Build the initial local index only when no library exists yet.
            scanAllAudio()
        } else {
            audioPermissionLauncher.launch(audioPermission)
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            private fun syncCurrentMetadata(mediaItem: MediaItem?) {
                currentTitle = mediaItem?.mediaMetadata?.title?.toString()
                    ?: player.mediaMetadata.title?.toString()
                    ?: "Nada reproduciéndose"
                currentArtist = mediaItem?.mediaMetadata?.artist?.toString()
                    ?: player.mediaMetadata.artist?.toString()
                    ?: "Tu música local"
            }

            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncCurrentMetadata(mediaItem)
                position = 0f
                duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            }
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                syncCurrentMetadata(player.currentMediaItem)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                queueVersion++
                syncCurrentMetadata(player.currentMediaItem)
            }
            override fun onPlayerError(error: PlaybackException) {
                crashReport = CrashReporter.recordPlaybackError(
                    context = context,
                    error = error,
                    trackTitle = player.currentMediaItem?.mediaMetadata?.title?.toString()
                )
                showCrashReport = true
            }
        }
        player.addListener(listener)
        isPlaying = player.isPlaying
        currentTitle = player.mediaMetadata.title?.toString() ?: "Nada reproduciéndose"
        currentArtist = player.mediaMetadata.artist?.toString() ?: "Tu música local"
        duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player) {
        while (true) {
            if (player.isPlaying) position = player.currentPosition.coerceAtLeast(0).toFloat()
            duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            delay(500)
        }
    }

    val currentTrack = tracks.firstOrNull {
        it.uri.toString() == player.currentMediaItem?.localConfiguration?.uri?.toString()
    }
    val currentLyrics = currentTrack?.lyrics
    val currentArtworkBytes = currentTrack?.artworkBytes ?: player.mediaMetadata.artworkData

    if (showPlayer) {
        MornyeNowPlayingReference(
            player = player,
            lyrics = currentLyrics,
            lyricsOffsetMs = playbackPreferences.lyricsOffsetMs,
            title = currentTitle,
            artist = currentArtist,
            artworkBytes = currentArtworkBytes,
            position = position,
            duration = duration,
            audioFormat = currentTrack?.uri?.lastPathSegment
                ?.substringAfterLast('.', "AUDIO")?.uppercase() ?: "AUDIO",
            isFavorite = currentTrack?.uri?.toString()?.let { it in favoriteUris } == true,
            isPlaying = isPlaying,
            onFavorite = {
                currentTrack?.uri?.toString()?.let { uri ->
                    scope.launch {
                        val next = uri !in favoriteUris
                        library.collections.setFavorite(uri, next)
                        favoriteUris = if (next) favoriteUris + uri else favoriteUris - uri
                    }
                }
            },
            showQueue = showQueue,
            queueVersion = queueVersion,
            onQueue = { showQueue = !showQueue },
            onBack = { showPlayer = false }
        )
        return
    }

    val visibleTracks = tracks.filter {
        query.isBlank() || listOfNotNull(it.title, it.artist, it.album, it.genre).any { value -> value.contains(query, ignoreCase = true) }
    }
    val albums = visibleTracks.groupBy { it.album to it.artist }.entries.sortedBy { it.key.first.lowercase() }
    val artists = visibleTracks.groupBy { it.artist }.entries.sortedBy { it.key.lowercase() }
    val folders = visibleTracks.groupBy { it.folderPath }.entries.sortedBy { it.key.lowercase() }
    val duplicateGroups = remember(tracks) {
        DuplicateTrackDetector.findGroups(tracks.map {
            DuplicateCandidate(it.uri.toString(), it.title, it.artist, it.durationMs)
        })
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF111A20), MornyeColors.background, Color(0xFF090B0D)))).padding(horizontal = 20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (activeTab == "Inicio") "Música" else activeTab, color = MornyeColors.text, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                Text(when (activeTab) { "Inicio" -> "Tu colección, a tu manera"; "Biblioteca" -> "Tu música y colecciones"; "Repositorio" -> "Carpetas del dispositivo y SD"; else -> "Busca en tu colección local" }, color = MornyeColors.secondary, fontSize = 13.sp)
            }
            IconButton(onClick = { showCrashReport = true }) {
                Icon(Icons.Default.BugReport, contentDescription = "Reporte de fallos", tint = if (crashReport != null) MaterialTheme.colorScheme.error else MornyeColors.secondary)
            }
            IconButton(onClick = { folderPicker.launch(library.savedTreeUri()) }) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Agregar música desde una carpeta", tint = MornyeColors.accent)
            }
        }
        if (tracks.isNotEmpty() && activeTab == "Buscar") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                singleLine = true,
                placeholder = { Text("Buscar en tu música") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = RoundedCornerShape(18.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MornyeColors.text,
                    unfocusedTextColor = MornyeColors.text,
                    focusedContainerColor = MornyeColors.surface,
                    unfocusedContainerColor = MornyeColors.surface,
                    focusedBorderColor = MornyeColors.accent,
                    unfocusedBorderColor = MornyeColors.divider,
                    focusedLeadingIconColor = MornyeColors.accent,
                    unfocusedLeadingIconColor = MornyeColors.secondary,
                    cursorColor = MornyeColors.accent
                )
            )
        }
        if (activeTab == "Inicio" && selectedAlbum == null && selectedFolder == null) {
            if (tracks.isEmpty()) {
                MornyeGlassSurface(color = MornyeColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (scanning) CircularProgressIndicator(color = MornyeColors.accent)
                        else Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(48.dp))
                        Text(if (scanning) "Preparando tu biblioteca" else "Tu música empieza aquí", color = MornyeColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                        Text(scanMessage, color = MornyeColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                        if (!scanning) MornyeGlassSurface(color = MornyeColors.elevated, shape = RoundedCornerShape(50), modifier = Modifier.padding(top = 18.dp).clickable { folderPicker.launch(library.savedTreeUri()) }) {
                            Text("Elegir carpeta de música", color = MornyeColors.accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    item {
                        MornyeGlassSurface(color = MornyeColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { activeTab = "Buscar"; searchFocusRequester.requestFocus(); keyboardController?.show() }) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = MornyeColors.secondary)
                                Text("¿Qué quieres escuchar?", color = MornyeColors.secondary, modifier = Modifier.padding(start = 12.dp), fontSize = 14.sp)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("Canciones" to "Pistas", "Álbumes" to "Álbumes", "Artistas" to "Artistas", "Listas" to "Listas").forEach { item ->
                                MornyeGlassSurface(color = MornyeColors.elevated, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).clickable { activeTab = "Biblioteca"; section = item.second }) {
                                    Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(22.dp))
                                        Text(item.first, color = MornyeColors.text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp), maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("Tus álbumes", color = MornyeColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            albums.take(12).forEach { album ->
                                val first = album.value.first()
                                Column(Modifier.width(148.dp).clickable { selectedAlbum = album.key; activeTab = "Biblioteca" }) {
                                    MornyeArtwork(first.artworkBytes, Modifier.fillMaxWidth().height(148.dp))
                                    Text(album.key.first, color = MornyeColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                                    Text(album.key.second, color = MornyeColors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Añadidos a tu biblioteca", color = MornyeColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("${tracks.size} pistas", color = MornyeColors.secondary, fontSize = 12.sp)
                        }
                    }
                    items(tracks.take(8), key = { "home-" + it.uri.toString() }) { track ->
                        MornyeTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                            scope.launch {
                                val uri = track.uri.toString()
                                val next = uri !in favoriteUris
                                library.collections.setFavorite(uri, next)
                                favoriteUris = if (next) favoriteUris + uri else favoriteUris - uri
                            }
                        }) {
                            val index = tracks.indexOf(track)
                            if (index >= 0) {
                                player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                                player.prepare()
                                player.play()
                            }
                        }
                    }
                    item {
                        MornyeGlassSurface(color = MornyeColors.elevated, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable {
                            if (tracks.isNotEmpty()) {
                                player.setMediaItems(tracks.map { it.mediaItem }, 0, 0L)
                                player.shuffleModeEnabled = true
                                player.prepare()
                                player.play()
                            }
                        }) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Shuffle, contentDescription = null, tint = MornyeColors.accent)
                                Text("Reproducir toda mi música", color = MornyeColors.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
            }
        } else {
        MornyeSectionHeader(
            title = selectedFolder?.ifBlank { "Carpeta raíz" } ?: selectedAlbum?.first ?: if (section == "Biblioteca") "Explorar biblioteca" else section,
            action = if (section != "Biblioteca" && selectedAlbum == null && tracks.isNotEmpty()) "${tracks.size} pistas" else null
        )
        if (scanning) {
            MornyeGlassSurface(color = MornyeColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = MornyeColors.accent, strokeWidth = 2.dp)
                    Text(scanMessage, color = MornyeColors.secondary, modifier = Modifier.padding(start = 14.dp))
                }
            }
        } else if (tracks.isEmpty()) {
            MornyeGlassSurface(color = MornyeColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Tu biblioteca empieza aquí", color = MornyeColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(scanMessage, color = MornyeColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    if (!hasAudioPermission) {
                        MornyeGlassSurface(color = MornyeColors.elevated, shape = RoundedCornerShape(50), modifier = Modifier.padding(top = 18.dp).clickable { audioPermissionLauncher.launch(audioPermission) }) {
                            Text("Permitir acceso a música", color = MornyeColors.accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                        }
                    }
                    MornyeGlassSurface(color = MornyeColors.elevated, shape = RoundedCornerShape(50), modifier = Modifier.padding(top = 10.dp).clickable { folderPicker.launch(null) }) {
                        Text("Elegir carpeta de la SD", color = MornyeColors.accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                }
            }
        } else if (selectedAlbum != null) {
            Row(Modifier.fillMaxWidth().clickable { selectedAlbum = null }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Volver a álbumes", tint = MornyeColors.accent, modifier = Modifier.size(18.dp))
                Text("Todos los álbumes", color = MornyeColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            val albumTracks = tracks.filter { it.album == selectedAlbum!!.first && it.artist == selectedAlbum!!.second }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(albumTracks, key = { it.uri.toString() }) { track ->
                    MornyeTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                        scope.launch {
                            val next = track.uri.toString() !in favoriteUris
                            library.collections.setFavorite(track.uri.toString(), next)
                            favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                        }
                    }) {
                        val index = tracks.indexOf(track)
                        player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                        player.prepare(); player.play()
                    }
                }
            }
        } else if (selectedFolder != null) {
            Row(Modifier.fillMaxWidth().clickable { selectedFolder = null }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Volver a carpetas", tint = MornyeColors.accent, modifier = Modifier.size(18.dp))
                Text("Todas las carpetas", color = MornyeColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            val folderTracks = visibleTracks.filter { it.folderPath == selectedFolder || it.folderPath.startsWith("$selectedFolder/") }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(folderTracks, key = { it.uri.toString() }) { track ->
                    MornyeTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                        scope.launch {
                            val next = track.uri.toString() !in favoriteUris
                            library.collections.setFavorite(track.uri.toString(), next)
                            favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                        }
                    }) {
                        val index = tracks.indexOf(track)
                        player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                        player.prepare(); player.play()
                    }
                }
            }
        } else when (section) {
            "Biblioteca" -> {
                val categories = listOf(
                    "Canciones" to ("Pistas" to "Todas las canciones de tu dispositivo"),
                    "Álbumes" to ("Álbumes" to "Explora por portada y álbum"),
                    "Artistas" to ("Artistas" to "Toda tu música por intérprete"),
                    "Géneros" to ("Géneros" to "Organiza por estilo musical"),
                    "Favoritos" to ("Favoritos" to "Tus canciones favoritas"),
                    "Listas" to ("Listas" to "Tus listas de reproducción"),
                    "Duplicados" to ("Duplicados" to "Revisa posibles canciones repetidas"),
                    "Metadatos" to ("Metadatos" to "Edita título, artista y álbum")
                )
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories, key = { it.first }) { item ->
                        MornyeGlassSurface(
                            color = MornyeColors.surface,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                section = item.second.first
                                selectedAlbum = null
                                selectedFolder = null
                            }
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(25.dp))
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(item.first, color = MornyeColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(item.second.second, color = MornyeColors.secondary, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MornyeColors.secondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            "Carpetas" -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(folders, key = { it.key }) { folder ->
                        MornyeGlassSurface(
                            color = MornyeColors.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clickable { selectedFolder = folder.key }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(24.dp))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(folder.key.ifBlank { "Carpeta raíz" }, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${folder.value.size} pistas", color = MornyeColors.secondary, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ArrowBack, contentDescription = null, tint = MornyeColors.secondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            "Favoritos" -> {
                val favorites = visibleTracks.filter { it.uri.toString() in favoriteUris }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(favorites, key = { it.uri.toString() }) { track ->
                        MornyeTrackRow(track, isFavorite = true, onFavorite = {
                            scope.launch {
                                library.collections.setFavorite(track.uri.toString(), false)
                                favoriteUris = favoriteUris - track.uri.toString()
                            }
                        }) {
                            val index = tracks.indexOf(track)
                            player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                            player.prepare(); player.play()
                        }
                    }
                }
            }
            "Metadatos" -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(visibleTracks, key = { it.uri.toString() }) { track ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            MornyeArtwork(track.artworkBytes, Modifier.size(48.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(track.title, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${track.artist} · ${track.album}", color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                editingTrack = track
                                editTitle = track.title
                                editArtist = track.artist
                                editAlbum = track.album
                                editGenre = track.genre.orEmpty()
                                metadataSaveError = null
                            }) { Icon(Icons.Default.Edit, contentDescription = "Editar metadatos", tint = MornyeColors.accent) }
                        }
                    }
                }
            }
            "Duplicados" -> {
                if (duplicateGroups.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MornyeColors.accent, modifier = Modifier.size(38.dp))
                            Text("No se encontraron duplicados probables", color = MornyeColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                            Text("La revisión compara título, artista y duración. No elimina archivos.", color = MornyeColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Text("${duplicateGroups.size} grupos para revisar · Sin eliminación automática", color = MornyeColors.secondary, fontSize = 12.sp)
                        }
                        items(duplicateGroups, key = { it.key + it.tracks.first().uri }) { group ->
                            MornyeGlassSurface(color = MornyeColors.surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(group.tracks.first().title, color = MornyeColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(group.tracks.first().artist, color = MornyeColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                                    group.tracks.forEach { candidate ->
                                        val track = tracks.firstOrNull { it.uri.toString() == candidate.uri }
                                        if (track != null) {
                                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(track.folderPath.ifBlank { "Carpeta raíz" }, color = MornyeColors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(formatTime(track.durationMs.toFloat()), color = MornyeColors.text, fontSize = 12.sp)
                                                }
                                                IconButton(onClick = {
                                                    val index = tracks.indexOf(track)
                                                    if (index >= 0) {
                                                        player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                                                        player.prepare()
                                                        player.play()
                                                    }
                                                }) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir para revisar", tint = MornyeColors.accent)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "Listas" -> {
                MornyePlaylistsScreen(
                    tracks = tracks,
                    collections = library.collections,
                    modifier = Modifier.weight(1f),
                    onPlay = { track ->
                        val index = tracks.indexOf(track)
                        if (index >= 0) {
                            player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                            player.prepare(); player.play()
                        }
                    }
                )
            }
            "Álbumes" -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    gridItems(albums, key = { it.key.toString() }) { album ->
                        val first = album.value.first()
                        Column(Modifier.clickable { selectedAlbum = album.key }) {
                            MornyeArtwork(first.artworkBytes, Modifier.fillMaxWidth().height(160.dp))
                            Text(album.key.first, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            Text(album.key.second, color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            "Artistas" -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(artists, key = { it.key }) { artist ->
                        val first = artist.value.first()
                        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            MornyeArtwork(first.artworkBytes, Modifier.size(54.dp), RoundedCornerShape(50))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(artist.key, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("${artist.value.size} pistas", color = MornyeColors.secondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            else -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(visibleTracks, key = { it.uri.toString() }) { track ->
                        MornyeTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                            scope.launch {
                                val next = track.uri.toString() !in favoriteUris
                                library.collections.setFavorite(track.uri.toString(), next)
                                favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                            }
                        }) {
                            val index = tracks.indexOf(track)
                            player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
                            player.prepare(); player.play()
                        }
                    }
                }
            }
        }
        }
        if (player.currentMediaItem != null) {
            MornyeGlassSurface(
                color = MornyeColors.elevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp)
                    .pointerInput(showPlayer) {
                        detectVerticalDragGestures { change, dragAmount ->
                            if (dragAmount < -12f) {
                                showPlayer = true
                                change.consume()
                            }
                        }
                    }
                    .clickable { showPlayer = true }
            ) {
                Column {
                    val miniProgress = if (duration > 0f) (position / duration).coerceIn(0f, 1f) else 0f
                    Box(Modifier.fillMaxWidth().height(2.dp).background(MornyeColors.divider)) {
                        Box(Modifier.fillMaxWidth(miniProgress).height(2.dp).background(MornyeColors.accent))
                    }
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        MornyeArtwork(currentArtworkBytes, Modifier.size(44.dp))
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
        MornyeGlassSurface(
            color = MornyeColors.surface,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val destinations = listOf(
                    Triple("Inicio", Icons.Default.Home, "Inicio"),
                    Triple("Biblioteca", Icons.Default.LibraryMusic, "Biblioteca"),
                    Triple("Repositorio", Icons.Default.FolderOpen, "Repositorio"),
                    Triple("Buscar", Icons.Default.Search, "Buscar")
                )
                destinations.forEach { (label, icon, destination) ->
                    val selected = activeTab == destination
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                            .clickable {
                                activeTab = destination
                                selectedAlbum = null
                                selectedFolder = null
                                when (destination) {
                                    "Inicio" -> section = "Pistas"
                                    "Biblioteca" -> section = "Biblioteca"
                                    "Repositorio" -> section = "Carpetas"
                                    "Buscar" -> {
                                        section = "Pistas"
                                        searchFocusRequester.requestFocus()
                                        keyboardController?.show()
                                    }
                                }
                            }
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, contentDescription = label, tint = if (selected) MornyeColors.accent else MornyeColors.secondary, modifier = Modifier.size(23.dp))
                        Text(label, color = if (selected) MornyeColors.accent else MornyeColors.secondary, fontSize = 10.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
    editingTrack?.let { selected ->
        AlertDialog(
            onDismissRequest = { editingTrack = null },
            containerColor = MornyeColors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            title = { Text("Editar metadatos") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Los cambios se guardan en la biblioteca de la app. El archivo original no se modifica.", color = MornyeColors.secondary, fontSize = 12.sp)
                    TextField(value = editTitle, onValueChange = { editTitle = it }, label = { Text("Título") }, singleLine = true)
                    TextField(value = editArtist, onValueChange = { editArtist = it }, label = { Text("Artista") }, singleLine = true)
                    TextField(value = editAlbum, onValueChange = { editAlbum = it }, label = { Text("Álbum") }, singleLine = true)
                    TextField(value = editGenre, onValueChange = { editGenre = it }, label = { Text("Género") }, singleLine = true)
                    metadataSaveError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        runCatching {
                            val updated = library.saveMetadata(selected, editTitle, editArtist, editAlbum, editGenre)
                            tracks = tracks.map { if (it.uri == selected.uri) updated else it }
                            val currentIndex = player.currentMediaItemIndex
                            if (currentIndex in 0 until player.mediaItemCount &&
                                player.getMediaItemAt(currentIndex).localConfiguration?.uri == selected.uri
                            ) player.replaceMediaItem(currentIndex, updated.mediaItem)
                            editingTrack = null
                        }.onFailure { metadataSaveError = "No se pudieron guardar los cambios. Intenta de nuevo." }
                    }
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editingTrack = null }) { Text("Cancelar") } }
        )
    }

    if (showCrashReport) {
        val report = crashReport
        AlertDialog(
            onDismissRequest = { showCrashReport = false },
            containerColor = MornyeColors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            title = { Text(if (report == null) "Diagnóstico de Música" else "Reporte de fallo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (report == null) {
                            "No hay fallos registrados. Si la reproducción vuelve a cerrarse o muestra un error, aquí quedará guardado el diagnóstico."
                        } else {
                            "Se guardó un reporte local. Compártelo para identificar el problema. No contiene el archivo de música."
                        },
                        color = MornyeColors.secondary,
                        fontSize = 13.sp
                    )
                    if (report != null) {
                        Text(
                            report.take(6500),
                            color = MornyeColors.text,
                            fontSize = 10.sp,
                            maxLines = 14,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (report != null) {
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Reporte de fallo de Música")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            context.startActivity(Intent.createChooser(send, "Compartir reporte"))
                        }) { Text("Compartir") }
                        TextButton(onClick = {
                            CrashReporter.clear(context)
                            crashReport = null
                            showCrashReport = false
                        }) { Text("Borrar") }
                    }
                    TextButton(onClick = { showCrashReport = false }) { Text("Cerrar") }
                }
            }
        )
    }

}

@Composable
private fun MornyeTrackRow(
    track: LocalMusicTrack,
    isFavorite: Boolean = false,
    onFavorite: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MornyeArtwork(track.artworkBytes, Modifier.size(50.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(track.title, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${track.artist} · ${track.album}", color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onFavorite != null) {
            IconButton(onClick = onFavorite) {
                Icon(
                    if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos",
                    tint = if (isFavorite) MornyeColors.accent else MornyeColors.secondary
                )
            }
        }
    }
}

@Composable
private fun MornyeNowPlaying(
    player: MediaController,
    lyrics: String?,
    lyricsOffsetMs: Int,
    title: String,
    artist: String,
    artworkBytes: ByteArray?,
    position: Float,
    duration: Float,
    showQueue: Boolean,
    queueVersion: Int,
    onQueue: () -> Unit,
    onBack: () -> Unit
) {
    var showLyrics by remember { mutableStateOf(false) }
    var showAudioSettings by remember { mutableStateOf(false) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPosition by remember { mutableFloatStateOf(position) }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val artworkHeight = (screenHeight * 0.38f).coerceIn(190.dp, 300.dp)

    LaunchedEffect(position) {
        if (!isSeeking) seekPosition = position
    }
    Column(Modifier.fillMaxSize().background(rememberMornyePlayerBackdrop(artworkBytes)).padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = MornyeColors.text) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("REPRODUCIENDO", color = MornyeColors.secondary, fontSize = 10.sp, letterSpacing = 2.sp)
                Text("Biblioteca local", color = MornyeColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "LETRA",
                color = if (showLyrics) MornyeColors.accent else MornyeColors.secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { showLyrics = !showLyrics }.padding(horizontal = 8.dp, vertical = 12.dp)
            )
            IconButton(onClick = { showAudioSettings = true }) { Icon(Icons.Default.Settings, contentDescription = "Ajustes de audio", tint = MornyeColors.text) }
            IconButton(onClick = onQueue) { Icon(Icons.Default.QueueMusic, contentDescription = "Cola", tint = MornyeColors.text) }
        }
        if (showQueue) {
            MornyeSectionHeader("A continuación")
            if (player.mediaItemCount == 0) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("La cola está vacía", color = MornyeColors.secondary, fontSize = 14.sp)
                }
            } else {
                val queueItems = remember(queueVersion) {
                    (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(queueItems, key = { _, item -> item.mediaId }) { index, item ->
                        val isCurrent = index == player.currentMediaItemIndex
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) MornyeColors.elevated else Color.Transparent)
                                .clickable { player.seekTo(index, 0L); player.play() }
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.mediaMetadata.title?.toString() ?: "Pista", color = if (isCurrent) MornyeColors.accent else MornyeColors.text, fontSize = 14.sp, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.mediaMetadata.artist?.toString() ?: "", color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(enabled = index > 0, onClick = { player.moveMediaItem(index, index - 1) }) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Mover pista hacia arriba", tint = if (index > 0) MornyeColors.secondary else MornyeColors.divider, modifier = Modifier.size(18.dp))
                            }
                            IconButton(enabled = index < player.mediaItemCount - 1, onClick = { player.moveMediaItem(index, index + 1) }) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Mover pista hacia abajo", tint = if (index < player.mediaItemCount - 1) MornyeColors.secondary else MornyeColors.divider, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { player.removeMediaItem(index) }) {
                                Icon(Icons.Default.Close, contentDescription = "Quitar de la cola", tint = MornyeColors.secondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        } else if (showLyrics) {
            MornyeLyricsPanel(lyrics = lyrics, positionMs = position.toLong(), lyricsOffsetMs = lyricsOffsetMs.toLong(), modifier = Modifier.weight(1f))
        } else {
            Spacer(Modifier.weight(1f))
            MornyeArtwork(
                artworkBytes,
                Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(artworkHeight),
                RoundedCornerShape(24.dp)
            )
            Spacer(Modifier.height(30.dp))
            Text(title, color = MornyeColors.text, fontSize = 23.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = MornyeColors.secondary, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(22.dp))
            Slider(
                value = if (duration > 0) seekPosition.coerceIn(0f, duration) else 0f,
                onValueChange = {
                    isSeeking = true
                    seekPosition = it
                },
                onValueChangeFinished = {
                    player.seekTo(seekPosition.toLong())
                    isSeeking = false
                },
                valueRange = 0f..duration.coerceAtLeast(1f),
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = MornyeColors.text,
                    activeTrackColor = MornyeColors.text,
                    inactiveTrackColor = MornyeColors.divider
                )
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(if (isSeeking) seekPosition else position), color = MornyeColors.secondary, fontSize = 11.sp)
                Text("-${formatTime((duration - (if (isSeeking) seekPosition else position)).coerceAtLeast(0f))}", color = MornyeColors.secondary, fontSize = 11.sp)
            }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { player.shuffleModeEnabled = !player.shuffleModeEnabled }) {
                    Icon(Icons.Default.Shuffle, contentDescription = "Aleatorio", tint = if (player.shuffleModeEnabled) MornyeColors.accent else MornyeColors.secondary)
                }
                IconButton(onClick = { player.seekToPreviousMediaItem() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Anterior", tint = MornyeColors.text, modifier = Modifier.size(32.dp))
                }
                MornyeGlassSurface(color = MornyeColors.text, shape = RoundedCornerShape(50), modifier = Modifier.size(68.dp).clickable { if (player.isPlaying) player.pause() else player.play() }) {
                    Box(contentAlignment = Alignment.Center) { Icon(if (player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Reproducir o pausar", tint = MornyeColors.background, modifier = Modifier.size(36.dp)) }
                }
                IconButton(onClick = { player.seekToNextMediaItem() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", tint = MornyeColors.text, modifier = Modifier.size(32.dp))
                }
                IconButton(onClick = {
                    player.repeatMode = when (player.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                }) {
                    val repeatIcon = if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat
                    Icon(repeatIcon, contentDescription = "Repetición", tint = if (player.repeatMode == Player.REPEAT_MODE_OFF) MornyeColors.secondary else MornyeColors.accent)
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
    if (showAudioSettings) MornyeAudioSettingsDialog(onDismiss = { showAudioSettings = false })
}


@Composable
fun MornyeLyricsPanel(lyrics: String?, positionMs: Long, lyricsOffsetMs: Long, modifier: Modifier = Modifier) {
    val lines = remember(lyrics) { LocalLyricsParser.parse(lyrics) }
    val activeIndex = remember(lines, positionMs, lyricsOffsetMs) {
        LocalLyricsParser.activeLineIndex(lines, positionMs, lyricsOffsetMs)
    }
    if (lines.isEmpty()) {
        Column(modifier.fillMaxWidth().padding(top = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No hay letras locales", color = MornyeColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Coloca un archivo .lrc, .mlrc o .txt junto a la canción.", color = MornyeColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
    } else {
        LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(lines) { index, line ->
                Text(
                    line.text,
                    color = if (index == activeIndex) MornyeColors.accent else MornyeColors.text.copy(alpha = 0.72f),
                    fontSize = if (index == activeIndex) 19.sp else 16.sp,
                    fontWeight = if (index == activeIndex) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
        }
    }
}

private fun formatTime(milliseconds: Float): String {
    val total = (milliseconds / 1000).toInt().coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
