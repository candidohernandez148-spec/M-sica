package com.musicaplayer

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors

import io.flutter.plugin.common.EventChannel

/**
 * Process-local event relay. The MediaSessionService remains the playback
 * owner; Flutter subscriptions are optional and never control player lifetime.
 */
object PlaybackEvents {
    @Volatile
    private var sink: EventChannel.EventSink? = null

    @Volatile
    private var latest: Map<String, Any?>? = null

    private val main = Handler(Looper.getMainLooper())

    fun attach(
        eventSink: EventChannel.EventSink,
        fallbackSnapshot: Map<String, Any?>? = null
    ) {
        sink = eventSink
        val initial = latest ?: fallbackSnapshot
        if (initial != null) {
            main.post {
                if (sink === eventSink) eventSink.success(initial)
            }
        }
    }

    fun detach(eventSink: EventChannel.EventSink) {
        if (sink === eventSink) sink = null
    }

    fun emit(data: Map<String, Any?>) {
        latest = data
        val target = sink ?: return
        main.post {
            if (sink === target) target.success(data)
        }
    }
}

@OptIn(UnstableApi::class)
class MusicaPlaybackService : MediaSessionService() {
    /** Cola compartida dentro del proceso: evita el límite Binder de 1 MB. */
    class QueuePayload(
        val uris: List<String>,
        val titles: List<String>,
        val artists: List<String>,
        val albums: List<String>
    )

    private class AppExtractorsFactory : ExtractorsFactory {
        private val base = DefaultExtractorsFactory()
        override fun createExtractors(): Array<Extractor> =
            base.createExtractors() + AiffExtractor()

        override fun createExtractors(
            uri: android.net.Uri,
            responseHeaders: Map<String, List<String>>
        ): Array<Extractor> =
            base.createExtractors(uri, responseHeaders) + AiffExtractor()
    }

    private var player: ExoPlayer? = null
    private var playbackHandler: MusicPlayerHandler? = null
    private var session: MediaSession? = null
    private var activePlaybackRequestId: String? = null
    private var requestStarted = false
    private val fallbackAttempts = mutableSetOf<String>()
    private val fallbackOriginalUris = mutableMapOf<String, String>()
    private val playbackFallbackExecutor = Executors.newSingleThreadExecutor()

    private fun writePlaybackStatus(
        state: String,
        error: String?,
        details: String? = error
    ) {
        val requestId = activePlaybackRequestId ?: return
        getSharedPreferences(PLAYBACK_STATUS_PREFS, MODE_PRIVATE).edit()
            .putString("request_id", requestId)
            .putString("state", state)
            .putString("error", error)
            .putString("details", details)
            .putLong("updated_at", System.currentTimeMillis())
            // Playback failures must survive an immediate service/process shutdown
            // so Flutter can report the actual failure instead of a generic timeout.
            .commit()
    }
    private val handler = Handler(Looper.getMainLooper())
    private val artworkExecutor = Executors.newSingleThreadExecutor()
    private val persistRunnable = object : Runnable {
        override fun run() {
            persistPlaybackPosition()
            handler.postDelayed(this, PERSIST_INTERVAL_MS)
        }
    }
    private val queuePersistRunnable = Runnable { persistQueueNow() }

    // Emit accurate progress while audio is playing; pause the ticker when
    // playback stops so the EventChannel stays quiet in the background.
    private val progressRunnable = object : Runnable {
        override fun run() {
            val active = player
            if (active?.isPlaying == true) {
                emitPlaybackEvent("position")
                handler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val notificationProvider = DefaultMediaNotificationProvider(this).apply {
            setSmallIcon(R.drawable.ic_musica)
        }
        setMediaNotificationProvider(notificationProvider)
        recordPlaybackEvent(
            "service_created",
            "notificationsEnabled=${NotificationManagerCompat.from(this).areNotificationsEnabled()}"
        )
        val renderersFactory = DefaultRenderersFactory(this)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        cleanFallbackCache()
        val mediaSourceFactory = DefaultMediaSourceFactory(this, AppExtractorsFactory())
        val p = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        p.setAudioAttributes(audioAttributes, true)
        p.setHandleAudioBecomingNoisy(true)
        p.setWakeMode(C.WAKE_MODE_LOCAL)
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                persistPlaybackPosition()
                emitPlaybackEvent("snapshot")
                val mediaUiChanged = events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) ||
                    events.contains(Player.EVENT_IS_PLAYING_CHANGED) ||
                    events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) ||
                    events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                    events.contains(Player.EVENT_MEDIA_METADATA_CHANGED)
                if (mediaUiChanged && session != null) {
                    // Reconcile the system media notification after every transport or metadata
                    // transition. Media3 still owns and publishes the single notification.
                    triggerNotificationUpdate()
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                scheduleQueuePersist()
            }

            override fun onPlayerError(error: PlaybackException) {
                recordPlaybackDiagnostic("Media3", error)
                if (!scheduleSafPlaybackFallback(player, error)) {
                    writePlaybackStatus("error", error.message ?: error.errorCodeName)
                    skipToNextAfterError()
                }
                emitPlaybackEvent("error", error.message ?: error.errorCodeName)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> emitPlaybackEvent("buffering")
                    Player.STATE_READY -> {
                        writePlaybackStatus("ready", null)
                        emitPlaybackEvent("ready")
                    }
                    Player.STATE_ENDED -> {
                        writePlaybackStatus("ended", null)
                        emitPlaybackEvent("ended")
                    }
                    Player.STATE_IDLE -> emitPlaybackEvent("idle")
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    requestStarted = true
                    writePlaybackStatus("playing", null)
                    handler.removeCallbacks(progressRunnable)
                    handler.postDelayed(progressRunnable, 1_000L)
                } else {
                    handler.removeCallbacks(progressRunnable)
                }
                persistPlaybackPosition()
                emitPlaybackEvent(if (isPlaying) "playing" else "paused")
                triggerNotificationUpdate()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                emitPlaybackEvent(if (playWhenReady) "playWhenReady" else "paused")
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                scheduleCurrentArtwork()
                persistPlaybackPosition()
                emitPlaybackEvent("trackChanged")
                triggerNotificationUpdate()
            }
        })
        player = p
        playbackHandler = MusicPlayerHandler(Media3PlaybackDeck(p))
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val sessionActivity = launchIntent?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        // Let Media3 expose the standard transport controls from the Player
        // command set. Avoid manually translating media-button preferences
        // into legacy custom actions while the session is being initialized.
        val builder = MediaSession.Builder(this, p)
        if (sessionActivity != null) builder.setSessionActivity(sessionActivity)
        // Register the session with MediaSessionService immediately. Waiting
        // for a controller to bind before the first addSession() leaves the
        // service's notification manager with no sessions to publish, which
        // matches devices where playback starts but onUpdateNotification is
        // never reached. onGetSession() may return this same session later;
        // addSession() is idempotent for an already registered session.
        val builtSession = builder.build()
        session = builtSession
        addSession(builtSession)
        recordPlaybackEvent("media_session_registered", "id=" + builtSession.id)
        restorePlaybackState()
        handler.postDelayed(persistRunnable, PERSIST_INTERVAL_MS)
    }

    private fun emitPlaybackEvent(type: String, error: String? = null) {
        val active = player ?: return
        val item = active.currentMediaItem
        val duration = active.duration.takeIf { it != C.TIME_UNSET && it >= 0L }
        PlaybackEvents.emit(
            mapOf(
                "type" to type,
                "isPlaying" to active.isPlaying,
                "playWhenReady" to active.playWhenReady,
                "playbackState" to active.playbackState,
                "positionMs" to active.currentPosition.coerceAtLeast(0L),
                "durationMs" to duration,
                "index" to active.currentMediaItemIndex,
                "uri" to item?.localConfiguration?.uri?.toString(),
                "mediaId" to item?.mediaId,
                "title" to item?.mediaMetadata?.title?.toString(),
                "artist" to item?.mediaMetadata?.artist?.toString(),
                "shuffleEnabled" to active.shuffleModeEnabled,
                "repeatMode" to active.repeatMode,
                "error" to error
            )
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        recordPlaybackEvent(
            "media_session_controller_connected",
            "package=${controllerInfo.packageName}; sessionAvailable=${session != null}"
        )
        return session
    }

    // Keep Media3 standard notification handling and record updates for device diagnosis.
    override fun onUpdateNotification(
        session: MediaSession,
        startInForegroundRequired: Boolean
    ) {
        val activePlayer = session.player
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        val metadata = activePlayer.mediaMetadata
        recordPlaybackEvent(
            "media_notification_update_requested",
            "foregroundRequired=$startInForegroundRequired; playing=${activePlayer.isPlaying}; " +
                "playWhenReady=${activePlayer.playWhenReady}; state=${activePlayer.playbackState}; " +
                "hasMediaItem=${activePlayer.currentMediaItem != null}; " +
                "title=${metadata.title}; artist=${metadata.artist}; " +
                "notificationPermission=$permissionGranted; " +
                "notificationsEnabled=${NotificationManagerCompat.from(this).areNotificationsEnabled()}"
        )
        super.onUpdateNotification(session, startInForegroundRequired)
        handler.postDelayed({
            val activeCount = runCatching {
                getSystemService(NotificationManager::class.java).activeNotifications.size
            }.getOrDefault(-1)
            recordPlaybackEvent(
                "media_notification_posted_check",
                "activeNotifications=$activeCount; notificationId=${DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID}"
            )
        }, 300L)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
        when (intent?.action) {
            PLAY -> {
                val queue = readQueue(intent)
                if (queue.uris.isNotEmpty()) {
                    activePlaybackRequestId = intent.getStringExtra(EXTRA_REQUEST_ID)
                    requestStarted = false
                    fallbackAttempts.clear()
                    writePlaybackStatus("buffering", null)
                    val (items, startIndex) = buildWindow(
                        queue, intent.getIntExtra("index", 0)
                    )
                    recordPlaybackEvent(
                        "play_request_received",
                        "queueSize=${queue.uris.size}; windowSize=${items.size}; index=$startIndex"
                    )
                    playbackHandler?.play(items, startIndex, C.TIME_UNSET)
                    // Ensure the registered session is published as soon as a
                    // user starts playback, including while the first FLAC is
                    // still preparing from the SD card.
                    triggerNotificationUpdate()
                    recordPlaybackEvent("media_items_set", "windowSize=" + items.size)
                    recordPlaybackEvent("prepare_requested")
                    recordPlaybackEvent("play_requested")
                    scheduleCurrentArtwork()
                    persistPlaybackState()
                }
            }
            ADD_TO_QUEUE -> {
                val active = player ?: return super.onStartCommand(intent, flags, startId)
                val uri = intent.getStringExtra("uri")
                if (!uri.isNullOrBlank()) {
                    playbackHandler?.addToQueue(buildMediaItem(
                        uri,
                        intent.getStringExtra("title") ?: "Música",
                        intent.getStringExtra("artist") ?: "Artista desconocido",
                        intent.getStringExtra("album") ?: "Álbum desconocido"
                    ))
                    persistPlaybackState()
                }
            }
            UPDATE_QUEUE -> {
                val active = player ?: return super.onStartCommand(intent, flags, startId)
                val queue = readQueue(intent)
                if (queue.uris.isEmpty()) {
                    playbackHandler?.clearQueue()
                    persistPlaybackState()
                } else {
                    val (items, startIndex) = buildWindow(
                        queue, intent.getIntExtra("index", 0)
                    )
                    playbackHandler?.updateQueue(
                        items = items,
                        index = startIndex,
                        positionMs = intent.getLongExtra("positionMs", 0L).coerceAtLeast(0L),
                        playWhenReady = intent.getBooleanExtra("playWhenReady", false),
                        shuffleEnabled = intent.getBooleanExtra("shuffleEnabled", false),
                        repeatMode = intent.getIntExtra("repeatMode", Player.REPEAT_MODE_OFF)
                            .coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
                    )
                    scheduleCurrentArtwork()
                }
                persistPlaybackState()
            }
            PAUSE -> playbackHandler?.pause()
            RESUME -> playbackHandler?.resume()
            NEXT -> playbackHandler?.skipToNext()
            PREVIOUS -> playbackHandler?.skipToPrevious()
            SEEK -> playbackHandler?.seekTo(intent.getLongExtra("positionMs", 0L).coerceAtLeast(0L))
            SHUFFLE -> playbackHandler?.setShuffle(intent.getBooleanExtra("enabled", false))
            REPEAT -> playbackHandler?.setRepeatMode(intent.getIntExtra("mode", Player.REPEAT_MODE_OFF))
        }
        } catch (error: Exception) {
            // Do not leave the Flutter request in "buffering" when command
            // preparation fails synchronously (for example, invalid source or
            // Media3 setup failure). Persist the error before returning.
            if (intent?.action == PLAY) {
                val requestId = intent.getStringExtra(EXTRA_REQUEST_ID)
                if (!requestId.isNullOrBlank()) activePlaybackRequestId = requestId
                writePlaybackStatus(
                    "error",
                    error.message ?: error.toString(),
                    error.stackTraceToString()
                )
            }
            recordPlaybackDiagnostic("serviceCommand:${intent?.action ?: "unknown"}", error)
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** Recupera la cola del handoff local o del Intent para compatibilidad. */
    private fun readQueue(intent: Intent): QueuePayload {
        takeHandoff(intent.getStringExtra(EXTRA_HANDOFF))?.let { return it }
        val uris = intent.getStringArrayListExtra("uris")
            ?: intent.dataString?.let { arrayListOf(it) }
            ?: arrayListOf()
        val titles = intent.getStringArrayListExtra("titles")
            ?: arrayListOf(intent.getStringExtra("title") ?: "Música")
        val artists = intent.getStringArrayListExtra("artists")
            ?: arrayListOf(intent.getStringExtra("artist") ?: "Artista desconocido")
        val albums = intent.getStringArrayListExtra("albums")
            ?: arrayListOf(intent.getStringExtra("album") ?: "Álbum desconocido")
        return QueuePayload(uris, titles, artists, albums)
    }

    /** Conserva la cola completa; no recorta la biblioteca a una ventana fija. */
    private fun buildWindow(
        queue: QueuePayload,
        requestedIndex: Int
    ): Pair<List<MediaItem>, Int> {
        val total = queue.uris.size
        val index = requestedIndex.coerceIn(0, total - 1)
        val items = queue.uris.indices.map { i ->
            buildMediaItem(
                queue.uris[i],
                queue.titles.getOrNull(i) ?: "Música",
                queue.artists.getOrNull(i) ?: "Artista desconocido",
                queue.albums.getOrNull(i) ?: "Álbum desconocido"
            )
        }
        return items to index
    }

    private fun skipToNextAfterError() {
        // A decoder can fail before the first STATE_READY/isPlaying callback.
        // The bounded request gate, not requestStarted, prevents retry loops.
        if (activePlaybackRequestId == null) return
        val advanced = playbackHandler?.skipAfterPlaybackError() == true
        if (!advanced) {
            recordPlaybackEvent("playback_error_recovery_stopped", "reason=retry_limit_or_end_of_queue")
        }
    }

    private fun cleanFallbackCache() {
        playbackFallbackExecutor.execute {
            try {
                val directory = File(cacheDir, "playback-fallback")
                val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                directory.listFiles()?.forEach { file ->
                    if (file.lastModified() < cutoff) file.delete()
                }
            } catch (_: Exception) { }
        }
    }

    private fun recordPlaybackEvent(component: String, details: String? = null) {
        try {
            val prefs = getSharedPreferences("musica_diagnostics", MODE_PRIVATE)
            val events = JSONArray(prefs.getString("native_events", "[]"))
            events.put(JSONObject().apply {
                put("time", System.currentTimeMillis())
                put("component", component)
                if (!details.isNullOrBlank()) put("details", details.take(2_000))
            })
            while (events.length() > 100) events.remove(0)
            prefs.edit().putString("native_events", events.toString()).commit()
        } catch (_: Exception) { }
    }

    private fun recordPlaybackDiagnostic(component: String, error: Throwable) {
        try {
            val prefs = getSharedPreferences("musica_diagnostics", MODE_PRIVATE)
            val events = JSONArray(prefs.getString("native_events", "[]"))
            events.put(JSONObject().apply {
                put("time", System.currentTimeMillis())
                put("component", component)
                put("error", error.toString())
                put("stack", error.stackTraceToString().take(16_000))
            })
            while (events.length() > 100) events.remove(0)
            // Keep native playback failures available to the next diagnostic
            // report even if Android terminates the service immediately.
            prefs.edit().putString("native_events", events.toString()).commit()
        } catch (_: Exception) { }
    }

    /**
     * Some SD-card DocumentProviders expose readable content URIs but do not
     * provide the seek behavior Media3 needs. Retry only the failed current
     * track from a bounded, app-private temporary file; never copy the library
     * during scanning and never send audio outside the device.
     */
    private fun scheduleSafPlaybackFallback(
        activePlayer: ExoPlayer?,
        error: PlaybackException
    ): Boolean {
        // Decoder/DRM errors cannot be repaired by copying the same bytes to cache.
        if (error.errorCode in 4000..4999 || error.errorCode in 6000..6999) return false
        val targetPlayer = activePlayer ?: return false
        val requestId = activePlaybackRequestId ?: return false
        val generation = playbackHandler?.generation ?: return false
        val item = targetPlayer.currentMediaItem ?: return false
        val sourceUri = item.localConfiguration?.uri?.toString() ?: return false
        if (!sourceUri.startsWith("content://") || !fallbackAttempts.add(sourceUri)) return false

        val index = targetPlayer.currentMediaItemIndex
        val title = item.mediaMetadata.title?.toString() ?: "Música"
        val artist = item.mediaMetadata.artist?.toString() ?: "Artista desconocido"
        val album = item.mediaMetadata.albumTitle?.toString() ?: "Álbum desconocido"
        writePlaybackStatus("fallback", error.message ?: error.errorCodeName)

        playbackFallbackExecutor.execute {
            try {
                val directory = File(cacheDir, "playback-fallback").apply { mkdirs() }
                val digest = MessageDigest.getInstance("SHA-256")
                    .digest(sourceUri.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                val extension = android.net.Uri.parse(sourceUri).lastPathSegment
                    ?.substringAfterLast('.', "audio")
                    ?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) } ?: "audio"
                val cachedFile = File(directory, "$digest.$extension")
                if (!cachedFile.isFile || cachedFile.length() == 0L) {
                    val input = contentResolver.openInputStream(android.net.Uri.parse(sourceUri))
                        ?: throw IllegalStateException("El proveedor SAF no pudo abrir el archivo")
                    input.use { stream ->
                        FileOutputStream(cachedFile).use { output ->
                            stream.copyTo(output, 64 * 1024)
                        }
                    }
                }
                if (!cachedFile.isFile || cachedFile.length() == 0L) {
                    throw IllegalStateException("La copia temporal quedó vacía")
                }
                handler.post {
                    val current = player ?: return@post
                    if (activePlaybackRequestId != requestId ||
                        playbackHandler?.isCurrent(generation, index, sourceUri) != true ||
                        current.currentMediaItemIndex != index ||
                        current.currentMediaItem?.localConfiguration?.uri?.toString() != sourceUri
                    ) return@post
                    val fallbackUri = android.net.Uri.fromFile(cachedFile).toString()
                    fallbackOriginalUris[fallbackUri] = sourceUri
                    playbackHandler?.replaceCurrentSource(
                        index, buildMediaItem(fallbackUri, title, artist, album)
                    )
                }
            } catch (fallbackError: Exception) {
                handler.post {
                    if (activePlaybackRequestId == requestId &&
                        playbackHandler?.generation == generation) {
                        writePlaybackStatus(
                            "error",
                            "No se pudo reproducir desde la tarjeta SD ni desde la copia local: " +
                                (fallbackError.message ?: fallbackError.toString()),
                            fallbackError.stackTraceToString()
                        )
                    }
                    recordPlaybackDiagnostic("safPlaybackFallback", fallbackError)
                    if (activePlaybackRequestId == requestId &&
                        playbackHandler?.generation == generation) {
                        skipToNextAfterError()
                    }
                }
            }
        }
        return true
    }

    private fun buildMediaItem(uri: String, title: String, artist: String, album: String = "Álbum desconocido"): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build()
    }

    private fun scheduleCurrentArtwork() {
        val snapshot = player?.currentMediaItem ?: return
        val uri = snapshot.localConfiguration?.uri?.toString() ?: return
        if (snapshot.mediaMetadata.artworkData != null) return
        artworkExecutor.execute {
            val artwork = readNotificationArtwork(uri) ?: return@execute
            handler.post {
                val activePlayer = player ?: return@post
                val index = activePlayer.currentMediaItemIndex
                val current = activePlayer.currentMediaItem ?: return@post
                if (index < 0 || current.localConfiguration?.uri?.toString() != uri) return@post
                val metadata = current.mediaMetadata.buildUpon()
                    .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                    .build()
                playbackHandler?.replaceCurrentMetadata(
                    index, current.buildUpon().setMediaMetadata(metadata).build()
                )
            }
        }
    }

    // Small, bounded artwork for the Android media notification and lock screen.
    private fun readNotificationArtwork(rawUri: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        var bitmap: Bitmap? = null
        return try {
            retriever.setDataSource(this, android.net.Uri.parse(rawUri))
            val bytes = retriever.embeddedPicture ?: return null
            if (bytes.isEmpty() || bytes.size > MAX_SOURCE_ARTWORK_BYTES) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > MAX_ARTWORK_EDGE ||
                bounds.outHeight / sample > MAX_ARTWORK_EDGE
            ) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 78, output)
            output.toByteArray().takeIf { it.size <= MAX_NOTIFICATION_ARTWORK_BYTES }
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
            try { retriever.release() } catch (_: Exception) { }
        }
    }

    private fun restorePlaybackState() {
        val raw = getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).getString(SESSION_KEY, null)
            ?: return
        try {
            val saved = JSONObject(raw)
            val sessionPrefs = getSharedPreferences(SESSION_PREFS, MODE_PRIVATE)
            playbackHandler?.setShuffle(sessionPrefs.getBoolean(
                SHUFFLE_KEY, saved.optBoolean("shuffleEnabled", false)
            ))
            playbackHandler?.setRepeatMode(sessionPrefs.getInt(
                REPEAT_KEY, saved.optInt("repeatMode", Player.REPEAT_MODE_OFF)
            ))
            val queue = saved.optJSONArray("queue") ?: return
            if (queue.length() == 0) return
            val savedIndex = sessionPrefs.getInt(
                INDEX_KEY, saved.optInt("index", 0)
            ).coerceIn(0, queue.length() - 1)
            val startIndex = 0
            val endIndex = queue.length()
            val items = (startIndex until endIndex).mapNotNull { index ->
                val row = queue.optJSONObject(index) ?: return@mapNotNull null
                val uri = row.optString("uri")
                if (uri.isBlank()) return@mapNotNull null
                buildMediaItem(
                    uri,
                    row.optString("title", "Música"),
                    row.optString("artist", "Artista desconocido"),
                    row.optString("album", "Álbum desconocido")
                )
            }
            if (items.isEmpty()) return
            val index = (savedIndex - startIndex).coerceIn(0, items.lastIndex)
            val position = sessionPrefs.getLong(
                POSITION_KEY, saved.optLong("positionMs", 0L)
            ).coerceAtLeast(0L)
            val resume = sessionPrefs.getBoolean(
                PLAY_WHEN_READY_KEY, saved.optBoolean("playWhenReady", false)
            )
            // A service process can be restarted by Android after an abrupt
            // termination. Never reopen/decode the last SAF document automatically:
            // a problematic source could otherwise crash every service restart.
            // Keep the queue and position, but require an explicit user Play action.
            playbackHandler?.stageRestoredQueue(items, index, position)
            sessionPrefs.edit().putBoolean(PLAY_WHEN_READY_KEY, false).commit()
            recordPlaybackEvent(
                "restore_queue_staged",
                "items=${items.size}; index=$index; previousPlayWhenReady=$resume"
            )
        } catch (_: Exception) {
            // A malformed or outdated snapshot must never prevent the player from starting.
        }
    }

    /** Queue serialization is debounced and only runs when the timeline changes. */
    private fun scheduleQueuePersist() {
        handler.removeCallbacks(queuePersistRunnable)
        handler.postDelayed(queuePersistRunnable, QUEUE_PERSIST_DEBOUNCE_MS)
    }

    private fun persistQueueNow() {
        val p = player ?: return
        try {
            val queue = JSONArray()
            for (index in 0 until p.mediaItemCount) {
                val item = p.getMediaItemAt(index)
                queue.put(JSONObject().apply {
                    val storedUri = item.localConfiguration?.uri?.toString() ?: ""
                    put("uri", fallbackOriginalUris[storedUri] ?: storedUri)
                    put("title", item.mediaMetadata.title?.toString() ?: "Música")
                    put("artist", item.mediaMetadata.artist?.toString() ?: "Artista desconocido")
                    put("album", item.mediaMetadata.albumTitle?.toString() ?: "Álbum desconocido")
                })
            }
            val snapshot = JSONObject().put("queue", queue)
            getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).edit()
                .putString(SESSION_KEY, snapshot.toString())
                .apply()
        } catch (_: Exception) { }
    }

    /** Frequent position/state writes stay small and never serialize the queue. */
    private fun persistPlaybackPosition() {
        val p = player ?: return
        try {
            getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).edit()
                .putInt(INDEX_KEY, p.currentMediaItemIndex.coerceAtLeast(0))
                .putLong(POSITION_KEY, p.currentPosition.coerceAtLeast(0L))
                .putBoolean(PLAY_WHEN_READY_KEY,
                    p.playWhenReady && p.playbackState != Player.STATE_ENDED)
                .putBoolean(SHUFFLE_KEY, p.shuffleModeEnabled)
                .putInt(REPEAT_KEY, p.repeatMode)
                .apply()
        } catch (_: Exception) { }
    }

    private fun persistPlaybackState() {
        scheduleQueuePersist()
        persistPlaybackPosition()
    }

    override fun onDestroy() {
        val activePlayer = player
        recordPlaybackEvent(
            "service_destroyed",
            "playing=${activePlayer?.isPlaying}; playWhenReady=${activePlayer?.playWhenReady}; " +
                "state=${activePlayer?.playbackState}; mediaItems=${activePlayer?.mediaItemCount}"
        )
        handler.removeCallbacks(persistRunnable)
        handler.removeCallbacks(progressRunnable)
        handler.removeCallbacks(queuePersistRunnable)
        persistQueueNow()
        persistPlaybackPosition()
        artworkExecutor.shutdown()
        playbackFallbackExecutor.shutdown()
        session?.release()
        session = null
        playbackHandler?.release()
        playbackHandler = null
        player = null
        super.onDestroy()
    }

    companion object {
        private const val SESSION_PREFS = "musica_playback_session"
        private const val SESSION_KEY = "snapshot"
        private const val INDEX_KEY = "index"
        private const val POSITION_KEY = "position_ms"
        private const val PLAY_WHEN_READY_KEY = "play_when_ready"
        private const val SHUFFLE_KEY = "shuffle_enabled"
        private const val REPEAT_KEY = "repeat_mode"
        private const val PLAYBACK_STATUS_PREFS = "musica_playback_status"
        const val EXTRA_REQUEST_ID = "playback_request_id"
        const val EXTRA_HANDOFF = "playback_queue_handoff"
        private val handoffs = ConcurrentHashMap<String, QueuePayload>()
        private val handoffOrder = ConcurrentLinkedQueue<String>()

        fun putHandoff(payload: QueuePayload): String {
            val id = UUID.randomUUID().toString()
            handoffs[id] = payload
            handoffOrder.add(id)
            while (handoffs.size > 8) {
                val oldest = handoffOrder.poll() ?: break
                handoffs.remove(oldest)
            }
            return id
        }

        private fun takeHandoff(id: String?): QueuePayload? {
            if (id == null) return null
            val payload = handoffs.remove(id)
            handoffOrder.remove(id)
            return payload
        }

        private const val PERSIST_INTERVAL_MS = 2_000L
        private const val QUEUE_PERSIST_DEBOUNCE_MS = 450L
        private const val MAX_SOURCE_ARTWORK_BYTES = 8 * 1024 * 1024
        private const val MAX_ARTWORK_EDGE = 320
        private const val MAX_NOTIFICATION_ARTWORK_BYTES = 256 * 1024
        const val PLAY = "com.musicaplayer.PLAY"
        const val UPDATE_QUEUE = "com.musicaplayer.UPDATE_QUEUE"
        const val ADD_TO_QUEUE = "com.musicaplayer.ADD_TO_QUEUE"
        const val PAUSE = "com.musicaplayer.PAUSE"
        const val RESUME = "com.musicaplayer.RESUME"
        const val NEXT = "com.musicaplayer.NEXT"
        const val PREVIOUS = "com.musicaplayer.PREVIOUS"
        const val SEEK = "com.musicaplayer.SEEK"
        const val SHUFFLE = "com.musicaplayer.SHUFFLE"
        const val REPEAT = "com.musicaplayer.REPEAT"
    }
}
