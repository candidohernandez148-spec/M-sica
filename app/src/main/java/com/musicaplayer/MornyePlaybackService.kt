package com.musicaplayer

import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Local playback service with persistent playback preferences and system audio effects. */
class MornyePlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var latestEqualizerPreferences = EqualizerPreferences()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true
            )
            setHandleAudioBecomingNoisy(true)
            setPauseAtEndOfMediaItems(false)
        }
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) applyEqualizer(latestEqualizerPreferences, player)
            }
        })
        session = MediaSession.Builder(this, player).build()
        serviceScope.launch {
            PlaybackSettings.observe(this@MornyePlaybackService).collectLatest { preferences ->
                player.shuffleModeEnabled = preferences.shuffle
                player.repeatMode = preferences.repeatMode
                player.setPlaybackSpeed(preferences.speed)
                preferences.sleepTimerEndAt?.let { endAt ->
                    val remaining = endAt - System.currentTimeMillis()
                    if (remaining <= 0L) {
                        player.pause()
                        PlaybackSettings.setSleepTimerEndAt(this@MornyePlaybackService, null)
                    } else {
                        delay(remaining)
                        player.pause()
                        PlaybackSettings.setSleepTimerEndAt(this@MornyePlaybackService, null)
                    }
                }
            }
        }
        serviceScope.launch {
            EqualizerSettings.observe(this@MornyePlaybackService).collectLatest { preferences ->
                latestEqualizerPreferences = preferences
                applyEqualizer(preferences, player)
            }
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

    override fun onDestroy() {
        serviceScope.cancel()
        runCatching { equalizer?.release() }
        equalizer = null
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
