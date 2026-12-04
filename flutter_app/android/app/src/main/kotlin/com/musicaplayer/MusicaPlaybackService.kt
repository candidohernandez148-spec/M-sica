package com.musicaplayer

import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.json.JSONArray
import org.json.JSONObject

class MusicaPlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private val persistRunnable = object : Runnable {
        override fun run() {
            persistPlaybackState()
            handler.postDelayed(this, PERSIST_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val p = ExoPlayer.Builder(this).build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        p.setAudioAttributes(audioAttributes, true)
        p.setHandleAudioBecomingNoisy(true)
        p.setWakeMode(C.WAKE_MODE_LOCAL)
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                persistPlaybackState()
            }
        })
        player = p
        session = MediaSession.Builder(this, p).build()
        restorePlaybackState(p)
        handler.postDelayed(persistRunnable, PERSIST_INTERVAL_MS)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PLAY -> {
                // Support both a queue and the single-track intent path.
                // SAF content:// URIs are passed unchanged to Media3.
                val uris = intent.getStringArrayListExtra("uris")
                    ?: intent.dataString?.let { arrayListOf(it) }
                    ?: emptyList<String>()
                if (uris.isNotEmpty()) {
                    val titles = intent.getStringArrayListExtra("titles")
                        ?: arrayListOf(intent.getStringExtra("title") ?: "Música")
                    val artists = intent.getStringArrayListExtra("artists")
                        ?: arrayListOf(intent.getStringExtra("artist") ?: "Artista desconocido")
                    val items = uris.mapIndexed { index, uri ->
                        val metadata = MediaMetadata.Builder()
                            .setTitle(titles.getOrNull(index) ?: "Música")
                            .setArtist(artists.getOrNull(index) ?: "Artista desconocido")
                            .build()
                        MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build()
                    }
                    val startIndex = intent.getIntExtra("index", 0).coerceIn(0, items.lastIndex)
                    player?.setMediaItems(items, startIndex, C.TIME_UNSET)
                    player?.prepare()
                    player?.play()
                    persistPlaybackState()
                }
            }
            PAUSE -> player?.pause()
            RESUME -> player?.play()
            NEXT -> player?.seekToNextMediaItem()
            PREVIOUS -> player?.seekToPreviousMediaItem()
            SEEK -> player?.seekTo(intent.getLongExtra("positionMs", 0L).coerceAtLeast(0L))
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun restorePlaybackState(target: ExoPlayer) {
        val raw = getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).getString(SESSION_KEY, null)
            ?: return
        try {
            val saved = JSONObject(raw)
            val queue = saved.optJSONArray("queue") ?: return
            if (queue.length() == 0) return
            val items = (0 until queue.length()).mapNotNull { index ->
                val row = queue.optJSONObject(index) ?: return@mapNotNull null
                val uri = row.optString("uri")
                if (uri.isBlank()) return@mapNotNull null
                val metadata = MediaMetadata.Builder()
                    .setTitle(row.optString("title", "Música"))
                    .setArtist(row.optString("artist", "Artista desconocido"))
                    .build()
                MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build()
            }
            if (items.isEmpty()) return
            val index = saved.optInt("index", 0).coerceIn(0, items.lastIndex)
            val position = saved.optLong("positionMs", 0L).coerceAtLeast(0L)
            val resume = saved.optBoolean("playWhenReady", false)
            target.setMediaItems(items, index, position)
            target.prepare()
            if (resume) target.play()
        } catch (_: Exception) {
            // A malformed or outdated snapshot must never prevent the player from starting.
        }
    }

    private fun persistPlaybackState() {
        val p = player ?: return
        if (p.mediaItemCount == 0) return
        try {
            val queue = JSONArray()
            for (index in 0 until p.mediaItemCount) {
                val item = p.getMediaItemAt(index)
                queue.put(JSONObject().apply {
                    put("uri", item.localConfiguration?.uri?.toString() ?: "")
                    put("title", item.mediaMetadata.title?.toString() ?: "Música")
                    put("artist", item.mediaMetadata.artist?.toString() ?: "Artista desconocido")
                })
            }
            val snapshot = JSONObject().apply {
                put("queue", queue)
                put("index", p.currentMediaItemIndex.coerceAtLeast(0))
                put("positionMs", p.currentPosition.coerceAtLeast(0L))
                put("playWhenReady", p.playWhenReady && p.playbackState != Player.STATE_ENDED)
            }
            getSharedPreferences(SESSION_PREFS, MODE_PRIVATE).edit()
                .putString(SESSION_KEY, snapshot.toString())
                .apply()
        } catch (_: Exception) {
            // Persistence is best-effort and must not interrupt playback.
        }
    }

    override fun onDestroy() {
        persistPlaybackState()
        handler.removeCallbacks(persistRunnable)
        session?.release()
        session = null
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val SESSION_PREFS = "musica_playback_session"
        private const val SESSION_KEY = "snapshot"
        private const val PERSIST_INTERVAL_MS = 2_000L
        const val PLAY = "com.musicaplayer.PLAY"
        const val PAUSE = "com.musicaplayer.PAUSE"
        const val RESUME = "com.musicaplayer.RESUME"
        const val NEXT = "com.musicaplayer.NEXT"
        const val PREVIOUS = "com.musicaplayer.PREVIOUS"
        const val SEEK = "com.musicaplayer.SEEK"
    }
}
