package com.musicaplayer

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.audioSettingsStore by preferencesDataStore(name = "audio_settings")

enum class AudioQualityMode(val label: String) {
    BIT_PERFECT_AUTO("Bit-perfect automático · experimental"),
    ORIGINAL_QUALITY("Calidad original"),
    COMPATIBILITY("Compatibilidad")
}

object AudioQualitySettings {
    private val modeKey = stringPreferencesKey("audio_quality_mode")

    fun mode(context: Context): Flow<AudioQualityMode> =
        context.audioSettingsStore.data.map { preferences ->
            runCatching {
                AudioQualityMode.valueOf(preferences[modeKey] ?: AudioQualityMode.BIT_PERFECT_AUTO.name)
            }.getOrDefault(AudioQualityMode.BIT_PERFECT_AUTO)
        }

    suspend fun setMode(context: Context, mode: AudioQualityMode) {
        context.audioSettingsStore.edit { it[modeKey] = mode.name }
    }
}

/**
 * A conservative policy for signal-altering features. Android's standard
 * AudioTrack/Media3 route does not expose a portable guarantee of bit-perfect
 * output, so this policy never reports hardware bit-perfect as confirmed.
 */
object AudioQualityPolicy {
    fun effectsAllowed(mode: AudioQualityMode): Boolean =
        mode == AudioQualityMode.COMPATIBILITY

    fun status(mode: AudioQualityMode, bitsPerSample: Int?, sampleRate: Int?): String {
        val source = buildString {
            if (bitsPerSample != null && bitsPerSample > 0) append("${bitsPerSample}-bit")
            if (sampleRate != null && sampleRate > 0) {
                if (isNotEmpty()) append(" · ")
                append("${sampleRate / 1000.0} kHz")
            }
        }.ifBlank { "formato de origen desconocido" }

        return when (mode) {
            AudioQualityMode.BIT_PERFECT_AUTO ->
                "Origen: $source. Efectos desactivados. Bit-perfect no está verificado por la ruta estándar Media3/Android."
            AudioQualityMode.ORIGINAL_QUALITY ->
                "Origen: $source. Sin efectos; Android o la salida USB-C/Bluetooth todavía pueden convertir, comprimir o remuestrear la señal."
            AudioQualityMode.COMPATIBILITY ->
                "Origen: $source. Se permiten procesamiento y efectos para máxima compatibilidad."
        }
    }
}
