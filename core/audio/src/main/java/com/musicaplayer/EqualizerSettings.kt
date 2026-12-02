package com.musicaplayer

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.equalizerStore by preferencesDataStore(name = "equalizer_preferences")

data class EqualizerPreferences(
    val enabled: Boolean = false,
    val preset: String = "Plano",
    val levels: List<Int> = EqualizerPresets.flat
)

object EqualizerPresets {
    val flat = List(10) { 0 }
    val values: Map<String, List<Int>> = linkedMapOf(
        "Plano" to flat,
        "Rock" to listOf(4, 3, 1, -1, -2, 1, 3, 4, 4, 4),
        "Pop" to listOf(-1, 1, 3, 4, 2, -1, -1, 1, 2, 3),
        "Jazz" to listOf(3, 2, 1, 2, -2, -2, 0, 1, 3, 4),
        "Clásico" to listOf(4, 3, 2, 1, -1, -1, 0, 2, 3, 4),
        "Bass Boost" to listOf(8, 6, 4, 1, 0, 0, 0, 0, 0, 0)
    )
}

object EqualizerSettings {
    private val enabledKey = booleanPreferencesKey("enabled")
    private val presetKey = stringPreferencesKey("preset")
    private val levelsKey = stringPreferencesKey("levels")

    fun observe(context: Context) = context.equalizerStore.data.map { prefs ->
        val levels = prefs[levelsKey]?.split(",")?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 10 } ?: EqualizerPresets.flat
        EqualizerPreferences(
            enabled = prefs[enabledKey] ?: false,
            preset = prefs[presetKey]?.takeIf { it in EqualizerPresets.values || it == "Personalizado" } ?: "Plano",
            levels = levels.map { it.coerceIn(-12, 12) }
        )
    }

    suspend fun save(context: Context, value: EqualizerPreferences) {
        context.equalizerStore.edit { prefs ->
            prefs[enabledKey] = value.enabled
            prefs[presetKey] = value.preset
            prefs[levelsKey] = value.levels.take(10).map { it.coerceIn(-12, 12) }.joinToString(",")
        }
    }
}
