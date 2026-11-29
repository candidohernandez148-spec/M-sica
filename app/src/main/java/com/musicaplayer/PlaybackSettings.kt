package com.musicaplayer

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.playbackStore by preferencesDataStore(name = "playback_preferences")

data class PlaybackPreferences(
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
    val speed: Float = 1f,
    val replayGainEnabled: Boolean = false,
    val sleepTimerEndAt: Long? = null,
    val lyricsOffsetMs: Int = 0
)

object PlaybackSettings {
    private val shuffleKey = booleanPreferencesKey("shuffle")
    private val repeatKey = intPreferencesKey("repeat_mode")
    private val speedKey = floatPreferencesKey("speed")
    private val replayGainKey = booleanPreferencesKey("replay_gain")
    private val sleepTimerKey = longPreferencesKey("sleep_timer_end_at")
    private val lyricsOffsetKey = intPreferencesKey("lyrics_offset_ms")

    fun observe(context: Context) = context.playbackStore.data.map { p ->
        PlaybackPreferences(
            shuffle = p[shuffleKey] ?: false,
            repeatMode = (p[repeatKey] ?: 0).coerceIn(0, 2),
            speed = (p[speedKey] ?: 1f).coerceIn(0.5f, 2f),
            replayGainEnabled = p[replayGainKey] ?: false,
            sleepTimerEndAt = p[sleepTimerKey],
            lyricsOffsetMs = (p[lyricsOffsetKey] ?: 0).coerceIn(-5000, 5000)
        )
    }

    suspend fun save(context: Context, value: PlaybackPreferences) {
        context.playbackStore.edit { p ->
            p[shuffleKey] = value.shuffle
            p[repeatKey] = value.repeatMode.coerceIn(0, 2)
            p[speedKey] = value.speed.coerceIn(0.5f, 2f)
            p[replayGainKey] = value.replayGainEnabled
            if (value.sleepTimerEndAt == null) p.remove(sleepTimerKey) else p[sleepTimerKey] = value.sleepTimerEndAt
            p[lyricsOffsetKey] = value.lyricsOffsetMs.coerceIn(-5000, 5000)
        }
    }

    suspend fun setSleepTimerEndAt(context: Context, endAt: Long?) {
        context.playbackStore.edit { p ->
            if (endAt == null) p.remove(sleepTimerKey) else p[sleepTimerKey] = endAt
        }
    }
}
