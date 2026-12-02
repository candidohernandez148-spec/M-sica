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
import androidx.compose.runtime.collectAsState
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
import com.musicaplayer.feature.settings.MusicaAboutScreen
import com.musicaplayer.feature.settings.MusicaUpdateCheckDialog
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


private fun openExternalUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MusicaMusicApp(player: MediaController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val library = remember(context) { LocalMusicLibrary(context) }
    val viewModelStoreOwner = androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current
        ?: error("No hay un propietario de ViewModel disponible")
    val libraryViewModel = remember(viewModelStoreOwner, library) {
        val factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return MusicLibraryViewModel(library) as T
            }
        }
        androidx.lifecycle.ViewModelProvider(viewModelStoreOwner, factory)[MusicLibraryViewModel::class.java]
    }
    val tracks by libraryViewModel.tracks.collectAsState()
    val scanning by libraryViewModel.scanning.collectAsState()
    val scanMessage by libraryViewModel.message.collectAsState()
    val scope = rememberCoroutineScope()
    val hazeState = remember { HazeState() }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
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

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val saved = library.savedTreeUri()
        val hasSavedGrant = saved != null && context.contentResolver.persistedUriPermissions.any {
            it.uri == saved && it.isReadPermission
        }
        if (granted && hasSavedGrant) {
            MusicLibraryScanScheduler.ensureScheduled(context)
            libraryViewModel.scanDeviceStorage()
        } else if (saved != null && hasSavedGrant) {
            libraryViewModel.scanFolder(saved)
        } else {
            libraryViewModel.setMessage("Selecciona una única carpeta para que Música lea solo tus canciones.")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {

    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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
        val permissionGranted = ContextCompat.checkSelfPermission(
            context,
            audioPermission
        ) == PackageManager.PERMISSION_GRANTED
        if (permissionGranted) libraryViewModel.scanDeviceStorage()
        else libraryViewModel.scanFolder(uri)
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
        val versionName = remember(context) {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "No disponible"
        }
        MusicaAboutScreen(
            versionName = versionName,
            onClose = { showRepositoryPage = false },
            onOpenRepository = { openExternalUrl(context, "https://github.com/candidohernandez148-spec/M-sica") },
            onReportIssue = { openExternalUrl(context, "https://github.com/candidohernandez148-spec/M-sica/issues/new") },
            onSuggestImprovement = { openExternalUrl(context, "https://github.com/candidohernandez148-spec/M-sica/issues/new") }
        )
    }

    if (showUpdateCheckDialog && !showCrashReport && !showAppUpdateDialog) {
        MusicaUpdateCheckDialog(
            checking = checkingUpdates,
            message = updateCheckMessage,
            onClose = { showUpdateCheckDialog = false }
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

private fun formatTime(milliseconds: Float): String {
    val total = (milliseconds / 1000).toInt().coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
