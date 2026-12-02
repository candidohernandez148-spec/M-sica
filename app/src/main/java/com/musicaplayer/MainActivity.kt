package com.musicaplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.PlaybackException
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.sharedElement
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.res.painterResource
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.flow.collect
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.musicaplayer.ui.theme.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class MusicNavigationSnapshot(
    val activeTab: String,
    val section: String,
    val selectedAlbum: Pair<String, String>?,
    val selectedArtist: String?,
    val selectedGenre: String?,
    val selectedFolder: String?,
    val query: String,
    val showPlayer: Boolean
)

class MainActivity : ComponentActivity() {
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var connectedController by mutableStateOf<MediaController?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(11, 13, 14)
        window.navigationBarColor = android.graphics.Color.rgb(11, 13, 14)
        val token = SessionToken(this, ComponentName(this, MusicaPlaybackService::class.java))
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
                    primary = MusicaColors.accent,
                    onPrimary = MusicaColors.background,
                    background = MusicaColors.background,
                    surface = MusicaColors.surface,
                    surfaceVariant = MusicaColors.elevated,
                    onSurface = MusicaColors.text,
                    onSurfaceVariant = MusicaColors.secondary
                )
            ) {
                val player = connectedController
                if (player == null) {
                    Box(Modifier.fillMaxSize().background(MusicaColors.background), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MusicaColors.accent)
                    }
                } else MusicaMusicApp(player)
            }
        }
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        connectedController = null
        super.onDestroy()
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MusicaMusicApp(player: MediaController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val library = remember(context) { LocalMusicLibrary(context) }
    val scope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }
    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var tracks by remember { mutableStateOf<List<LocalMusicTrack>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf("Selecciona una carpeta de música para comenzar") }
    var showPlayer by remember { mutableStateOf(false) }
    var activeTrackUri by remember { mutableStateOf(player.currentMediaItem?.localConfiguration?.uri?.toString()) }
    var showQueue by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var isPreparing by remember { mutableStateOf(false) }
    var currentTitle by remember { mutableStateOf(player.mediaMetadata.title?.toString() ?: "Nada reproduciéndose") }
    var currentArtist by remember { mutableStateOf(player.mediaMetadata.artist?.toString() ?: "Tu música local") }
    var position by remember { mutableFloatStateOf(0f) }
    var duration by remember { mutableFloatStateOf(0f) }
    var queueVersion by remember { mutableStateOf(0) }
    var shuffleEnabled by remember { mutableStateOf(player.shuffleModeEnabled) }
    var section by remember { mutableStateOf("Pistas") }
    var activeTab by remember { mutableStateOf("Inicio") }
    var query by remember { mutableStateOf("") }
    val navigationHistory = remember { mutableStateListOf<MusicNavigationSnapshot>() }
    var selectedAlbum by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var selectedGenre by remember { mutableStateOf<String?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var folderToDelete by remember { mutableStateOf<String?>(null) }
    var deletingFolder by remember { mutableStateOf(false) }
    var folderDeleteError by remember { mutableStateOf<String?>(null) }
    var favoriteUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dailyPlaylists by remember { mutableStateOf<List<DailyPlaylistMix>>(emptyList()) }
    var playbackPreferences by remember { mutableStateOf(PlaybackPreferences()) }
    var editingTrack by remember { mutableStateOf<LocalMusicTrack?>(null) }
    var editTitle by remember { mutableStateOf("") }
    var editArtist by remember { mutableStateOf("") }
    var editAlbum by remember { mutableStateOf("") }
    var editGenre by remember { mutableStateOf("") }
    var metadataSaveError by remember { mutableStateOf<String?>(null) }
    var crashReport by remember { mutableStateOf(CrashReporter.read(context)) }
    var showCrashReport by remember { mutableStateOf(crashReport != null) }

    val deviceAudioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch {
            scanning = true
            scanMessage = "Buscando canciones en el teléfono y la tarjeta SD…"
            try {
                tracks = library.scanDeviceStorage()
                scanMessage = "${tracks.size} pistas en tu biblioteca"
            } catch (_: Exception) {
                scanMessage = "No se pudo completar la búsqueda; conservamos tu biblioteca anterior"
                tracks = library.cachedTracks()
            } finally {
                scanning = false
            }
        } else {
            scanMessage = "Sin permiso de audio no se puede buscar automáticamente. Tus canciones guardadas siguen disponibles."
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        if (ContextCompat.checkSelfPermission(context, audioPermission) != PackageManager.PERMISSION_GRANTED) {
            deviceAudioPermissionLauncher.launch(audioPermission)
        }
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (ContextCompat.checkSelfPermission(context, audioPermission) != PackageManager.PERMISSION_GRANTED) {
            deviceAudioPermissionLauncher.launch(audioPermission)
        }
    }

    var pendingUpdateFile by remember { mutableStateOf(AppUpdateInstaller.pendingFile(context)) }
    var showAppUpdateDialog by remember { mutableStateOf(false) }
    var showUpdateCheckDialog by remember { mutableStateOf(false) }
    var updateCheckMessage by remember { mutableStateOf("Buscando actualizaciones…") }
    var checkingUpdates by remember { mutableStateOf(false) }
    var showRepositoryPage by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(120) {
            val downloaded = AppUpdateInstaller.pendingFile(context)
            if (downloaded != null) {
                pendingUpdateFile = downloaded
                showAppUpdateDialog = true
                return@LaunchedEffect
            }
            delay(15_000)
        }
    }

    fun playTrack(track: LocalMusicTrack) {
        val index = tracks.indexOfFirst { it.uri == track.uri }
        if (index < 0) return
        activeTrackUri = track.uri.toString()
        currentTitle = track.title
        currentArtist = track.artist
        position = 0f
        duration = track.durationMs.toFloat().coerceAtLeast(0f)
        isPreparing = true
        ListeningHistory.record(context, track)
        player.setMediaItems(tracks.map { it.mediaItem }, index, 0L)
        player.prepare()
        player.play()
    }

    fun shuffleTracks(selection: List<LocalMusicTrack>) {
        if (selection.isEmpty()) return
        val startIndex = ShuffleQueueOrder.randomStartIndex(selection.size) ?: return
        val firstTrack = selection[startIndex]
        activeTrackUri = firstTrack.uri.toString()
        currentTitle = firstTrack.title
        currentArtist = firstTrack.artist
        position = 0f
        duration = firstTrack.durationMs.toFloat().coerceAtLeast(0f)
        isPreparing = true
        ListeningHistory.record(context, firstTrack)
        player.setMediaItems(selection.map { it.mediaItem }, startIndex, 0L)
        player.shuffleModeEnabled = true
        player.prepare()
        player.play()
    }

    fun scan(uri: Uri) {
        scope.launch {
            scanning = true
            scanMessage = "Comprobando canciones nuevas y cambios…"
            try {
                val cachedBeforeScan = tracks.ifEmpty {
                    runCatching { library.cachedTracks() }.getOrDefault(emptyList())
                }
                val found = library.scan(uri)
                tracks = preserveCachedTracksOnEmptyScan(found, cachedBeforeScan)
                scanMessage = when {
                    found.isNotEmpty() -> "${tracks.size} pistas en tu biblioteca"
                    cachedBeforeScan.isNotEmpty() ->
                        "La carpeta no respondió; conservamos tus ${cachedBeforeScan.size} canciones guardadas"
                    else -> "No se encontraron archivos compatibles en esta carpeta"
                }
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

    fun pushNavigationState() {
        navigationHistory.add(
            MusicNavigationSnapshot(
                activeTab = activeTab,
                section = section,
                selectedAlbum = selectedAlbum,
                selectedArtist = selectedArtist,
                selectedGenre = selectedGenre,
                selectedFolder = selectedFolder,
                query = query,
                showPlayer = showPlayer
            )
        )
    }

    fun openArtist(artistName: String) {
        if (artistName.isBlank()) return
        pushNavigationState()
        showPlayer = false
        showQueue = false
        selectedAlbum = null
        selectedGenre = null
        selectedFolder = null
        selectedArtist = artistName
    }

    fun navigateBack(): Boolean {
        keyboardController?.hide()
        if (showRepositoryPage) {
            showRepositoryPage = false
            return true
        }
        if (showPlayer) {
            if (showQueue) showQueue = false else showPlayer = false
            return true
        }
        if (navigationHistory.isNotEmpty()) {
            val previous = navigationHistory.removeAt(navigationHistory.lastIndex)
            activeTab = previous.activeTab
            section = previous.section
            selectedAlbum = previous.selectedAlbum
            selectedArtist = previous.selectedArtist
            selectedGenre = previous.selectedGenre
            selectedFolder = previous.selectedFolder
            query = previous.query
            showPlayer = previous.showPlayer
            showQueue = false
            return true
        }
        if (selectedAlbum != null || selectedArtist != null || selectedGenre != null || selectedFolder != null) {
            selectedAlbum = null
            selectedArtist = null
            selectedGenre = null
            selectedFolder = null
            return true
        }
        val rootSection = when (activeTab) {
            "Biblioteca" -> "Biblioteca"
            "Repositorio" -> "Carpetas"
            else -> "Pistas"
        }
        if (section != rootSection) {
            section = rootSection
            return true
        }
        if (activeTab != "Inicio") {
            activeTab = "Inicio"
            section = "Pistas"
            query = ""
            return true
        }
        return false
    }

    BackHandler(
        enabled = showRepositoryPage || showPlayer || navigationHistory.isNotEmpty() || selectedAlbum != null || selectedArtist != null || selectedGenre != null || selectedFolder != null ||
            section != when (activeTab) {
                "Biblioteca" -> "Biblioteca"
                "Repositorio" -> "Carpetas"
                else -> "Pistas"
            } || activeTab != "Inicio"
    ) {
        navigateBack()
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val permissionPersisted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                context.contentResolver.persistedUriPermissions.any {
                    it.uri == uri && it.isReadPermission
                }
            }.getOrDefault(false)
            if (permissionPersisted) {
                library.rememberTree(uri)
                MusicLibraryScanScheduler.ensureScheduled(context)
                scan(uri)
            } else {
                scanMessage = "Android no conservó el permiso de esta carpeta. Vuelve a seleccionarla y acepta el acceso."
            }
        }
    }

    LaunchedEffect(context) {
        PlaybackSettings.observe(context).collect { playbackPreferences = it }
    }

    LaunchedEffect(Unit) {
        MusicLibraryScanScheduler.ensureScheduled(context)
        favoriteUris = runCatching { library.collections.favoriteUris().toSet() }
            .getOrDefault(emptySet())

        val cached = runCatching { library.cachedTracks() }.getOrDefault(emptyList())
        if (cached.isNotEmpty()) {
            tracks = cached
            scanMessage = "${cached.size} pistas en tu biblioteca"
            scope.launch {
                runCatching { library.enrichCachedMetadata { tracks = library.cachedTracks() } }
                val refreshed = runCatching { library.cachedTracks() }.getOrDefault(emptyList())
                if (refreshed.isNotEmpty()) tracks = refreshed
            }
        }

        val hasAudioPermission = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
        if (hasAudioPermission) {
            runCatching {
                val deviceTracks = library.scanDeviceStorage()
                if (deviceTracks.isNotEmpty()) tracks = deviceTracks
                scanMessage = "${tracks.size} pistas en tu biblioteca"
            }
        }

        val savedTreeUri = library.savedTreeUri()
        val hasSavedTreeGrant = savedTreeUri != null &&
            context.contentResolver.persistedUriPermissions.any {
                it.uri == savedTreeUri && it.isReadPermission
            }
        if (savedTreeUri != null && hasSavedTreeGrant) {
            MusicLibraryScanScheduler.ensureScheduled(context)
            scan(savedTreeUri)
        } else if (savedTreeUri != null) {
            scanMessage = "La carpeta guardada no está disponible. Conservamos tu biblioteca; vuelve a elegirla para recuperar el acceso."
        } else if (cached.isEmpty()) {
            scanMessage = "Selecciona tu carpeta de música para crear la biblioteca local"
        }
    }

    LaunchedEffect(tracks, favoriteUris) {
        if (tracks.isEmpty()) {
            dailyPlaylists = emptyList()
        } else {
            val dateKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val fingerprint = tracks.map { it.uri.toString() }.sorted().joinToString("|").hashCode().toString()
            val preferences = context.getSharedPreferences("mornye_daily_recommendations", android.content.Context.MODE_PRIVATE)
            val storedDate = preferences.getString("date", null)
            val storedFingerprint = preferences.getString("fingerprint", null)
            val listeningHistory = ListeningHistory.read(context)
            val historyFingerprint = listeningHistory.entries
                .sortedBy { it.key }
                .joinToString("|") { "${it.key}:${it.value.playCount}:${it.value.lastPlayedAt}" }
                .hashCode().toString()
            val mixes = DailyPlaylistRecommendations.create(tracks, dateKey, listeningHistory, favoriteUris)
            val prefix = "Música Daily - "
            val existing = runCatching { library.collections.playlists() }.getOrDefault(emptyList())
            val favoriteFingerprint = favoriteUris.sorted().joinToString("|").hashCode().toString()
            val storedHistoryFingerprint = preferences.getString("historyFingerprint", null)
            val storedFavoriteFingerprint = preferences.getString("favoriteFingerprint", null)
            val isCurrent = storedDate == dateKey && storedFingerprint == fingerprint &&
                storedHistoryFingerprint == historyFingerprint &&
                storedFavoriteFingerprint == favoriteFingerprint &&
                mixes.all { mix -> existing.any { it.name == "$prefix$dateKey - ${mix.key}" } }
            if (isCurrent) {
                dailyPlaylists = mixes.mapNotNull { mix ->
                    val playlist = existing.firstOrNull { it.name == "$prefix$dateKey - ${mix.key}" } ?: return@mapNotNull null
                    val uris = runCatching { library.collections.playlistTrackUris(playlist.id) }.getOrDefault(emptyList()).toSet()
                    mix.copy(tracks = mix.tracks.filter { it.uri.toString() in uris })
                }.filter { it.tracks.isNotEmpty() }
            } else {
                existing.filter { it.name.startsWith(prefix) }.forEach { old ->
                    runCatching { library.collections.deletePlaylist(old.id) }
                }
                val created = mutableListOf<DailyPlaylistMix>()
                mixes.forEach { mix ->
                    runCatching {
                        val id = library.collections.createPlaylist("$prefix$dateKey - ${mix.key}")
                        mix.tracks.forEach { track -> library.collections.addTrack(id, track.uri.toString()) }
                        created += mix
                    }
                }
                dailyPlaylists = created
                preferences.edit()
                    .putString("date", dateKey)
                    .putString("fingerprint", fingerprint)
                    .putString("historyFingerprint", historyFingerprint)
                    .putString("favoriteFingerprint", favoriteFingerprint)
                    .apply()
            }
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
            override fun onShuffleModeEnabledChanged(enabled: Boolean) { shuffleEnabled = enabled }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                activeTrackUri = mediaItem?.localConfiguration?.uri?.toString()
                val transitionedUri = activeTrackUri
                tracks.firstOrNull { it.uri.toString() == transitionedUri }?.let { ListeningHistory.record(context, it) }
                syncCurrentMetadata(mediaItem)
                position = 0f
                duration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            }
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                syncCurrentMetadata(player.currentMediaItem)
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                isPreparing = playbackState == Player.STATE_BUFFERING
                duration = player.duration.takeIf { it > 0 }?.toFloat() ?: duration
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                queueVersion++
                activeTrackUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
                syncCurrentMetadata(player.currentMediaItem)
            }
            override fun onPlayerError(error: PlaybackException) {
                isPreparing = false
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
            if (player.isPlaying) {
                val nextPosition = player.currentPosition.coerceAtLeast(0).toFloat()
                if (position != nextPosition) position = nextPosition
            }
            val nextDuration = player.duration.takeIf { it > 0 }?.toFloat() ?: 0f
            if (duration != nextDuration) duration = nextDuration
            delay(100)
        }
    }

    val currentMediaUri = activeTrackUri ?: player.currentMediaItem?.localConfiguration?.uri?.toString()
    val currentTrack = remember(tracks, currentMediaUri) {
        tracks.firstOrNull { it.uri.toString() == currentMediaUri }
    }
    val currentLyrics = currentTrack?.lyrics
    val currentArtworkBytes by produceState<ByteArray?>(
        initialValue = player.mediaMetadata.artworkData,
        currentTrack?.uri?.toString()
    ) {
        value = currentTrack?.uri?.toString()?.let { library.artworkFor(it) }
            ?: player.mediaMetadata.artworkData
    }

    SharedTransitionLayout {
    AnimatedVisibility(
        visible = showPlayer,
        enter = fadeIn(Motion.defaultTween()) + slideInVertically(initialOffsetY = { it / 10 }, animationSpec = Motion.defaultTween()),
        exit = fadeOut(Motion.defaultTween()) + slideOutVertically(targetOffsetY = { it / 10 }, animationSpec = Motion.defaultTween())
    ) {
        MusicaNowPlayingReference(
            player = player,
            hazeState = hazeState,
            sharedTransitionScope = this@SharedTransitionLayout,
            animatedVisibilityScope = this,
            lyrics = currentLyrics,
            lyricsOffsetMs = playbackPreferences.lyricsOffsetMs,
            title = currentTitle,
            artist = currentArtist,
            artworkBytes = currentArtworkBytes,
            position = position,
            duration = duration,
            audioFormat = currentTrack?.codec?.substringAfter('/')?.uppercase()
                ?: currentTrack?.uri?.lastPathSegment?.substringAfterLast('.', "")?.uppercase()?.takeIf { it.isNotBlank() }
                ?: "FORMATO DESCONOCIDO",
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
            onArtistClick = { openArtist(currentTrack?.albumArtist?.takeIf { it.isNotBlank() } ?: currentTrack?.artist?.takeIf { it.isNotBlank() } ?: currentArtist) },
            showQueue = showQueue,
            queueVersion = queueVersion,
            onQueue = { showQueue = !showQueue },
            onBack = { showQueue = false; showPlayer = false }
        )
    }

    val visibleTracks = remember(tracks, query) {
        val normalizedQuery = query.trim()
        if (normalizedQuery.isBlank()) {
            tracks
        } else {
            tracks.asSequence()
                .filter { track ->
                    listOfNotNull(
                        track.title, track.artist, track.album, track.albumArtist,
                        track.genre, track.year, track.composer, track.lyricist,
                        track.publisher, track.codec, track.lyrics
                    ).any { value -> value.contains(normalizedQuery, ignoreCase = true) }
                }
                .sortedWith(
                    compareBy<LocalMusicTrack> {
                        when {
                            it.title.startsWith(normalizedQuery, ignoreCase = true) -> 0
                            it.artist.startsWith(normalizedQuery, ignoreCase = true) -> 1
                            it.album.startsWith(normalizedQuery, ignoreCase = true) -> 2
                            else -> 3
                        }
                    }.thenBy { it.title.lowercase() }
                )
                .toList()
        }
    }
    val albums = remember(visibleTracks) {
        visibleTracks.groupBy { it.album to (it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist) }
            .entries.sortedBy { it.key.first.lowercase() }
    }
    val artists = remember(visibleTracks) {
        visibleTracks.groupBy { it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist }
            .entries.sortedBy { it.key.lowercase() }
    }
    val genres = remember(visibleTracks) {
        visibleTracks.groupBy { it.genre?.trim()?.takeIf { value -> value.isNotEmpty() } ?: "Sin género" }
            .entries.sortedBy { it.key.lowercase() }
    }
    val artistAlbums = remember(tracks, selectedArtist) {
        selectedArtist?.let { artistName ->
            tracks.filter {
                (it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist)
                    .equals(artistName, ignoreCase = true)
            }.groupBy { it.album to (it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist) }
                .entries.sortedBy { it.key.first.lowercase() }
        }.orEmpty()
    }
    val folders = remember(visibleTracks) {
        visibleTracks.groupBy { it.folderPath }.entries.sortedBy { it.key.lowercase() }
    }
    val duplicateGroups = remember(tracks) {
        DuplicateTrackDetector.findGroups(tracks.map {
            DuplicateCandidate(it.uri.toString(), it.title, it.artist, it.durationMs)
        })
    }

    AnimatedVisibility(
        visible = !showPlayer,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160))
    ) {
    Column(Modifier.fillMaxSize().edgeSwipeToBack(navigationHistory.size to Triple(activeTab, section, listOf(selectedAlbum, selectedArtist, selectedGenre, selectedFolder))) { navigateBack() }.background(Brush.verticalGradient(listOf(Color(0xFF1B1C1D), MusicaColors.background, Color(0xFF0B0C0E)))).hazeSource(hazeState).padding(horizontal = if (activeTab == "Buscar") 16.dp else 20.dp).padding(top = if (activeTab == "Buscar") 8.dp else 0.dp)) {
        if (activeTab == "Inicio") {
        Row(
            Modifier.fillMaxWidth().padding(
                top = if (activeTab == "Buscar") 1.dp else 6.dp,
                bottom = if (activeTab == "Buscar") 1.dp else 8.dp
            ),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicaGlassSurface(
                color = MusicaColors.surface.copy(alpha = 0.88f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(if (activeTab == "Buscar") 32.dp else 42.dp).clickable(enabled = !checkingUpdates) {
                    checkingUpdates = true
                    updateCheckMessage = "Buscando actualizaciones…"
                    showUpdateCheckDialog = true
                    scope.launch {
                        val result = AppUpdateScheduler.checkNow(context)
                        pendingUpdateFile = AppUpdateInstaller.pendingFile(context)
                        checkingUpdates = false
                        if (pendingUpdateFile != null) {
                            showUpdateCheckDialog = false
                            showAppUpdateDialog = true
                        } else {
                            updateCheckMessage = result
                        }
                    }
                }
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (checkingUpdates) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = MusicaColors.accent, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Buscar actualizaciones", tint = MusicaColors.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.width(if (activeTab == "Buscar") 4.dp else 8.dp))
            MusicaGlassSurface(
                color = MusicaColors.surface.copy(alpha = 0.88f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(if (activeTab == "Buscar") 32.dp else 42.dp).clickable { showRepositoryPage = true }
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = "Información de Música y repositorio",
                        tint = MusicaColors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

        }
        }
        if (tracks.isNotEmpty() && activeTab == "Buscar") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth()
                    .height(if (activeTab == "Buscar") 64.dp else 50.dp)
                    .focusRequester(searchFocusRequester),
                singleLine = true,
                placeholder = { Text("Buscar en tu música") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                shape = RoundedCornerShape(if (activeTab == "Buscar") 12.dp else 14.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MusicaColors.text,
                    unfocusedTextColor = MusicaColors.text,
                    focusedContainerColor = MusicaColors.surface,
                    unfocusedContainerColor = MusicaColors.surface,
                    focusedBorderColor = MusicaColors.accent,
                    unfocusedBorderColor = MusicaColors.divider,
                    focusedLeadingIconColor = MusicaColors.accent,
                    unfocusedLeadingIconColor = MusicaColors.secondary,
                    cursorColor = MusicaColors.accent
                )
            )
        }
        if (activeTab == "Inicio" && selectedAlbum == null && selectedFolder == null) {
            if (tracks.isEmpty()) {
                MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (scanning) CircularProgressIndicator(color = MusicaColors.accent)
                        else Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(48.dp))
                        Text(if (scanning) "Preparando tu biblioteca" else "Tu música empieza aquí", color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))
                        Text(scanMessage, color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp)) {
                            Text("Recomendadas para ti", color = MusicaColors.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("Playlists creadas por Música · se renuevan cada día", color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                        }
                    }
                    if (dailyPlaylists.isEmpty()) {
                        item {
                            MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp)
                                    Text("Preparando tus selecciones diarias…", color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
                                }
                            }
                        }
                    }
                    items(dailyPlaylists, key = { it.key }) { mix ->
                        val first = mix.tracks.firstOrNull()
                        MusicaGlassSurface(
                            color = MusicaColors.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                val playable = mix.tracks.filter { track -> tracks.any { it.uri == track.uri } }
                                if (playable.isNotEmpty()) {
                                    activeTrackUri = playable.first().uri.toString()
                                    currentTitle = playable.first().title
                                    currentArtist = playable.first().artist
                                    position = 0f
                                    duration = playable.first().durationMs.toFloat().coerceAtLeast(0f)
                                    isPreparing = true
                                    player.setMediaItems(playable.map { it.mediaItem }, 0, 0L)
                                    player.prepare()
                                    player.play()
                                }
                            }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (first != null) {
                                    MusicaTrackArtwork(first.uri.toString(), Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)))
                                } else {
                                    Box(Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)).background(MusicaColors.elevated), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent)
                                    }
                                }
                                Column(Modifier.weight(1f).padding(start = 13.dp, end = 8.dp)) {
                                    Text(mix.title, color = MusicaColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(mix.subtitle, color = MusicaColors.secondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                                    Text("${mix.tracks.size} canciones", color = MusicaColors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 5.dp))
                                }
                                Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir playlist", tint = MusicaColors.accent, modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                }
            }
        } else {
        MusicaSectionHeader(
            title = selectedFolder?.ifBlank { "Carpeta raíz" } ?: selectedAlbum?.first ?: if (section == "Biblioteca") "Explorar biblioteca" else section,
            action = if (section != "Biblioteca" && selectedAlbum == null && tracks.isNotEmpty()) "${tracks.size} pistas" else null,
            compact = activeTab == "Buscar"
        )
        if (scanning) {
            MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp)
                    Text(scanMessage, color = MusicaColors.secondary, modifier = Modifier.padding(start = 14.dp))
                }
            }
        } else if (tracks.isEmpty()) {
            MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(42.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Tu biblioteca empieza aquí", color = MusicaColors.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(scanMessage, color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        } else if (selectedAlbum != null) {
            Row(Modifier.fillMaxWidth().clickable { navigateBack() }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Volver a álbumes", tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                Text("Todos los álbumes", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            val albumTracks = tracks.filter {
                it.album == selectedAlbum!!.first &&
                    (it.albumArtist?.takeIf(String::isNotBlank) ?: it.artist) == selectedAlbum!!.second
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(albumTracks, key = { it.uri.toString() }) { track ->
                    MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                        scope.launch {
                            val next = track.uri.toString() !in favoriteUris
                            library.collections.setFavorite(track.uri.toString(), next)
                            favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                        }
                    }) {
                        playTrack(track)
                    }
                }
            }
        } else if (selectedArtist != null) {
            Row(Modifier.fillMaxWidth().clickable { navigateBack() }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Volver a artistas", tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                Text("Todos los artistas", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            val artistRepresentative = artistAlbums.firstOrNull()?.value?.firstOrNull()
            MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (artistRepresentative != null) {
                        MusicaTrackArtwork(artistRepresentative.uri.toString(), Modifier.size(104.dp), RoundedCornerShape(16.dp), maxDecodeDimension = 512)
                    } else {
                        Box(Modifier.size(104.dp).clip(RoundedCornerShape(16.dp)).background(MusicaColors.elevated), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(42.dp))
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("ARTISTA", color = MusicaColors.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                        Text(selectedArtist!!, color = MusicaColors.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        Text("${artistAlbums.size} álbumes · ${artistAlbums.sumOf { it.value.size }} canciones", color = MusicaColors.secondary, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
                    }
                }
            }
            if (artistAlbums.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { shuffleTracks(artistAlbums.flatMap { it.value }) }) {
                        Icon(Icons.Default.Shuffle, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                        Text("Aleatorio", color = MusicaColors.accent, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            if (artistAlbums.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Este artista todavía no tiene álbumes en la biblioteca.", color = MusicaColors.secondary, fontSize = 13.sp)
                }
            } else {
                LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    gridItems(artistAlbums, key = { it.key.toString() }) { album ->
                        val first = album.value.first()
                        Column(Modifier.clickable { pushNavigationState(); selectedAlbum = album.key }) {
                            MusicaTrackArtwork(first.uri.toString(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(16.dp), maxDecodeDimension = 512)
                            Text(album.key.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            Text("${album.value.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        } else if (selectedFolder != null) {
            Row(Modifier.fillMaxWidth().clickable { selectedFolder = null }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Volver a carpetas", tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                Text("Todas las carpetas", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            val folderTracks = visibleTracks.filter { it.folderPath == selectedFolder || it.folderPath.startsWith("$selectedFolder/") }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(folderTracks, key = { it.uri.toString() }) { track ->
                    MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                        scope.launch {
                            val next = track.uri.toString() !in favoriteUris
                            library.collections.setFavorite(track.uri.toString(), next)
                            favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                        }
                    }) {
                        playTrack(track)
                    }
                }
            }
        } else if (selectedGenre != null) {
            Row(Modifier.fillMaxWidth().clickable { navigateBack() }.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Volver a géneros", tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                Text("Todos los géneros", color = MusicaColors.accent, modifier = Modifier.padding(start = 8.dp), fontSize = 13.sp)
            }
            val genreTracks = visibleTracks.filter { (it.genre?.trim()?.takeIf { value -> value.isNotEmpty() } ?: "Sin género") == selectedGenre }
            Text(selectedGenre!!, color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(genreTracks, key = { it.uri.toString() }) { track ->
                    MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                        scope.launch {
                            val next = track.uri.toString() !in favoriteUris
                            library.collections.setFavorite(track.uri.toString(), next)
                            favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                        }
                    }) { playTrack(track) }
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
                        MusicaGlassSurface(
                            color = MusicaColors.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth().clickable {
                                pushNavigationState()
                                section = item.second.first
                                selectedAlbum = null
                                selectedArtist = null
                                selectedGenre = null
                                selectedFolder = null
                            }
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                val categoryIcon = when (item.first) {
                                    "Canciones" -> Icons.Default.MusicNote
                                    "Álbumes" -> Icons.Default.Album
                                    "Artistas" -> Icons.Default.Person
                                    "Géneros" -> Icons.Default.Category
                                    "Favoritos" -> Icons.Default.Favorite
                                    "Listas" -> Icons.Default.MusicNote
                                    "Duplicados" -> Icons.Default.ContentCopy
                                    else -> Icons.Default.Edit
                                }
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MusicaColors.elevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(categoryIcon, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(22.dp))
                                }
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text(item.first, color = MusicaColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(item.second.second, color = MusicaColors.secondary, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = "Abrir categoría", tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            "Carpetas" -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(folders, key = { it.key }) { folder ->
                        MusicaGlassSurface(
                            color = MusicaColors.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clickable { pushNavigationState(); selectedFolder = folder.key }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(24.dp))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(folder.key.ifBlank { "Carpeta raíz" }, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${folder.value.size} pistas", color = MusicaColors.secondary, fontSize = 12.sp)
                                }
                                IconButton(
                                    onClick = { folderDeleteError = null; folderToDelete = folder.key },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Eliminar carpeta de la aplicación",
                                        tint = MusicaColors.secondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = "Abrir carpeta", tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            "Favoritos" -> {
                val favorites = visibleTracks.filter { it.uri.toString() in favoriteUris }
                if (favorites.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Todavía no tienes canciones favoritas. Usa el corazón de una canción para guardarla aquí.", color = MusicaColors.secondary, fontSize = 13.sp)
                    }
                } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(favorites, key = { it.uri.toString() }) { track ->
                        MusicaTrackRow(track, isFavorite = true, onFavorite = {
                            scope.launch {
                                library.collections.setFavorite(track.uri.toString(), false)
                                favoriteUris = favoriteUris - track.uri.toString()
                            }
                        }) {
                            playTrack(track)
                        }
                    }
                }
            }
            "Metadatos" -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(visibleTracks, key = { it.uri.toString() }) { track ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicaTrackArtwork(track.uri.toString(), Modifier.size(48.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(track.title, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${track.artist} · ${track.album}", color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                editingTrack = track
                                editTitle = track.title
                                editArtist = track.artist
                                editAlbum = track.album
                                editGenre = track.genre.orEmpty()
                                metadataSaveError = null
                            }) { Icon(Icons.Default.Edit, contentDescription = "Editar metadatos", tint = MusicaColors.accent) }
                        }
                    }
                }
            }
            "Duplicados" -> {
                if (duplicateGroups.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.LibraryMusic, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(38.dp))
                            Text("No se encontraron duplicados probables", color = MusicaColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                            Text("La revisión compara título, artista y duración. No elimina archivos.", color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        item {
                            Text("${duplicateGroups.size} grupos para revisar · Sin eliminación automática", color = MusicaColors.secondary, fontSize = 12.sp)
                        }
                        items(duplicateGroups, key = { it.key + it.tracks.first().uri }) { group ->
                            MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(group.tracks.first().title, color = MusicaColors.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(group.tracks.first().artist, color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp))
                                    group.tracks.forEach { candidate ->
                                        val track = tracks.firstOrNull { it.uri.toString() == candidate.uri }
                                        if (track != null) {
                                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(track.folderPath.ifBlank { "Carpeta raíz" }, color = MusicaColors.secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(formatTime(track.durationMs.toFloat()), color = MusicaColors.text, fontSize = 12.sp)
                                                }
                                                IconButton(onClick = {
                                                    playTrack(track)
                                                }) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Reproducir para revisar", tint = MusicaColors.accent)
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
            "Géneros" -> {
                if (genres.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No hay géneros en los metadatos de tus canciones.", color = MusicaColors.secondary, fontSize = 13.sp)
                    }
                } else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(genres, key = { it.key }) { genre ->
                        MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable { pushNavigationState(); selectedGenre = genre.key }) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Category, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(24.dp))
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(genre.key, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${genre.value.size} canciones", color = MusicaColors.secondary, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = "Abrir género", tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            "Listas" -> {
                MusicaPlaylistsScreen(
                    tracks = tracks,
                    collections = library.collections,
                    modifier = Modifier.weight(1f),
                    onPlay = { track ->
                        playTrack(track)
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
                        Column(Modifier.clickable { pushNavigationState(); selectedAlbum = album.key }) {
                            MusicaTrackArtwork(first.uri.toString(), Modifier.fillMaxWidth().aspectRatio(1f), RoundedCornerShape(16.dp), maxDecodeDimension = 512)
                            Text(album.key.first, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                            Text(album.key.second, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            "Artistas" -> {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(artists, key = { it.key }) { artist ->
                        val first = artist.value.first()
                        Row(Modifier.fillMaxWidth().clickable { pushNavigationState(); selectedArtist = artist.key }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicaTrackArtwork(first.uri.toString(), Modifier.size(58.dp), RoundedCornerShape(18.dp), maxDecodeDimension = 384)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(artist.key, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text("${artist.value.map { it.album }.distinct().size} álbumes · ${artist.value.size} pistas", color = MusicaColors.secondary, fontSize = 12.sp)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = "Ver álbumes de ${artist.key}", tint = MusicaColors.secondary, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }
            else -> {
                if (section == "Pistas" && tracks.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(bottom = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { shuffleTracks(tracks) }) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(18.dp))
                            Text("Reproducir aleatorio", color = MusicaColors.accent, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(visibleTracks, key = { it.uri.toString() }) { track ->
                        MusicaTrackRow(track, isFavorite = track.uri.toString() in favoriteUris, onFavorite = {
                            scope.launch {
                                val next = track.uri.toString() !in favoriteUris
                                library.collections.setFavorite(track.uri.toString(), next)
                                favoriteUris = if (next) favoriteUris + track.uri.toString() else favoriteUris - track.uri.toString()
                            }
                        }) {
                            playTrack(track)
                        }
                    }
                }
            }
        }
        }
        AnimatedVisibility(
            visible = activeTrackUri != null || player.currentMediaItem != null,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 3 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 3 })
        ) {
            val miniVisibilityScope = this
            MusicaGlassSurface(
                color = MusicaColors.surface,
                shape = RoundedCornerShape(18.dp),
                hazeState = hazeState,
                modifier = Modifier.fillMaxWidth()
                    .animateContentSize()
                    .padding(top = 8.dp, bottom = 8.dp)
                    .pointerInput(showPlayer) {
                        var upwardDrag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { upwardDrag = 0f },
                            onVerticalDrag = { change, dragAmount ->
                                upwardDrag += dragAmount
                                if (upwardDrag < -40.dp.toPx()) {
                                    showPlayer = true
                                    change.consume()
                                }
                            },
                            onDragEnd = { upwardDrag = 0f },
                            onDragCancel = { upwardDrag = 0f }
                        )
                    }
                    .clickable { showPlayer = true }
                    .then(with(this@SharedTransitionLayout) {
                        Modifier.sharedElement(
                            state = rememberSharedContentState(key = "playerContainer"),
                            animatedVisibilityScope = miniVisibilityScope,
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
                            targetState = currentArtworkBytes,
                            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(130)) },
                            label = "mini player artwork"
                        ) { artwork ->
                            MusicaArtwork(
                                artwork,
                                Modifier.size(50.dp).clip(RoundedCornerShape(12.dp)).then(with(this@SharedTransitionLayout) {
                                    Modifier.sharedElement(
                                        state = rememberSharedContentState(key = "cover"),
                                        animatedVisibilityScope = miniVisibilityScope,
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
                                targetState = currentTitle,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                                label = "mini player title"
                            ) { title ->
                                Text(
                                    title,
                                    color = MusicaColors.text,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = true,
                                    overflow = TextOverflow.Clip
                                )
                            }
                            Text(
                                currentArtist,
                                color = MusicaColors.secondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { openArtist(currentTrack?.albumArtist?.takeIf { it.isNotBlank() } ?: currentTrack?.artist?.takeIf { it.isNotBlank() } ?: currentArtist) }
                            )
                        }
                        IconButton(
                            onClick = { player.shuffleModeEnabled = !player.shuffleModeEnabled },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.Shuffle,
                                contentDescription = if (shuffleEnabled) "Desactivar reproducción aleatoria" else "Activar reproducción aleatoria",
                                tint = if (shuffleEnabled) MusicaColors.accent else MusicaColors.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { if (player.isPlaying) player.pause() else player.play() },
                            enabled = !isPreparing,
                            modifier = Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)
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
                                    contentDescription = "Reproducir o pausar",
                                    tint = MusicaColors.background,
                                    modifier = Modifier.size(23.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { player.seekToNextMediaItem() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.SkipNext,
                                contentDescription = "Siguiente",
                                tint = MusicaColors.text,
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                    val miniProgress = if (duration > 0f) (position / duration).coerceIn(0f, 1f) else 0f
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(2.dp)
                            .clip(RoundedCornerShape(50)).background(MusicaColors.divider)
                    ) {
                        Box(
                            Modifier.fillMaxWidth(miniProgress).height(2.dp)
                                .clip(RoundedCornerShape(50)).background(MusicaColors.accent)
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                }
            }
        }
        MusicaGlassSurface(
            color = MusicaColors.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp),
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
                    val navTint by animateColorAsState(
                        targetValue = if (selected) MusicaColors.accent else MusicaColors.secondary,
                        label = "navigation tint"
                    )
                    val navSurface by animateColorAsState(
                        targetValue = if (selected) MusicaColors.elevated.copy(alpha = 0.62f) else Color.Transparent,
                        label = "navigation surface"
                    )
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                            .background(navSurface)
                            .clickable {
                                navigationHistory.clear()
                                activeTab = destination
                                selectedAlbum = null
                                selectedArtist = null
                                selectedGenre = null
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
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, contentDescription = label, tint = navTint, modifier = Modifier.size(22.dp))
                        Text(label, color = navTint, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
    }
    }
    folderToDelete?.let { folderPath ->
        val folderTracks = tracks.filter { track ->
            val path = normalizeLibraryFolderPath(track.folderPath)
            val target = normalizeLibraryFolderPath(folderPath)
            path == target || (target.isNotBlank() && path.startsWith("$target/"))
        }
        val folderLabel = folderPath.ifBlank { "Carpeta raíz" }
        AlertDialog(
            onDismissRequest = { if (!deletingFolder) folderToDelete = null },
            containerColor = MusicaColors.surface.copy(alpha = 0.96f),
            tonalElevation = 0.dp,
            title = { Text("Eliminar carpeta de Música") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se quitará «$folderLabel» y sus ${folderTracks.size} canciones de la biblioteca de la aplicación.",
                        color = MusicaColors.text,
                        fontSize = 14.sp
                    )
                    Text(
                        "Los archivos originales de tu dispositivo o unidad externa no se borrarán. La carpeta tampoco volverá a añadirse al actualizar esta biblioteca.",
                        color = MusicaColors.secondary,
                        fontSize = 12.sp
                    )
                    folderDeleteError?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !deletingFolder,
                    onClick = {
                        scope.launch {
                            deletingFolder = true
                            folderDeleteError = null
                            runCatching {
                                val removedUris = library.removeFolderFromLibrary(folderPath)
                                for (index in player.mediaItemCount - 1 downTo 0) {
                                    val queuedUri = player.getMediaItemAt(index)
                                        .localConfiguration?.uri?.toString()
                                    if (queuedUri in removedUris) player.removeMediaItem(index)
                                }
                                tracks = tracks.filterNot { it.uri.toString() in removedUris }
                                favoriteUris = favoriteUris - removedUris
                                if (selectedFolder != null) {
                                    val selectedPath = normalizeLibraryFolderPath(selectedFolder.orEmpty())
                                    val removedPath = normalizeLibraryFolderPath(folderPath)
                                    if (selectedPath == removedPath ||
                                        (removedPath.isNotBlank() && selectedPath.startsWith("$removedPath/"))
                                    ) selectedFolder = null
                                }
                                if (player.mediaItemCount == 0) {
                                    activeTrackUri = null
                                    currentTitle = "Nada reproduciéndose"
                                    currentArtist = "Tu música local"
                                    position = 0f
                                    duration = 0f
                                    isPlaying = false
                                    isPreparing = false
                                } else {
                                    val current = player.currentMediaItem
                                    activeTrackUri = current?.localConfiguration?.uri?.toString()
                                    currentTitle = player.mediaMetadata.title?.toString() ?: "Nada reproduciéndose"
                                    currentArtist = player.mediaMetadata.artist?.toString() ?: "Tu música local"
                                    position = player.currentPosition.toFloat().coerceAtLeast(0f)
                                    duration = player.duration.toFloat().coerceAtLeast(0f)
                                    isPlaying = player.isPlaying
                                }
                                queueVersion++
                                scanMessage = "${tracks.size} pistas en tu biblioteca"
                                folderToDelete = null
                            }.onFailure {
                                folderDeleteError = "No se pudo quitar la carpeta. No se borró ningún archivo; inténtalo de nuevo."
                            }
                            deletingFolder = false
                        }
                    }
                ) {
                    if (deletingFolder) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MusicaColors.background,
                            strokeWidth = 2.dp
                        )
                    } else Text("Eliminar de la app")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !deletingFolder,
                    onClick = { folderToDelete = null }
                ) { Text("Cancelar") }
            }
        )
    }

    editingTrack?.let { selected ->
        AlertDialog(
            onDismissRequest = { editingTrack = null },
            containerColor = MusicaColors.surface.copy(alpha = 0.94f),
            tonalElevation = 0.dp,
            title = { Text("Editar metadatos") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Los cambios se guardan en la biblioteca de la app. El archivo original no se modifica.", color = MusicaColors.secondary, fontSize = 12.sp)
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
            containerColor = MusicaColors.surface.copy(alpha = 0.94f),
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
                        color = MusicaColors.secondary,
                        fontSize = 13.sp
                    )
                    if (report != null) {
                        Text(
                            report.take(6500),
                            color = MusicaColors.text,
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

    if (showRepositoryPage) {
        val versionName = remember(context) {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "No disponible"
        }
        fun openExternal(url: String) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }
        Dialog(
            onDismissRequest = { showRepositoryPage = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF1B1C1D), MusicaColors.background, Color(0xFF0B0C0E))
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 18.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { showRepositoryPage = false }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Volver", tint = MusicaColors.text)
                    }
                    Text(
                        "Acerca de Música",
                        color = MusicaColors.text,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    MusicaGlassSurface(
                        color = MusicaColors.surface,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                Modifier.size(76.dp).clip(RoundedCornerShape(24.dp))
                                    .background(MusicaColors.elevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_launcher_foreground),
                                    contentDescription = "Logo de Música",
                                    modifier = Modifier.fillMaxSize().padding(5.dp)
                                )
                            }
                            Text("Música", color = MusicaColors.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                            Text("Reproductor de música local", color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                            Text("Versión $versionName", color = MusicaColors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                        }
                    }
                    Text(
                        "PROYECTO",
                        color = MusicaColors.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 10.dp)
                    )
                    MusicaGlassSurface(color = MusicaColors.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().clickable { openExternal("https://github.com/candidohernandez148-spec/M-sica") }.padding(horizontal = 16.dp, vertical = 17.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Code, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(22.dp))
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text("Repositorio", color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Consultar el código fuente en GitHub", color = MusicaColors.secondary, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary)
                            }
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(MusicaColors.divider))
                            Row(
                                Modifier.fillMaxWidth().clickable { openExternal("https://github.com/candidohernandez148-spec/M-sica/issues/new") }.padding(horizontal = 16.dp, vertical = 17.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.BugReport, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(22.dp))
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text("Reportar un problema", color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Ayudar a corregir errores de la aplicación", color = MusicaColors.secondary, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary)
                            }
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(MusicaColors.divider))
                            Row(
                                Modifier.fillMaxWidth().clickable { openExternal("https://github.com/candidohernandez148-spec/M-sica/issues/new") }.padding(horizontal = 16.dp, vertical = 17.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(22.dp))
                                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                    Text("Sugerir una mejora", color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Compartir ideas para futuras versiones", color = MusicaColors.secondary, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MusicaColors.secondary)
                            }
                        }
                    }
                    Text(
                        "Música funciona con tu biblioteca local. El repositorio y los enlaces de ayuda se abren en Internet; escuchar tus canciones no requiere conexión.",
                        color = MusicaColors.secondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
                    )
                }
            }
        }
    }

    if (showUpdateCheckDialog && !showCrashReport && !showAppUpdateDialog) {
        AlertDialog(
            onDismissRequest = { if (!checkingUpdates) showUpdateCheckDialog = false },
            containerColor = MusicaColors.surface.copy(alpha = 0.96f),
            tonalElevation = 0.dp,
            title = { Text("Actualizaciones") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (checkingUpdates) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp)
                        Text(updateCheckMessage, color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
                    } else {
                        Text(updateCheckMessage, color = MusicaColors.secondary, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                if (!checkingUpdates) {
                    TextButton(onClick = { showUpdateCheckDialog = false }) { Text("Cerrar") }
                }
            }
        )
    }

    if (showAppUpdateDialog && !showCrashReport) {
        val updateFile = pendingUpdateFile
        if (updateFile != null) {
            AlertDialog(
                onDismissRequest = { showAppUpdateDialog = false },
                containerColor = MusicaColors.surface.copy(alpha = 0.96f),
                tonalElevation = 0.dp,
                title = { Text("Actualización lista") },
                text = {
                    Text(
                        "Música descargó y verificó la versión ${AppUpdateInstaller.pendingVersionName(context)}. Para completar la actualización, Android te pedirá confirmar la instalación. Tu biblioteca y tus carpetas seleccionadas se conservarán.",
                        color = MusicaColors.secondary,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(onClick = { AppUpdateInstaller.install(context, updateFile) }) {
                        Text("Instalar actualización")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAppUpdateDialog = false }) {
                        Text("Más tarde")
                    }
                }
            )
        }
    }

}

@Composable
private fun MusicaTrackRow(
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
fun MusicaLyricsPanel(lyrics: String?, positionMs: Long, lyricsOffsetMs: Long, modifier: Modifier = Modifier) {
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
            Text("Se muestran las letras guardadas dentro de los metadatos FLAC. No se buscan archivos externos.", color = MusicaColors.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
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

internal fun Modifier.edgeSwipeToBack(key: Any?, onBack: () -> Unit): Modifier = pointerInput(key) {
    var startX = 0f
    var dragDistance = 0f
    var triggered = false
    detectHorizontalDragGestures(
        onDragStart = {
            startX = it.x
            dragDistance = 0f
            triggered = false
        },
        onHorizontalDrag = { change, dragAmount ->
            if (!triggered && startX <= 32.dp.toPx() && dragAmount > 0f) {
                dragDistance += dragAmount
                if (dragDistance >= 76.dp.toPx()) {
                    triggered = true
                    change.consume()
                    onBack()
                }
            }
        },
        onDragEnd = {
            startX = 0f
            dragDistance = 0f
            triggered = false
        },
        onDragCancel = {
            startX = 0f
            dragDistance = 0f
            triggered = false
        }
    )
}

private fun formatTime(milliseconds: Float): String {
    val total = (milliseconds / 1000).toInt().coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
