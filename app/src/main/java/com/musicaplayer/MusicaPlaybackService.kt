package com.musicaplayer

import android.content.Intent
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val ACTION_TOGGLE_FAVORITE = "com.musicaplayer.action.TOGGLE_FAVORITE"

@UnstableApi
class MusicaPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var latestEqualizerPreferences = EqualizerPreferences()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var persistenceJob: Job? = null
    private var restoringSession = true
    private var consecutiveErrors = 0
    private val favoriteCommand = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)

    // Una sola instancia compartida en vez de crear LocalMusicLibrary en cada llamada.
    private val library by lazy { LocalMusicLibrary(applicationContext) }

    private val mediaSessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(favoriteCommand)
                .build()
            CrashReporter.recordMediaUiEvent(this@MusicaPlaybackService, "media_session_controller_connected", "controller=${controller.packageName}")
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != ACTION_TOGGLE_FAVORITE) {
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
            }
            val result = SettableFuture.create<SessionResult>()
            serviceScope.launch {
                val uri = session.player.currentMediaItem?.localConfiguration?.uri?.toString()
                if (uri.isNullOrBlank()) {
                    result.set(SessionResult(SessionResult.RESULT_ERROR_BAD_VALUE))
                } else {
                    runCatching {
                        val nextFavorite = !library.collections.isFavorite(uri)
                        library.collections.setFavorite(uri, nextFavorite)
                        updateFavoriteButton(uri, nextFavorite)
                    }.onSuccess {
                        result.set(SessionResult(SessionResult.RESULT_SUCCESS))
                    }.onFailure {
                        result.set(SessionResult(SessionResult.RESULT_ERROR_UNKNOWN))
                    }
                }
            }
            return result
        }
    }

    override fun onCreate() {
        super.onCreate()
        CrashReporter.recordMediaUiEvent(this, "playback_service_created")
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            setHandleAudioBecomingNoisy(true)
            // Evita que la CPU se duerma durante la reproducción con la pantalla apagada
            // (requiere el permiso WAKE_LOCK en el manifiesto).
            setWakeMode(C.WAKE_MODE_LOCAL)
            setPauseAtEndOfMediaItems(false)
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setAudioOffloadPreferences(
                    TrackSelectionParameters.AudioOffloadPreferences.Builder()
                        .setAudioOffloadMode(
                            TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                        )
                        .setIsGaplessSupportRequired(true)
                        .setIsSpeedChangeSupportRequired(true)
                        .build()
                )
                .build()
        }
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                recordMediaUiSnapshot(player, "playback_state_changed")
                if (playbackState == Player.STATE_READY) applyEqualizer(latestEqualizerPreferences, player)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                recordMediaUiSnapshot(player, "media_item_transition")
                loadNotificationArtwork(player, mediaItem)
                mediaItem?.localConfiguration?.uri?.toString()?.let { updateFavoriteButton(it) }
            }

            // Si cambia la sesión de audio, el ecualizador anterior queda huérfano: se recrea.
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                runCatching { equalizer?.release() }
                equalizer = null
                applyEqualizer(latestEqualizerPreferences, player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                recordMediaUiSnapshot(player, "is_playing_changed")
                if (isPlaying) consecutiveErrors = 0
            }

            // Si un archivo falla (borrado, corrupto, permiso perdido) salta a la siguiente
            // pista en lugar de dejar la reproducción detenida.
            override fun onPlayerError(error: PlaybackException) {
                CrashReporter.recordMediaUiEvent(this@MusicaPlaybackService, "media3_player_error", "code=${error.errorCodeName}; message=${error.message?.take(180)}")
                recordMediaUiSnapshot(player, "player_error")
                consecutiveErrors++
                val limit = player.mediaItemCount.coerceAtMost(25)
                if (consecutiveErrors <= limit && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
        })

        player.addListener(sessionPersistenceListener)
        session = MediaSession.Builder(this, player)
            .setCallback(mediaSessionCallback)
            .build()
        session?.setCustomLayout(listOf(favoriteCommandButton(false)))
        recordMediaUiSnapshot(player, "media_session_created")

        serviceScope.launch {
            runCatching { restoreSession(player) }
            restoringSession = false
            runCatching { persistSession(player) }
            launch {
                while (true) {
                    delay(5_000)
                    if (player.isPlaying) runCatching { persistSession(player) }
                }
            }
        }

        serviceScope.launch {
            PlaybackSettings.observe(this@MusicaPlaybackService).collectLatest { preferences ->
                runCatching { player.setPlaybackSpeed(preferences.speed) }
                preferences.sleepTimerEndAt?.let { endAt ->
                    val remaining = endAt - System.currentTimeMillis()
                    if (remaining <= 0L) {
                        player.pause()
                        runCatching { PlaybackSettings.setSleepTimerEndAt(this@MusicaPlaybackService, null) }
                    } else {
                        delay(remaining)
                        player.pause()
                        runCatching { PlaybackSettings.setSleepTimerEndAt(this@MusicaPlaybackService, null) }
                    }
                }
            }
        }
        serviceScope.launch {
            EqualizerSettings.observe(this@MusicaPlaybackService).collectLatest { preferences ->
                latestEqualizerPreferences = preferences
                applyEqualizer(preferences, player)
            }
        }
    }

    private fun recordMediaUiSnapshot(player: Player, event: String) {
        val notifications = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 23) getSystemService(NotificationManager::class.java).activeNotifications.toList()
            else emptyList()
        }.getOrDefault(emptyList())
        val transportNotifications = notifications.count { it.notification.category == Notification.CATEGORY_TRANSPORT }
        val notificationPermission = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val metadata = player.currentMediaItem?.mediaMetadata
        CrashReporter.recordMediaUiEvent(
            this,
            event,
            "postNotificationsGranted=$notificationPermission; activeNotifications=${notifications.size}; " +
                "transportNotifications=$transportNotifications; mediaSession=${session != null}; " +
                "titlePresent=${!metadata?.title.isNullOrBlank()}; artistPresent=${!metadata?.artist.isNullOrBlank()}; " +
                "artworkPresent=${metadata?.artworkData?.isNotEmpty() == true}; playbackState=${player.playbackState}; " +
                "isPlaying=${player.isPlaying}; playWhenReady=${player.playWhenReady}; " +
                "queue=${player.mediaItemCount}; shuffle=${player.shuffleModeEnabled}"
        )
    }

    private suspend fun restoreSession(player: ExoPlayer) {
        val canRestoreQueue = player.mediaItemCount == 0
        val saved = runCatching { PlaybackSessionStore.read(this) }
            .getOrDefault(PlaybackSessionSnapshot())
        val libraryTracks = runCatching { library.cachedTracks() }
            .getOrDefault(emptyList())

        // Antes se abría un descriptor de archivo por cada canción de la biblioteca (lento con
        // miles de pistas). Ahora solo se comprueba la pista que se va a reanudar; si otra
        // falla más tarde, onPlayerError salta a la siguiente.
        val savedCurrentUri = saved.queueUris.getOrNull(saved.currentIndex)
        val currentIsReadable = savedCurrentUri == null || withContext(Dispatchers.IO) {
            runCatching {
                contentResolver.openFileDescriptor(android.net.Uri.parse(savedCurrentUri), "r")
                    ?.use { true } ?: false
            }.getOrDefault(false)
        }
        val accessibleTracks = if (currentIsReadable) libraryTracks
        else libraryTracks.filter { it.uri.toString() != savedCurrentUri }

        val tracksByUri = accessibleTracks.associateBy { it.uri.toString() }
        val plan = PlaybackSessionRestorePlanner.create(
            savedQueue = saved.queueUris,
            savedIndex = saved.currentIndex,
            savedPositionMs = saved.positionMs,
            savedPlayWhenReady = saved.playWhenReady,
            availableUris = tracksByUri.keys
        )
        val restoredItems = plan.queueUris.mapNotNull { tracksByUri[it]?.mediaItem }
        if (canRestoreQueue && player.mediaItemCount == 0) {
            if (restoredItems.isNotEmpty()) {
                player.setMediaItems(restoredItems, plan.currentIndex, plan.positionMs)
                player.prepare()
                player.playWhenReady = plan.playWhenReady
            }
            player.shuffleModeEnabled = saved.shuffleEnabled
            player.repeatMode = saved.repeatMode
        }
    }

    private val sessionPersistenceListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            scheduleSessionPersistence()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            scheduleSessionPersistence()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            scheduleSessionPersistence()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            scheduleSessionPersistence()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            scheduleSessionPersistence()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            scheduleSessionPersistence()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            scheduleSessionPersistence()
        }
    }

    private fun scheduleSessionPersistence() {
        if (restoringSession) return
        persistenceJob?.cancel()
        persistenceJob = serviceScope.launch {
            delay(400)
            val activePlayer = session?.player
            if (activePlayer != null) persistSession(activePlayer)
        }
    }

    private suspend fun persistSession(player: Player) {
        if (restoringSession) return
        val queue = (0 until player.mediaItemCount).mapNotNull { index ->
            val item = player.getMediaItemAt(index)
            item.localConfiguration?.uri?.toString()
                ?: item.mediaId.takeIf(String::isNotBlank)
        }
        PlaybackSessionStore.save(
            this,
            PlaybackSessionSnapshot(
                queueUris = queue,
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                playWhenReady = player.playWhenReady,
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode
            )
        )
    }

    private fun favoriteCommandButton(isFavorite: Boolean): CommandButton =
        CommandButton.Builder(
            if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED
        )
            .setDisplayName(if (isFavorite) "Quitar de favoritos" else "Añadir a favoritos")
            .setSessionCommand(favoriteCommand)
            .build()

    private fun updateFavoriteButton(trackUri: String, knownFavorite: Boolean? = null) {
        serviceScope.launch {
            val favorite = knownFavorite ?: runCatching {
                withContext(Dispatchers.IO) { library.collections.isFavorite(trackUri) }
            }.getOrDefault(false)
            val currentUri = session?.player?.currentMediaItem?.localConfiguration?.uri?.toString()
            if (currentUri == trackUri) {
                session?.setCustomLayout(listOf(favoriteCommandButton(favorite)))
            }
        }
    }

    private fun loadNotificationArtwork(player: Player, mediaItem: MediaItem?) {
        val uri = mediaItem?.localConfiguration?.uri ?: return
        if (mediaItem.mediaMetadata.artworkData != null) return
        serviceScope.launch {
            val artwork = withContext(Dispatchers.IO) {
                runCatching {
                    library.artworkFor(uri.toString())?.let(::prepareNotificationArtwork)
                }.getOrNull()
            } ?: return@launch
            val currentIndex = player.currentMediaItemIndex
            val currentItem = player.currentMediaItem ?: return@launch
            if (currentIndex !in 0 until player.mediaItemCount ||
                currentItem.mediaId != mediaItem.mediaId ||
                currentItem.localConfiguration?.uri != uri
            ) return@launch
            val metadata = currentItem.mediaMetadata.buildUpon()
                .setArtworkData(artwork, androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
            player.replaceMediaItem(
                currentIndex,
                currentItem.buildUpon().setMediaMetadata(metadata).build()
            )
        }
    }

    private fun prepareNotificationArtwork(source: ByteArray): ByteArray? {
        if (source.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 512) {
            sampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeByteArray(
            source,
            0,
            source.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
        ) ?: return null
        return try {
            ByteArrayOutputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) null
                else output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun applyEqualizer(preferences: EqualizerPreferences, player: ExoPlayer) {
        val audioSession = player.audioSessionId
        if (audioSession <= 0) return
        runCatching {
            val effect = equalizer ?: Equalizer(0, audioSession).also { equalizer = it }
            val range = effect.bandLevelRange
            val count = effect.numberOfBands.toInt()
            for (band in 0 until count) {
                val position = if (count <= 1) 0f else band.toFloat() * 9f / (count - 1)
                val lower = position.toInt().coerceIn(0, 9)
                val upper = (lower + 1).coerceAtMost(9)
                val fraction = position - lower
                val level = preferences.levels.getOrElse(lower) { 0 } * (1f - fraction) +
                    preferences.levels.getOrElse(upper) { 0 } * fraction
                val millibels = (level / 12f * range[1]).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                effect.setBandLevel(band.toShort(), millibels.toShort())
            }
            effect.enabled = preferences.enabled
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // Cuando el usuario cierra la app desde recientes: si no está sonando nada, guarda el
    // estado final y detiene el servicio para no dejar un proceso vivo sin motivo.
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            serviceScope.launch {
                player?.let { runCatching { persistSession(it) } }
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        session?.player?.let { recordMediaUiSnapshot(it, "playback_service_destroyed") }
        CrashReporter.recordMediaUiEvent(this, "playback_service_destroyed")
        persistenceJob?.cancel()
        serviceScope.cancel()
        runCatching { equalizer?.release() }
        equalizer = null
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}