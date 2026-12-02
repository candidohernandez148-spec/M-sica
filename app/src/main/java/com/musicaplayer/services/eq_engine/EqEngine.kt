package com.musicaplayer.services.eq_engine

import com.musicaplayer.EqualizerPreferences
import com.musicaplayer.EqualizerPresets
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EqEngine @Inject constructor() {
    fun normalize(preferences: EqualizerPreferences): EqualizerPreferences {
        val presetLevels = resolvePreset(preferences.preset)
        val levels = if (preferences.preset == "Personalizado") {
            preferences.levels.map { it.coerceIn(-12, 12) }.take(10).let { values ->
                if (values.size == 10) values else EqualizerPresets.flat
            }
        } else {
            presetLevels
        }

        return preferences.copy(levels = levels)
    }

    fun resolvePreset(preset: String): List<Int> = EqualizerPresets.values[preset] ?: EqualizerPresets.flat
}
