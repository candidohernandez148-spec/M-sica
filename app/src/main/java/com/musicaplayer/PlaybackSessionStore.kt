package com.musicaplayer

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray

private val Context.playbackSessionStore by preferencesDataStore(name = "playback_session")

data class PlaybackSessionSnapshot(
    val queueUris: List<String> = emptyList(),
    val currentIndex: Int = 0,
    val positionMs: Long = 0L,
    val playWhenReady: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = 0
)

object PlaybackSessionStore {
    private val queueKey = stringPreferencesKey("queue_uris")
    private val currentIndexKey = intPreferencesKey("current_index")
    private val positionKey = longPreferencesKey("position_ms")
    private val playWhenReadyKey = booleanPreferencesKey("play_when_ready")
    private val shuffleKey = booleanPreferencesKey("shuffle_enabled")
    private val repeatKey = intPreferencesKey("repeat_mode")

    suspend fun read(context: Context): PlaybackSessionSnapshot {
        val preferences = context.playbackSessionStore.data.first()
        val queue = runCatching {
            val json = JSONArray(preferences[queueKey] ?: "[]")
            List(json.length()) { index -> json.getString(index) }.filter(String::isNotBlank)
        }.getOrDefault(emptyList())
        return PlaybackSessionSnapshot(
            queueUris = queue,
            currentIndex = (preferences[currentIndexKey] ?: 0).coerceIn(0, (queue.size - 1).coerceAtLeast(0)),
            positionMs = (preferences[positionKey] ?: 0L).coerceAtLeast(0L),
            playWhenReady = preferences[playWhenReadyKey] ?: false,
            shuffleEnabled = preferences[shuffleKey] ?: false,
            repeatMode = (preferences[repeatKey] ?: 0).coerceIn(0, 2)
        )
    }

    suspend fun save(context: Context, snapshot: PlaybackSessionSnapshot) {
        context.playbackSessionStore.edit { preferences ->
            preferences[queueKey] = JSONArray(snapshot.queueUris).toString()
            preferences[currentIndexKey] = snapshot.currentIndex.coerceIn(0, (snapshot.queueUris.size - 1).coerceAtLeast(0))
            preferences[positionKey] = snapshot.positionMs.coerceAtLeast(0L)
            preferences[playWhenReadyKey] = snapshot.playWhenReady && snapshot.queueUris.isNotEmpty()
            preferences[shuffleKey] = snapshot.shuffleEnabled
            preferences[repeatKey] = snapshot.repeatMode.coerceIn(0, 2)
        }
    }
}
