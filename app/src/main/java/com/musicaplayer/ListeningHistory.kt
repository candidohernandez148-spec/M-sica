package com.musicaplayer

import android.content.Context
import org.json.JSONObject

data class ListeningHistoryEntry(
    val playCount: Int,
    val lastPlayedAt: Long
)

/** Small, private listening profile stored only on this device. */
object ListeningHistory {
    private const val PREFS = "mornye_listening_history"
    private const val KEY = "tracks"
    private const val MAX_TRACKS = 1_500
    private const val RETENTION_MS = 365L * 24L * 60L * 60L * 1_000L
    private const val MAX_PLAY_COUNT = 100_000

    fun read(context: Context): Map<String, ListeningHistoryEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val uri = keys.next()
                    val item = json.optJSONObject(uri) ?: continue
                    val count = item.optInt("count", 0).coerceIn(0, MAX_PLAY_COUNT)
                    val lastPlayed = item.optLong("last", 0L).coerceAtLeast(0L)
                    if (count > 0 && lastPlayed > 0L) {
                        put(uri, ListeningHistoryEntry(count, lastPlayed))
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun record(context: Context, track: LocalMusicTrack) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = runCatching { JSONObject(prefs.getString(KEY, null) ?: "{}") }
            .getOrDefault(JSONObject())
        val uri = track.uri.toString()
        val previous = json.optJSONObject(uri) ?: JSONObject()
        val now = System.currentTimeMillis()
        val last = previous.optLong("last", 0L)
        val increment = if (now - last < 60_000L) 0 else 1
        val count = (previous.optInt("count", 0).coerceAtLeast(0) + increment)
            .coerceAtMost(MAX_PLAY_COUNT)
        json.put(uri, JSONObject().put("count", count).put("last", now))

        // Keep the private profile bounded on large libraries and discard
        // tracks that have not been heard for more than one year.
        val cutoff = now - RETENTION_MS
        val entries = mutableListOf<Pair<String, Long>>()
        val expiredKeys = mutableListOf<String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val item = json.optJSONObject(key)
            val timestamp = item?.optLong("last", 0L) ?: 0L
            if (key != uri && (timestamp <= cutoff || timestamp <= 0L)) {
                expiredKeys += key
            } else if (key != uri) {
                entries += key to timestamp
            }
        }
        expiredKeys.forEach(json::remove)
        val excess = (entries.size + 1 - MAX_TRACKS).coerceAtLeast(0)
        if (excess > 0) {
            entries.sortedBy { it.second }.take(excess).forEach { (key, _) -> json.remove(key) }
        }
        prefs.edit().putString(KEY, json.toString()).apply()
    }
}
