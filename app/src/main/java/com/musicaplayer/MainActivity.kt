package com.musicaplayer

import android.content.ComponentName
import android.media.AudioManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

data class AudioTags(
    val title: String, val artist: String, val album: String, val albumArtist: String,
    val year: String, val track: String, val disc: String, val composer: String,
    val genre: String, val bitrate: String, val sampleRate: String, val bitsPerSample: String,
    val duration: String, val lyrics: String, val replayGainTrackDb: Float?, val artwork: android.graphics.Bitmap?
)

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var playerController: MediaController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Consistent premium dark palette across Android versions.
        val appColors = darkColorScheme(
            primary = Color(0xFFD7B77A),
            onPrimary = Color(0xFF211B10),
            secondary = Color(0xFFC9AD78),
            background = Color(0xFF0B0C0E),
            surface = Color(0xFF17191C),
            surfaceVariant = Color(0xFF25282C),
            onSurface = Color(0xFFF3F0E9),
            onSurfaceVariant = Color(0xFFAAA69D)
        )
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync().also { future ->
            future.addListener({
                runCatching { future.get() }.onSuccess { controller ->
                    playerController = controller
                    setContent {
                        MaterialTheme(colorScheme = appColors) { MusicPlayerScreen(controller) }
                    }
                }
            }, mainExecutor)
        }
        setContent {
            MaterialTheme(colorScheme = appColors) {
                Box(Modifier.fillMaxSize().background(Color(0xFF0B0C0E)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        playerController = null
        super.onDestroy()
    }

    @Composable
    private fun MusicPlayerScreen(player: MediaController) {
        var songs by remember { mutableStateOf(emptyList<Uri>()) }
        var tagsByUri by remember { mutableStateOf<Map<Uri, AudioTags>>(emptyMap()) }
        var currentTitle by remember { mutableStateOf("Nada reproduciéndose") }
        var isPlaying by remember { mutableStateOf(player.isPlaying) }
        var duration by remember { mutableLongStateOf(0L) }
        var position by remember { mutableLongStateOf(0L) }
        var isSeeking by remember { mutableStateOf(false) }
        val context = LocalContext.current
        val audioManager = remember(context) { context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager }
        var audioOutputSnapshot by remember(audioManager) { mutableStateOf(AudioOutputDiagnostics.read(audioManager)) }
        var audioDetailsExpanded by remember { mutableStateOf(false) }
        DisposableEffect(audioManager) {
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    audioOutputSnapshot = AudioOutputDiagnostics.read(audioManager)
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    audioOutputSnapshot = AudioOutputDiagnostics.read(audioManager)
                }
            }
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
            audioOutputSnapshot = AudioOutputDiagnostics.read(audioManager)
            onDispose { audioManager.unregisterAudioDeviceCallback(callback) }
        }
        val qualityMode by AudioQualitySettings.mode(context).collectAsState(initial = AudioQualityMode.BIT_PERFECT_AUTO)
        var qualityMenuExpanded by remember { mutableStateOf(false) }
        val settingsScope = rememberCoroutineScope()
        val playbackPrefs by PlaybackSettings.observe(context).collectAsState(initial = PlaybackPreferences())
        val equalizerPrefs by EqualizerSettings.observe(context).collectAsState(initial = EqualizerPreferences())
        var equalizerDialogOpen by remember { mutableStateOf(false) }
        var presetMenuExpanded by remember { mutableStateOf(false) }
        var draftPreset by remember { mutableStateOf(equalizerPrefs.preset) }
        var draftEqLevels by remember { mutableStateOf(equalizerPrefs.levels) }
        LaunchedEffect(equalizerPrefs) {
            draftPreset = equalizerPrefs.preset
            draftEqLevels = equalizerPrefs.levels
        }
        val sleepTimerActive = playbackPrefs.sleepTimerEndAt?.let { it > System.currentTimeMillis() } == true
        var userVolume by remember { mutableFloatStateOf(player.volume) }
        var coverAccent by remember { mutableStateOf(Color(0xFFC9AD78)) }
        var bottomDestination by remember { mutableIntStateOf(0) }
        var libraryTab by remember { mutableStateOf("Inicio") }
        var showTechnicalInfo by remember { mutableStateOf(false) }
        var showPlaybackOptions by remember { mutableStateOf(false) }
        var showLyrics by remember { mutableStateOf(false) }
        LaunchedEffect(playbackPrefs, qualityMode) {
            player.shuffleModeEnabled = playbackPrefs.shuffle
            player.repeatMode = playbackPrefs.repeatMode
            player.setPlaybackSpeed(if (AudioQualityPolicy.effectsAllowed(qualityMode)) playbackPrefs.speed else 1f)
        }

        val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val acceptedUris = uris.filter { uri ->
                AudioFileTypes.isSupported(queryDisplayName(uri), contentResolver.getType(uri))
            }
            if (acceptedUris.size < uris.size) android.widget.Toast.makeText(
                this@MainActivity,
                "Se omitieron ${uris.size - acceptedUris.size} archivos no compatibles. Usa FLAC, ALAC/M4A, WAV, OGG u OPUS; MP3 está excluido.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            if (acceptedUris.isNotEmpty()) lifecycleScope.launch {
                acceptedUris.forEach { uri ->
                    runCatching { contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                songs = (songs + acceptedUris).distinct()
                val items = acceptedUris.map { uri ->
                    val tags = readAudioTags(uri)
                    tagsByUri = tagsByUri + (uri to tags)
                    val artworkBytes = tags.artwork?.let { bitmap ->
                        val stream = java.io.ByteArrayOutputStream()
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
                        stream.toByteArray()
                    }
                    MediaItem.Builder().setUri(uri).setMediaMetadata(
                        MediaMetadata.Builder().setTitle(tags.title).setArtist(tags.artist)
                            .setAlbumTitle(tags.album).setAlbumArtist(tags.albumArtist)
                            .setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
                    ).build()
                }
                player.addMediaItems(items)
                if (player.mediaItemCount == items.size) player.prepare()
                if (!player.isPlaying) player.play()
            }
        }
        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
            if (treeUri != null) lifecycleScope.launch {
                try {
                    contentResolver.takePersistableUriPermission(
                        treeUri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                    val indexed = withContext(Dispatchers.IO) {
                        SafAudioScanner(this@MainActivity, LibraryDatabase.get(this@MainActivity).libraryDao()).scan(treeUri)
                    }
                    if (indexed.isEmpty()) {
                        android.widget.Toast.makeText(this@MainActivity, "No se encontraron archivos de audio compatibles.", android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        // Reuse metadata already read by the scanner. Do not reopen every file
                        // a second time or retain every decoded cover in Compose state.
                        val newItems = indexed.map { track ->
                            MediaItem.Builder().setUri(Uri.parse(track.uri)).setMediaMetadata(
                                MediaMetadata.Builder()
                                    .setTitle(track.title)
                                    .setArtist(track.artist)
                                    .setAlbumTitle(track.album)
                                    .setAlbumArtist(track.albumArtist)
                                    .build()
                            ).build()
                        }
                        songs = indexed.map { Uri.parse(it.uri) }
                        tagsByUri = emptyMap()
                        player.setMediaItems(newItems)
                        player.prepare()
                        player.play()
                    }
                } catch (error: Exception) {
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        "No se pudo cargar la carpeta: ${error.localizedMessage ?: "error de acceso"}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        DisposableEffect(player) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
                override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
                    currentTitle = mediaMetadata.title?.toString() ?: "Audio"
                }
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val uri = mediaItem?.localConfiguration?.uri ?: return
                    lifecycleScope.launch {
                        val tags = readAudioTags(uri)
                        if (player.currentMediaItem?.localConfiguration?.uri == uri) {
                            tagsByUri = mapOf(uri to tags)
                        }
                    }
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    duration = player.duration.coerceAtLeast(0L)
                }
            }
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
        LaunchedEffect(player) {
            while (true) {
                if (!isSeeking) position = player.currentPosition.coerceAtLeast(0L)
                duration = player.duration.coerceAtLeast(0L)
                delay(250)
            }
        }
        val currentUri = songs.getOrNull(player.currentMediaItemIndex)
        val currentTags = currentUri?.let { tagsByUri[it] }
        LaunchedEffect(currentUri) {
            // A restrained champagne accent keeps the interface consistent across album artwork.
            coverAccent = Color(0xFFD7B77A)
        }
        LaunchedEffect(currentUri, playbackPrefs.replayGainEnabled, qualityMode, currentTags?.replayGainTrackDb, userVolume) {
            val replayGainAllowed = playbackPrefs.replayGainEnabled && AudioQualityPolicy.effectsAllowed(qualityMode)
            val gainDb = if (replayGainAllowed) currentTags?.replayGainTrackDb else null
            val multiplier = gainDb?.let { Math.pow(10.0, it.toDouble() / 20.0).toFloat() } ?: 1f
            player.volume = (userVolume * multiplier).coerceIn(0f, 1f)
        }

        var playlistName by remember { mutableStateOf("") }
        var librarySearch by remember { mutableStateOf("") }
        val libraryDao = remember(context) { LibraryDatabase.get(context).libraryDao() }
        val indexedTracks by libraryDao.observeTracks().collectAsState(initial = emptyList())
        val playlists by libraryDao.observePlaylists().collectAsState(initial = emptyList())
        val filteredTracks = indexedTracks.filter {
            val query = librarySearch.trim()
            query.isBlank() || listOf(it.title, it.artist, it.album).any { value -> value.contains(query, ignoreCase = true) }
        }
        val albumGroups = filteredTracks.groupBy { track ->
            "${track.albumArtist.ifBlank { track.artist }}|${track.album.ifBlank { "Sin álbum" }}"
        }.values.map { albumTracks ->
            (albumTracks.first().album.ifBlank { "Sin álbum" }) to albumTracks
        }
        val artistGroups = filteredTracks.groupBy { it.artist.ifBlank { "Artista desconocido" } }.toList()

        suspend fun playLibraryTracks(tracks: List<TrackEntity>) {
            if (tracks.isEmpty()) return
            val artworkByAlbum = tracks.groupBy { track ->
                "${track.albumArtist.ifBlank { track.artist }}|${track.album}".lowercase()
            }.mapValues { (_, albumTracks) -> albumTracks.firstNotNullOfOrNull { it.artwork } }
            val mediaItems = tracks.map { track ->
                val uri = Uri.parse(track.uri)
                val albumKey = "${track.albumArtist.ifBlank { track.artist }}|${track.album}".lowercase()
                val artwork = track.artwork ?: artworkByAlbum[albumKey]
                MediaItem.Builder().setUri(uri).setMediaMetadata(
                    MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist)
                        .setAlbumTitle(track.album).setAlbumArtist(track.albumArtist)
                        .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
                ).build()
            }
            songs = tracks.map { Uri.parse(it.uri) }
            tagsByUri = emptyMap()
            player.setMediaItems(mediaItems)
            player.prepare()
            player.play()
        }

        Scaffold(
            containerColor = Color(0xFF0B0C0E),
            bottomBar = {
                Column {
                    if (player.mediaItemCount > 0) {
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Color(0xFF17191C))
                                .clickable { bottomDestination = 0 }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(42.dp).background(Color(0xFF292B2E), RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (currentTags?.artwork != null) {
                                    Image(
                                        currentTags.artwork.asImageBitmap(),
                                        contentDescription = "Carátula actual",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Text("♫", color = Color.White, fontSize = 22.sp)
                                }
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(
                                    currentTags?.title?.ifBlank { null } ?: currentTitle,
                                    color = Color.White, fontSize = 12.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    currentTags?.artist?.ifBlank { null } ?: "Reproducción local",
                                    color = Color.LightGray, fontSize = 10.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                                Icon(
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pausar" else "Reproducir",
                                    tint = Color.White
                                )
                            }
                            IconButton(onClick = { player.seekToNextMediaItem() }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Siguiente", tint = Color.White)
                            }
                        }
                    }
                    NavigationBar(
                        containerColor = Color(0xFF111315),
                        contentColor = Color.White
                    ) {
                    NavigationBarItem(
                        selected = bottomDestination == 0,
                        onClick = { bottomDestination = 0; libraryTab = "Álbumes" },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Inicio") },
                        label = { Text("Inicio") }
                    )
                    NavigationBarItem(
                        selected = bottomDestination == 1,
                        onClick = { bottomDestination = 1; libraryTab = "Pistas" },
                        icon = { Icon(Icons.Default.LibraryMusic, contentDescription = "Biblioteca") },
                        label = { Text("Biblioteca") }
                    )
                    NavigationBarItem(
                        selected = bottomDestination == 2,
                        onClick = { bottomDestination = 2 },
                        icon = { Icon(Icons.Default.Tune, contentDescription = "Sonido") },
                        label = { Text("Sonido") }
                    )
                }
                }
            }
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp, vertical = 18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("MÚSICA", color = Color(0xFFD7B77A), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.5.sp)
                        Text(when (bottomDestination) { 1 -> "Tu biblioteca"; 2 -> "Ajusta tu sonido"; else -> "Tu sonido. Tu colección." }, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
                        Text("Escucha en alta calidad", color = Color(0xFFAAA69D), fontSize = 12.sp)
                    }
                    FilledTonalIconButton(onClick = { folderPicker.launch(null) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Escanear carpeta")
                    }
                    FilledTonalIconButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) {
                        Icon(Icons.Default.Add, contentDescription = "Añadir archivos")
                    }
                }

                if (bottomDestination == 0) {
                Column(
                    Modifier.fillMaxWidth().background(
                        Color(0xFF17191C),
                        RoundedCornerShape(28.dp)
                    ).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("REPRODUCIENDO AHORA", color = coverAccent, fontSize = 10.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier.size(152.dp).background(
                            Color(0xFF292B2E),
                            RoundedCornerShape(22.dp)
                        ), contentAlignment = Alignment.Center
                    ) {
                        if (currentTags?.artwork != null) {
                            Image(currentTags.artwork.asImageBitmap(), contentDescription = "Portada incrustada",
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)), contentScale = ContentScale.Crop)
                        } else { Text("♫", color = Color.White, fontSize = 64.sp) }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(currentTags?.title?.ifBlank { null } ?: currentTitle, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(currentTags?.artist?.ifBlank { null } ?: "Artista desconocido", color = coverAccent, fontSize = 14.sp)
                    Text(listOfNotNull(currentTags?.album?.takeIf { it.isNotBlank() }, currentTags?.year?.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { if (player.mediaItemCount > 0) "Biblioteca local" else "Selecciona archivos FLAC, ALAC, WAV, OGG u OPUS" }, color = Color.LightGray, fontSize = 12.sp)
                    val technicalInfo = listOfNotNull(
                        currentTags?.genre?.takeIf { it.isNotBlank() },
                        currentTags?.track?.takeIf { it.isNotBlank() }?.let { "Pista $it" },
                        currentTags?.disc?.takeIf { it.isNotBlank() }?.let { "Disco $it" },
                        currentTags?.sampleRate?.takeIf { it.isNotBlank() }?.let { "$it Hz" },
                        currentTags?.bitsPerSample?.takeIf { it.isNotBlank() }?.let { "$it-bit" },
                        currentTags?.bitrate?.takeIf { it.isNotBlank() }?.let { (it.toLongOrNull()?.div(1000)?.toString() ?: it) + " kb/s" }
                    ).joinToString(" • ")
                    if (technicalInfo.isNotBlank()) {
                        TextButton(onClick = { showTechnicalInfo = !showTechnicalInfo }) {
                            Text(if (showTechnicalInfo) "Ocultar detalles" else "Ver detalles y calidad",
                                color = Color(0xFFD7B77A), fontSize = 11.sp)
                        }
                        if (showTechnicalInfo) Text(technicalInfo, color = Color.LightGray, fontSize = 11.sp, maxLines = 3)
                    }
                    Spacer(Modifier.height(12.dp))
                    Slider(
                        value = if (duration > 0) position.coerceAtMost(duration).toFloat() else 0f,
                        onValueChange = { position = it.toLong(); isSeeking = true },
                        onValueChangeFinished = { player.seekTo(position); isSeeking = false },
                        valueRange = 0f..(duration.coerceAtLeast(1L).toFloat()),
                        colors = SliderDefaults.colors(thumbColor = coverAccent, activeTrackColor = coverAccent)
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(position), color = Color.LightGray, fontSize = 11.sp)
                        Text(formatTime(duration), color = Color.LightGray, fontSize = 11.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        IconButton(onClick = { player.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White) }
                        FilledIconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }, modifier = Modifier.size(58.dp)) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (isPlaying) "Pausar" else "Reproducir")
                        }
                        IconButton(onClick = { player.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null, tint = Color.White) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Volumen", color = Color.LightGray, fontSize = 11.sp)
                        Slider(value = userVolume, onValueChange = { userVolume = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f))
                    }
                    TextButton(onClick = { showPlaybackOptions = !showPlaybackOptions }) {
                        Text(if (showPlaybackOptions) "Ocultar ajustes avanzados" else "Más ajustes de reproducción",
                            color = Color(0xFFD7B77A), fontSize = 11.sp)
                    }
                    if (showPlaybackOptions) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = {
                                val updated = playbackPrefs.copy(shuffle = !playbackPrefs.shuffle)
                                settingsScope.launch { PlaybackSettings.save(context, updated) }
                            }) {
                                Icon(Icons.Default.Shuffle, null, tint = if (playbackPrefs.shuffle) coverAccent else Color.LightGray)
                                Text("Aleatorio", color = if (playbackPrefs.shuffle) coverAccent else Color.LightGray, fontSize = 11.sp)
                            }
                            TextButton(onClick = {
                                val updated = playbackPrefs.copy(repeatMode = (playbackPrefs.repeatMode + 1) % 3)
                                settingsScope.launch { PlaybackSettings.save(context, updated) }
                            }) {
                                Icon(Icons.Default.Repeat, null, tint = if (playbackPrefs.repeatMode != Player.REPEAT_MODE_OFF) coverAccent else Color.LightGray)
                                Text(when (playbackPrefs.repeatMode) { Player.REPEAT_MODE_ONE -> "Una pista"; Player.REPEAT_MODE_ALL -> "Todo"; else -> "Repetir" }, color = Color.LightGray, fontSize = 11.sp)
                            }
                            TextButton(onClick = {
                                settingsScope.launch {
                                    PlaybackSettings.setSleepTimerEndAt(
                                        context,
                                        if (sleepTimerActive) null else System.currentTimeMillis() + 30 * 60 * 1000L
                                    )
                                }
                            }) {
                                Icon(Icons.Default.Bedtime, null, tint = if (sleepTimerActive) coverAccent else Color.LightGray)
                                Text(if (sleepTimerActive) "Timer 30 min" else "Dormir 30 min", color = Color.LightGray, fontSize = 11.sp)
                            }
                        }
    
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Velocidad", color = Color.LightGray, fontSize = 11.sp)
                        Slider(
                            value = if (AudioQualityPolicy.effectsAllowed(qualityMode)) playbackPrefs.speed else 1f,
                            enabled = AudioQualityPolicy.effectsAllowed(qualityMode),
                            onValueChange = { value ->
                                player.setPlaybackSpeed(value)
                                settingsScope.launch { PlaybackSettings.save(context, playbackPrefs.copy(speed = value)) }
                            },
                            valueRange = 0.5f..2f,
                            modifier = Modifier.weight(1f)
                        )
                        Text(String.format("%.2fx", if (AudioQualityPolicy.effectsAllowed(qualityMode)) playbackPrefs.speed else 1f), color = Color.White, fontSize = 11.sp)
                    }
                    }
                }
                }

                if (bottomDestination == 2) {
                Text("CONTROLES DE AUDIO", color = Color(0xFFD7B77A), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                Text("Ajusta cómo escuchas tu música", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Column(
                    Modifier.fillMaxWidth().background(Color(0xFF191B1E), RoundedCornerShape(16.dp)).padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Volumen del reproductor", color = Color.White, modifier = Modifier.weight(1f))
                        Text("${Math.round(userVolume * 100)}%", color = Color(0xFFD7B77A))
                    }
                    Slider(value = userVolume, onValueChange = { userVolume = it }, valueRange = 0f..1f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Velocidad", color = Color.White, modifier = Modifier.weight(1f))
                        Text(String.format("%.2fx", if (AudioQualityPolicy.effectsAllowed(qualityMode)) playbackPrefs.speed else 1f), color = Color(0xFFD7B77A))
                    }
                    Slider(
                        value = if (AudioQualityPolicy.effectsAllowed(qualityMode)) playbackPrefs.speed else 1f,
                        enabled = AudioQualityPolicy.effectsAllowed(qualityMode),
                        onValueChange = { value ->
                            player.setPlaybackSpeed(value)
                            settingsScope.launch { PlaybackSettings.save(context, playbackPrefs.copy(speed = value)) }
                        },
                        valueRange = 0.5f..2f
                    )
                    if (!AudioQualityPolicy.effectsAllowed(qualityMode)) {
                        Text("La velocidad se mantiene en 1.0x en los modos de calidad original.", color = Color.Gray, fontSize = 10.sp)
                    }
                }
                Column(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF191B1E), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("CALIDAD DE AUDIO", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(qualityMode.label, color = coverAccent, fontSize = 13.sp)
                        }
                        Box {
                            TextButton(onClick = { qualityMenuExpanded = true }) {
                                Text("Cambiar")
                            }
                            DropdownMenu(
                                expanded = qualityMenuExpanded,
                                onDismissRequest = { qualityMenuExpanded = false }
                            ) {
                                AudioQualityMode.values().forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        onClick = {
                                            qualityMenuExpanded = false
                                            settingsScope.launch { AudioQualitySettings.setMode(context, mode) }
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        AudioQualityPolicy.status(
                            qualityMode,
                            currentTags?.bitsPerSample?.toIntOrNull(),
                            currentTags?.sampleRate?.toIntOrNull()
                        ),
                        color = Color.LightGray,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }

                Column(
                    Modifier.fillMaxWidth()
                        .background(Color(0xFF191B1E), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("SALIDA DE AUDIO", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(
                                audioOutputSnapshot.devices.firstOrNull()?.let { "${it.name} · ${it.type}" }
                                    ?: "No se detecta una salida",
                                color = Color(0xFFD7B77A), fontSize = 11.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = { audioDetailsExpanded = !audioDetailsExpanded }) {
                            Text(if (audioDetailsExpanded) "Ocultar" else "Detalles")
                        }
                    }
                    if (audioDetailsExpanded) {
                        Text(
                            if (audioOutputSnapshot.isAndroidPredictedRoute) "Ruta prevista por Android para música"
                            else "Dispositivos de salida conectados; ruta activa no confirmada",
                            color = Color.LightGray, fontSize = 10.sp
                        )
                        if (audioOutputSnapshot.devices.isEmpty()) {
                            Text("Android no informa dispositivos de salida.", color = Color.LightGray, fontSize = 10.sp)
                        } else {
                            audioOutputSnapshot.devices.take(3).forEach { device ->
                                Text("${device.name} · ${device.type}", color = Color.White, fontSize = 11.sp)
                                Text(
                                    "Frecuencias admitidas: " + (device.sampleRates.takeIf { it.isNotEmpty() }
                                        ?.joinToString(" / ") { rate -> "${(rate / 1000f).let { String.format("%.1f", it) }} kHz" }
                                        ?: "no especificadas") +
                                        if (device.encodings.isNotEmpty()) " · " + device.encodings.joinToString() else "",
                                    color = Color.LightGray, fontSize = 9.sp
                                )
                            }
                        }
                        audioOutputSnapshot.systemDefaultSampleRateHz?.let { rate ->
                            Text("Frecuencia predeterminada del sistema: ${rate} Hz", color = Color.LightGray, fontSize = 9.sp)
                        }
                        Text(
                            "Son capacidades declaradas, no la frecuencia real de reproducción. No certifica bit-perfect.",
                            color = Color.Gray, fontSize = 9.sp, lineHeight = 12.sp
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ecualizador de 10 bandas", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (!AudioQualityPolicy.effectsAllowed(qualityMode)) "Apagado para preservar la señal" else if (equalizerPrefs.enabled) "Activo · efecto del dispositivo" else "Desactivado", color = Color.Gray, fontSize = 10.sp)
                    }
                    Switch(
                        checked = equalizerPrefs.enabled,
                        enabled = AudioQualityPolicy.effectsAllowed(qualityMode),
                        onCheckedChange = { enabled ->
                            settingsScope.launch { EqualizerSettings.save(context, equalizerPrefs.copy(enabled = enabled)) }
                        }
                    )
                    TextButton(enabled = AudioQualityPolicy.effectsAllowed(qualityMode), onClick = {
                        draftPreset = equalizerPrefs.preset
                        draftEqLevels = equalizerPrefs.levels
                        equalizerDialogOpen = true
                    }) { Text("Ajustar") }
                }
                if (equalizerDialogOpen) {
                    AlertDialog(
                        onDismissRequest = { equalizerDialogOpen = false },
                        title = { Text("Ecualizador · 10 bandas") },
                        text = {
                            Column(Modifier.fillMaxWidth()) {
                                Box {
                                    TextButton(onClick = { presetMenuExpanded = true }) { Text("Preset: $draftPreset") }
                                    DropdownMenu(expanded = presetMenuExpanded, onDismissRequest = { presetMenuExpanded = false }) {
                                        EqualizerPresets.values.keys.forEach { name ->
                                            DropdownMenuItem(text = { Text(name) }, onClick = {
                                                draftPreset = name
                                                draftEqLevels = EqualizerPresets.values.getValue(name)
                                                presetMenuExpanded = false
                                            })
                                        }
                                    }
                                }
                                val bandLabels = listOf("31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz")
                                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                                    itemsIndexed(bandLabels) { index, label ->
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(label, modifier = Modifier.width(52.dp), color = Color.White, fontSize = 10.sp)
                                            Slider(value = draftEqLevels[index].toFloat(), onValueChange = { value ->
                                                draftEqLevels = draftEqLevels.toMutableList().also { it[index] = value.toInt() }
                                                draftPreset = "Personalizado"
                                            }, valueRange = -12f..12f, steps = 23, modifier = Modifier.weight(1f))
                                            Text("${draftEqLevels[index]} dB", modifier = Modifier.width(44.dp), color = Color.LightGray, fontSize = 10.sp)
                                        }
                                    }
                                }
                                Text("La cantidad real de bandas y el rango aplicado dependen del ecualizador del dispositivo. Disponible en modo Compatibilidad.", color = Color.Gray, fontSize = 10.sp)
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                settingsScope.launch { EqualizerSettings.save(context, equalizerPrefs.copy(preset = draftPreset, levels = draftEqLevels)) }
                                equalizerDialogOpen = false
                            }) { Text("Aplicar") }
                        },
                        dismissButton = { TextButton(onClick = { equalizerDialogOpen = false }) { Text("Cancelar") } }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("ReplayGain FLAC", color = Color.LightGray, fontSize = 11.sp)
                        Text(
                            if (AudioQualityPolicy.effectsAllowed(qualityMode)) "Ajuste por pista desde REPLAYGAIN_TRACK_GAIN"
                            else "Disponible en modo Compatibilidad; apagado para preservar la señal",
                            color = Color.Gray, fontSize = 9.sp
                        )
                    }
                    Switch(
                        checked = playbackPrefs.replayGainEnabled,
                        enabled = AudioQualityPolicy.effectsAllowed(qualityMode),
                        onCheckedChange = { enabled ->
                            settingsScope.launch { PlaybackSettings.save(context, playbackPrefs.copy(replayGainEnabled = enabled)) }
                        }
                    )
                }


                }

                if (bottomDestination == 0) {
                TextButton(onClick = { showLyrics = !showLyrics }) {
                    Text(if (showLyrics) "Ocultar letras" else "Mostrar letras incrustadas", color = Color(0xFFD7B77A), fontSize = 12.sp)
                }
                if (showLyrics) {
                    Text("LETRAS INCRUSTADAS", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Box(
                        Modifier.fillMaxWidth().height(180.dp).background(Color(0xFF191B1E), RoundedCornerShape(20.dp)).padding(16.dp)
                    ) {
                        val embeddedLyrics = currentTags?.lyrics?.takeIf { it.isNotBlank() }
                        if (embeddedLyrics != null) {
                            LazyColumn(Modifier.fillMaxSize()) {
                                item {
                                    Text(embeddedLyrics, color = Color(0xFFE8E3D9), fontSize = 14.sp, lineHeight = 22.sp)
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Esta canción no contiene letras incrustadas en sus metadatos.", color = Color.LightGray, fontSize = 13.sp)
                            }
                        }
                    }
                }
                }

                if (bottomDestination == 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (libraryTab == "Inicio") "Biblioteca" else libraryTab, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 25.sp)
                        Text("Tu colección de música", color = Color(0xFFAAA69D), fontSize = 13.sp)
                    }
                    Text("${indexedTracks.size} pistas", color = Color(0xFFD7B77A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedTextField(
                    value = librarySearch,
                    onValueChange = { librarySearch = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Buscar en tu biblioteca") },
                    shape = RoundedCornerShape(14.dp)
                )
                if (libraryTab != "Inicio") {
                    TextButton(onClick = { libraryTab = "Inicio"; librarySearch = "" }) {
                        Text("‹  Biblioteca", color = Color(0xFFD7B77A))
                    }
                }
                if (filteredTracks.isEmpty() && libraryTab != "Playlists" && libraryTab != "Inicio") {
                    Column(Modifier.fillMaxWidth().padding(top = 38.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("♫", color = Color(0xFFD7B77A), fontSize = 46.sp)
                        Text(if (librarySearch.isBlank()) "Tu biblioteca está vacía" else "No encontramos coincidencias",
                            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (librarySearch.isBlank()) "Añade una carpeta de música para empezar." else "Prueba con otro título, artista o álbum.",
                            color = Color(0xFFAAA69D), fontSize = 12.sp)
                        if (librarySearch.isBlank()) Button(onClick = { folderPicker.launch(null) }) { Text("Añadir carpeta") }
                    }
                } else when (libraryTab) {
                    "Inicio" -> {
                        val categories = listOf(
                            Triple("Playlists", "Tus listas de reproducción", "☷"),
                            Triple("Artistas", "Explora por intérprete", "◉"),
                            Triple("Álbumes", "Todos tus discos", "▣"),
                            Triple("Pistas", "Toda tu música", "♫"),
                            Triple("Carpetas", "Administrar carpetas musicales", "▱")
                        )
                        Column(Modifier.fillMaxWidth()) {
                            Text("EXPLORAR", color = Color(0xFFD7B77A), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp,
                                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                            categories.forEachIndexed { index, item ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        if (item.first == "Carpetas") folderPicker.launch(null) else libraryTab = item.first
                                    }.padding(vertical = 12.dp, horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF222329)), contentAlignment = Alignment.Center) {
                                        Text(item.third, color = Color(0xFFD7B77A), fontSize = 22.sp)
                                    }
                                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                        Text(item.first, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                        Text(item.second, color = Color(0xFFAAA69D), fontSize = 11.sp)
                                    }
                                    Text("›", color = Color(0xFFAAA69D), fontSize = 25.sp)
                                }
                                if (index != categories.lastIndex) HorizontalDivider(color = Color(0xFF292B2F))
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Añadidos recientemente", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = { libraryTab = "Álbumes" }) { Text("Ver todos", color = Color(0xFFD7B77A)) }
                            }
                            val recentAlbums = albumGroups.sortedByDescending { (_, tracks) -> tracks.maxOfOrNull { it.indexedAt } ?: 0L }.take(12)
                            if (recentAlbums.isEmpty()) {
                                Text("Tus álbumes aparecerán aquí cuando añadas música.", color = Color(0xFFAAA69D), fontSize = 12.sp)
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                                    itemsIndexed(recentAlbums) { _, (album, tracks) ->
                                        Column(
                                            Modifier.width(148.dp).clickable { lifecycleScope.launch { playLibraryTracks(tracks) } }
                                        ) {
                                            val artwork = tracks.firstNotNullOfOrNull { it.artwork }
                                            val cover = remember(artwork) { artwork?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
                                            if (cover != null) Image(cover, contentDescription = "Carátula de $album", modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                                            else Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF292B2E)), contentAlignment = Alignment.Center) { Text("♫", color = Color.White, fontSize = 40.sp) }
                                            Spacer(Modifier.height(8.dp))
                                            Text(album, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(tracks.firstOrNull()?.artist?.ifBlank { "Artista desconocido" } ?: "Artista desconocido", color = Color(0xFFAAA69D), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Playlists" -> Column(Modifier.heightIn(min = 180.dp, max = 420.dp)) {
                        OutlinedTextField(
                            value = playlistName,
                            onValueChange = { playlistName = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Nombre de playlist") }
                        )
                        Button(
                            enabled = playlistName.isNotBlank() && filteredTracks.isNotEmpty(),
                            onClick = {
                                val name = playlistName.trim()
                                lifecycleScope.launch {
                                    val id = libraryDao.createPlaylist(PlaylistEntity(name = name, createdAt = System.currentTimeMillis()))
                                    libraryDao.addPlaylistTracks(filteredTracks.mapIndexed { index, track -> PlaylistTrackEntity(id, track.uri, index) })
                                    playlistName = ""
                                }
                            }
                        ) { Text("Crear con ${filteredTracks.size} pistas") }
                        if (playlists.isEmpty()) Text("Tus playlists aparecerán aquí.", color = Color.LightGray, fontSize = 12.sp)
                        else LazyColumn(Modifier.weight(1f)) {
                            itemsIndexed(playlists) { _, playlist ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).clickable {
                                        lifecycleScope.launch { playLibraryTracks(libraryDao.getPlaylistTracks(playlist.id)) }
                                    }.padding(vertical = 8.dp)) {
                                        Text(playlist.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        Text("Tocar para reproducir", color = Color.LightGray, fontSize = 10.sp)
                                    }
                                    TextButton(onClick = {
                                        lifecycleScope.launch {
                                            val start = libraryDao.getPlaylistTrackCount(playlist.id)
                                            libraryDao.addPlaylistTracks(filteredTracks.mapIndexed { index, track -> PlaylistTrackEntity(playlist.id, track.uri, start + index) })
                                        }
                                    }) { Text("Añadir pistas") }
                                }
                            }
                        }
                    }
                    "Álbumes" -> if (albumGroups.isEmpty()) {
                        Text("No hay álbumes para mostrar.", color = Color.LightGray, fontSize = 12.sp)
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.heightIn(min = 220.dp, max = 620.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            gridItems(albumGroups) { (album, tracks) ->
                                Column(Modifier.fillMaxWidth().clickable { lifecycleScope.launch { playLibraryTracks(tracks) } }) {
                                    val artwork = tracks.firstNotNullOfOrNull { it.artwork }
                                    val cover = remember(artwork) { artwork?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
                                    if (cover != null) Image(cover, contentDescription = "Carátula de $album", modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                                    else Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF292B2E)), contentAlignment = Alignment.Center) { Text("♫", color = Color.White, fontSize = 40.sp) }
                                    Spacer(Modifier.height(7.dp))
                                    Text(album, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${tracks.firstOrNull()?.artist ?: "Artista desconocido"} · ${tracks.size} pistas", color = Color(0xFFAAA69D), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    "Artistas" -> LazyColumn(Modifier.heightIn(min = 160.dp, max = 520.dp)) {
                        itemsIndexed(artistGroups) { _, (artist, tracks) ->
                            Row(Modifier.fillMaxWidth().clickable { lifecycleScope.launch { playLibraryTracks(tracks) } }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF25272B)), contentAlignment = Alignment.Center) {
                                    Text("♪", color = Color(0xFFD7B77A), fontSize = 21.sp)
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(artist, color = Color.White, fontWeight = FontWeight.Medium)
                                    Text("${tracks.size} pistas", color = Color(0xFFAAA69D), fontSize = 11.sp)
                                }
                                Text("›", color = Color(0xFFAAA69D), fontSize = 22.sp)
                            }
                            HorizontalDivider(color = Color(0xFF292B2F))
                        }
                    }
                    else -> LazyColumn(Modifier.heightIn(min = 160.dp, max = 620.dp)) {
                        itemsIndexed(filteredTracks) { _, track ->
                            Row(
                                Modifier.fillMaxWidth().clickable { lifecycleScope.launch { playLibraryTracks(listOf(track)) } }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val artwork = track.artwork
                                val cover = remember(artwork) { artwork?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
                                if (cover != null) Image(cover, contentDescription = null, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
                                else Box(Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF292B2E)), contentAlignment = Alignment.Center) { Text("♫", color = Color.White) }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(track.title.ifBlank { track.displayName }, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Metadatos no disponibles" }, color = Color(0xFFAAA69D), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            HorizontalDivider(color = Color(0xFF292B2F))
                        }
                    }
                }
            }
            }
        }
    }

    private suspend fun readAudioTags(uri: Uri): AudioTags = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(this@MainActivity, uri)
            fun value(key: Int): String = retriever.extractMetadata(key).orEmpty()
            val picture = retriever.embeddedPicture
            val flacComments = runCatching {
                contentResolver.openInputStream(uri)?.use { FlacVorbisCommentReader.readComments(it) } ?: emptyMap()
            }.getOrDefault(emptyMap())
            AudioTags(
                title = value(MediaMetadataRetriever.METADATA_KEY_TITLE).ifBlank { queryDisplayName(uri) ?: "Audio" },
                artist = value(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = value(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = value(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                year = value(MediaMetadataRetriever.METADATA_KEY_YEAR).ifBlank { value(MediaMetadataRetriever.METADATA_KEY_DATE).take(4) },
                track = value(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER),
                disc = value(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER),
                composer = value(MediaMetadataRetriever.METADATA_KEY_COMPOSER),
                genre = value(MediaMetadataRetriever.METADATA_KEY_GENRE),
                bitrate = value(MediaMetadataRetriever.METADATA_KEY_BITRATE),
                sampleRate = if (android.os.Build.VERSION.SDK_INT >= 31) value(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE) else "",
                bitsPerSample = if (android.os.Build.VERSION.SDK_INT >= 31) value(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE) else "",
                duration = value(MediaMetadataRetriever.METADATA_KEY_DURATION),
                lyrics = FlacVorbisCommentReader.lyricsFromComments(flacComments),
                replayGainTrackDb = FlacVorbisCommentReader.replayGainTrackDb(flacComments),
                artwork = picture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            )
        } catch (_: Exception) {
            AudioTags(queryDisplayName(uri) ?: "Audio", "", "", "", "", "", "", "", "", "", "", "", "", "", null, null)
        } finally { retriever.release() }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    private fun formatTime(ms: Long): String {
        val seconds = (ms.coerceAtLeast(0L) / 1000L)
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }
}
