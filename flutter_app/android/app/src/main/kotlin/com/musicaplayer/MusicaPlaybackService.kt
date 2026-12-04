package com.musicaplayer

import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

class MusicaPlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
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
        player = p; session = MediaSession.Builder(this, p).build()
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
                }
            }
            PAUSE -> player?.pause()
            RESUME -> player?.play()
            NEXT -> player?.seekToNextMediaItem()
            PREVIOUS -> player?.seekToPreviousMediaItem()
        }
        return super.onStartCommand(intent, flags, startId)
    }
    override fun onDestroy() {
        session?.release(); session = null; player?.release(); player = null; super.onDestroy()
    }
    companion object { const val PLAY = "com.musicaplayer.PLAY"; const val PAUSE = "com.musicaplayer.PAUSE"; const val RESUME = "com.musicaplayer.RESUME"; const val NEXT = "com.musicaplayer.NEXT"; const val PREVIOUS = "com.musicaplayer.PREVIOUS" }
}
