package com.musicaplayer

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.musicaUiStore by preferencesDataStore(name = "musica_ui_preferences")

data class MusicaUiPreferences(
    val themeMode: String = "system",
    val styleName: String = "warm",
    val dynamicColors: Boolean = true,
    val detailLayout: String = "list",
    val miniShowShuffle: Boolean = true,
    val miniShowPrevious: Boolean = false,
    val miniShowNext: Boolean = true,
    val nowPlayingShowShuffle: Boolean = true,
    val nowPlayingShowPrevious: Boolean = true,
    val nowPlayingShowNext: Boolean = true,
    val nowPlayingShowRepeat: Boolean = true,
    val nowPlayingShowLyrics: Boolean = true,
    val nowPlayingShowAudio: Boolean = true,
    val nowPlayingShowQueue: Boolean = true,
    val artworkTapAction: String = "none",
    val artworkDoubleTapAction: String = "favorite",
    val artworkSwipeAction: String = "skip"
)

object MusicaUiSettings {
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val styleNameKey = stringPreferencesKey("style_name")
    private val dynamicColorsKey = booleanPreferencesKey("dynamic_colors")
    private val detailLayoutKey = stringPreferencesKey("detail_layout")
    private val miniShuffleKey = booleanPreferencesKey("mini_shuffle")
    private val miniPreviousKey = booleanPreferencesKey("mini_previous")
    private val miniNextKey = booleanPreferencesKey("mini_next")
    private val nowShuffleKey = booleanPreferencesKey("now_shuffle")
    private val nowPreviousKey = booleanPreferencesKey("now_previous")
    private val nowNextKey = booleanPreferencesKey("now_next")
    private val nowRepeatKey = booleanPreferencesKey("now_repeat")
    private val nowLyricsKey = booleanPreferencesKey("now_lyrics")
    private val nowAudioKey = booleanPreferencesKey("now_audio")
    private val nowQueueKey = booleanPreferencesKey("now_queue")
    private val tapActionKey = stringPreferencesKey("artwork_tap")
    private val doubleTapActionKey = stringPreferencesKey("artwork_double_tap")
    private val swipeActionKey = stringPreferencesKey("artwork_swipe")

    fun observe(context: Context) = context.musicaUiStore.data.map { p ->
        MusicaUiPreferences(
            themeMode = p[themeModeKey] ?: "system",
            styleName = p[styleNameKey] ?: "warm",
            dynamicColors = p[dynamicColorsKey] ?: true,
            detailLayout = p[detailLayoutKey] ?: "list",
            miniShowShuffle = p[miniShuffleKey] ?: true,
            miniShowPrevious = p[miniPreviousKey] ?: false,
            miniShowNext = p[miniNextKey] ?: true,
            nowPlayingShowShuffle = p[nowShuffleKey] ?: true,
            nowPlayingShowPrevious = p[nowPreviousKey] ?: true,
            nowPlayingShowNext = p[nowNextKey] ?: true,
            nowPlayingShowRepeat = p[nowRepeatKey] ?: true,
            nowPlayingShowLyrics = p[nowLyricsKey] ?: true,
            nowPlayingShowAudio = p[nowAudioKey] ?: true,
            nowPlayingShowQueue = p[nowQueueKey] ?: true,
            artworkTapAction = p[tapActionKey] ?: "none",
            artworkDoubleTapAction = p[doubleTapActionKey] ?: "favorite",
            artworkSwipeAction = p[swipeActionKey] ?: "skip"
        )
    }

    suspend fun save(context: Context, value: MusicaUiPreferences) {
        context.musicaUiStore.edit { p ->
            p[themeModeKey] = value.themeMode.takeIf { it in setOf("system", "dark", "light") } ?: "system"
            p[styleNameKey] = value.styleName.takeIf { it in setOf("warm", "ocean", "forest", "violet") } ?: "warm"
            p[dynamicColorsKey] = value.dynamicColors
            p[detailLayoutKey] = value.detailLayout.takeIf { it in setOf("list", "grid") } ?: "list"
            p[miniShuffleKey] = value.miniShowShuffle
            p[miniPreviousKey] = value.miniShowPrevious
            p[miniNextKey] = value.miniShowNext
            p[nowShuffleKey] = value.nowPlayingShowShuffle
            p[nowPreviousKey] = value.nowPlayingShowPrevious
            p[nowNextKey] = value.nowPlayingShowNext
            p[nowRepeatKey] = value.nowPlayingShowRepeat
            p[nowLyricsKey] = value.nowPlayingShowLyrics
            p[nowAudioKey] = value.nowPlayingShowAudio
            p[nowQueueKey] = value.nowPlayingShowQueue
            p[tapActionKey] = value.artworkTapAction.takeIf { it in setOf("none", "pause", "favorite") } ?: "none"
            p[doubleTapActionKey] = value.artworkDoubleTapAction.takeIf { it in setOf("none", "pause", "favorite") } ?: "favorite"
            p[swipeActionKey] = value.artworkSwipeAction.takeIf { it in setOf("none", "skip") } ?: "skip"
        }
    }

    fun styleAccent(styleName: String): Color = when (styleName) {
        "ocean" -> Color(0xFF83BBD0)
        "forest" -> Color(0xFF9DBB91)
        "violet" -> Color(0xFFB6A0D8)
        else -> Color(0xFFE2C28D)
    }

    fun encodeStyle(value: MusicaUiPreferences): String = JSONObject()
        .put("format", "musica-style")
        .put("version", 1)
        .put("themeMode", value.themeMode)
        .put("styleName", value.styleName)
        .put("dynamicColors", value.dynamicColors)
        .toString(2)

    fun decodeStyle(source: String, current: MusicaUiPreferences): MusicaUiPreferences? = runCatching {
        val json = JSONObject(source)
        require(json.optString("format") == "musica-style")
        require(json.optInt("version") == 1)
        current.copy(
            themeMode = json.optString("themeMode", current.themeMode),
            styleName = json.optString("styleName", current.styleName),
            dynamicColors = json.optBoolean("dynamicColors", current.dynamicColors)
        ).also {
            require(it.themeMode in setOf("system", "dark", "light"))
            require(it.styleName in setOf("warm", "ocean", "forest", "violet"))
        }
    }.getOrNull()
}
