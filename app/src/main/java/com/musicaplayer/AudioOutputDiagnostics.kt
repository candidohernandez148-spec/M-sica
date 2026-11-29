package com.musicaplayer

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build

data class AudioOutputDevice(
    val name: String,
    val type: String,
    val sampleRates: List<Int>,
    val encodings: List<String>
)

data class AudioOutputSnapshot(
    val devices: List<AudioOutputDevice>,
    val systemDefaultSampleRateHz: Int?,
    val isAndroidPredictedRoute: Boolean
)

/**
 * Reports Android's declared output capabilities and, on API 33+, the devices
 * Android predicts for media attributes. This is not proof of the active
 * AudioTrack format or a bit-perfect signal path.
 */
object AudioOutputDiagnostics {
    fun read(audioManager: AudioManager): AudioOutputSnapshot {
        val connected = runCatching {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.isSink }
        }.getOrDefault(emptyList())

        val predicted = if (Build.VERSION.SDK_INT >= 33) {
            runCatching {
                audioManager.getAudioDevicesForAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val usePredicted = predicted.isNotEmpty()
        val devices = (if (usePredicted) predicted else connected)
            .distinctBy { it.id }
            .map { device ->
                AudioOutputDevice(
                    name = device.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Dispositivo de audio",
                    type = typeLabel(device.type),
                    sampleRates = device.sampleRates.toList().sorted(),
                    encodings = device.encodings.toList().mapNotNull(::encodingLabel).distinct()
                )
            }

        val defaultRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            ?.toIntOrNull()
            ?.takeIf { it > 0 }

        return AudioOutputSnapshot(
            devices = devices,
            systemDefaultSampleRateHz = defaultRate,
            isAndroidPredictedRoute = usePredicted
        )
    }

    private fun typeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Altavoz del teléfono"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Auricular del teléfono"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Auriculares cableados"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Auriculares con micrófono"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "Dispositivo USB de audio"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "Auriculares USB (incluido USB-C)"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth estéreo"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth manos libres"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Salida analógica"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Salida digital"
        AudioDeviceInfo.TYPE_DOCK -> "Base / dock"
        AudioDeviceInfo.TYPE_AUX_LINE -> "Entrada/salida auxiliar"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Auriculares Bluetooth LE"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Altavoz Bluetooth LE"
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Bluetooth LE Broadcast"
        else -> "Salida de audio"
    }

    private fun encodingLabel(encoding: Int): String? = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM float (precisión de al menos 24-bit)"
        else -> null
    }
}
