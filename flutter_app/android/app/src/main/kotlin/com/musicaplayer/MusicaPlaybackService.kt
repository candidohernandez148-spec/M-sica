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
            PLAY -> intent.data?.let { uri ->
                val metadata = MediaMetadata.Builder().setTitle(intent.getStringExtra("title") ?: "Música")
                    .setArtist(intent.getStringExtra("artist") ?: "Artista desconocido").build()
                player?.setMediaItem(MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build())
                player?.prepare(); player?.play()
            }
            PAUSE -> player?.pause()
            RESUME -> player?.play()
        }
        return super.onStartCommand(intent, flags, startId)
    }
    override fun onDestroy() {
        session?.release(); session = null; player?.release(); player = null; super.onDestroy()
    }
    companion object { const val PLAY = "com.musicaplayer.PLAY"; const val PAUSE = "com.musicaplayer.PAUSE"; const val RESUME = "com.musicaplayer.RESUME" }
}
