package com.musicaplayer

import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var equalizer: Equalizer? = null
    private var audioSessionId: Int = 0
    private var equalizerPreferences = EqualizerPreferences()
    private var qualityMode = AudioQualityMode.BIT_PERFECT_AUTO
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            setHandleAudioBecomingNoisy(true)
            setPauseAtEndOfMediaItems(false)
        }
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (this@PlaybackService.audioSessionId != audioSessionId) {
                    runCatching { equalizer?.release() }
                    equalizer = null
                }
                this@PlaybackService.audioSessionId = audioSessionId
                applyEqualizer()
            }
        })
        mediaSession = MediaSession.Builder(this, player).build()
        serviceScope.launch {
            AudioQualitySettings.mode(this@PlaybackService).collectLatest {
                qualityMode = it
                applyEqualizer()
            }
        }
        serviceScope.launch {
            EqualizerSettings.observe(this@PlaybackService).collectLatest {
                equalizerPreferences = it
                applyEqualizer()
            }
        }
        serviceScope.launch {
            PlaybackSettings.observe(this@PlaybackService)
                .map { it.sleepTimerEndAt }
                .distinctUntilChanged()
                .collectLatest { deadline ->
                    if (deadline != null) {
                        delay((deadline - System.currentTimeMillis()).coerceAtLeast(0L))
                        mediaSession?.player?.pause()
                        PlaybackSettings.setSleepTimerEndAt(this@PlaybackService, null)
                    }
                }
        }
    }

    private fun applyEqualizer() {
        if (!equalizerPreferences.enabled || !AudioQualityPolicy.effectsAllowed(qualityMode) || audioSessionId <= 0) {
            runCatching { equalizer?.enabled = false }
            runCatching { equalizer?.release() }
            equalizer = null
            return
        }
        runCatching {
            if (equalizer == null) equalizer = Equalizer(0, audioSessionId)
            val effect = equalizer ?: return
            effect.enabled = true
            val bandCount = effect.numberOfBands.toInt()
            val frequencies = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
            val range = effect.bandLevelRange
            for (band in 0 until bandCount) {
                val centerHz = effect.getCenterFreq(band.toShort()).toInt() / 1000
                val virtualIndex = frequencies.indices.minByOrNull { kotlin.math.abs(frequencies[it] - centerHz) } ?: 0
                val targetMillibels = equalizerPreferences.levels[virtualIndex] * 100
                val clamped = targetMillibels.coerceIn(range[0].toInt(), range[1].toInt())
                effect.setBandLevel(band.toShort(), clamped.toShort())
            }
        }.onFailure {
            runCatching { equalizer?.release() }
            equalizer = null
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        serviceScope.cancel()
        runCatching { equalizer?.enabled = false }
        runCatching { equalizer?.release() }
        equalizer = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
