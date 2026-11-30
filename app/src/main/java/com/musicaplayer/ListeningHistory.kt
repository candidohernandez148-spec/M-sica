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
                    put(uri, ListeningHistoryEntry(item.optInt("count", 0), item.optLong("last", 0L)))
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun record(context: Context, track: LocalMusicTrack) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = runCatching { JSONObject(prefs.getString(KEY, null) ?: "{}") }.getOrDefault(JSONObject())
        val uri = track.uri.toString()
        val previous = json.optJSONObject(uri) ?: JSONObject()
        val now = System.currentTimeMillis()
        val last = previous.optLong("last", 0L)
        val count = previous.optInt("count", 0) + if (now - last < 60_000L) 0 else 1
        json.put(uri, JSONObject().put("count", count).put("last", now))
        prefs.edit().putString(KEY, json.toString()).apply()
    }
}
