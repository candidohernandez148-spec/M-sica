package com.musicaplayer.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.musicaplayer.PlaybackPreferences
import com.musicaplayer.PlaybackSettings
import com.musicaplayer.EqualizerPreferences
import com.musicaplayer.EqualizerSettings
import com.musicaplayer.EqualizerPresets
import com.musicaplayer.MusicaColors
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.PaddingValues

@Composable
fun MusicaAudioSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var playback by remember { mutableStateOf(PlaybackPreferences()) }
    var equalizer by remember { mutableStateOf(EqualizerPreferences()) }

    LaunchedEffect(context) {
        playback = PlaybackSettings.observe(context).first()
        equalizer = EqualizerSettings.observe(context).first()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MusicaColors.surface,
        tonalElevation = 8.dp,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Audio y reproducción", fontWeight = FontWeight.Bold, color = MusicaColors.text) },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Temporizador", fontWeight = FontWeight.SemiBold, color = MusicaColors.text)
                Text(
                    playback.sleepTimerEndAt?.let { endAt ->
                        "Se detendrá en aproximadamente ${((endAt - System.currentTimeMillis()).coerceAtLeast(0L) / 60_000L)} min"
                    } ?: "Sin temporizador activo",
                    fontSize = 12.sp, color = MusicaColors.secondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    listOf(15, 30, 45, 60).forEach { minutes ->
                        TextButton(onClick = {
                            val endAt = System.currentTimeMillis() + minutes * 60_000L
                            playback = playback.copy(sleepTimerEndAt = endAt)
                            scope.launch { PlaybackSettings.setSleepTimerEndAt(context, endAt) }
                        }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 2.dp)) {
                            Text("$minutes min", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                if (playback.sleepTimerEndAt != null) {
                    TextButton(onClick = {
                        playback = playback.copy(sleepTimerEndAt = null)
                        scope.launch { PlaybackSettings.setSleepTimerEndAt(context, null) }
                    }) { Text("Cancelar temporizador") }
                }
                Text("Velocidad · ${"%.2f".format(playback.speed)}×", fontWeight = FontWeight.SemiBold, color = MusicaColors.text)
                Slider(
                    value = playback.speed,
                    onValueChange = { value ->
                        playback = playback.copy(speed = value)
                    },
                    onValueChangeFinished = {
                        val updated = playback
                        scope.launch { PlaybackSettings.save(context, updated) }
                    },
                    valueRange = 0.5f..2f
                )
                Text(
                    "Sincronización de letras · %+.1f s".format(playback.lyricsOffsetMs / 1000f),
                    fontWeight = FontWeight.SemiBold,
                    color = MusicaColors.text
                )
                Text(
                    "Positivo: retrasa la letra. Negativo: la adelanta.",
                    fontSize = 12.sp,
                    color = MusicaColors.secondary
                )
                Slider(
                    value = playback.lyricsOffsetMs.toFloat(),
                    onValueChange = { value ->
                        playback = playback.copy(lyricsOffsetMs = value.toInt().coerceIn(-5000, 5000))
                    },
                    onValueChangeFinished = {
                        val updated = playback
                        scope.launch { PlaybackSettings.save(context, updated) }
                    },
                    valueRange = -5000f..5000f,
                    steps = 99
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ecualizador", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = MusicaColors.text)
                    Switch(checked = equalizer.enabled, onCheckedChange = { enabled ->
                        equalizer = equalizer.copy(enabled = enabled)
                        scope.launch { EqualizerSettings.save(context, equalizer) }
                    })
                }
                Text("Preajustes", fontSize = 12.sp, color = MusicaColors.secondary)
                EqualizerPresets.values.keys.chunked(3).forEach { presets ->
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        presets.forEach { preset ->
                            TextButton(onClick = {
                                equalizer = equalizer.copy(preset = preset, levels = EqualizerPresets.values.getValue(preset))
                                scope.launch { EqualizerSettings.save(context, equalizer) }
                            }, modifier = Modifier.weight(1f)) { Text(preset, fontSize = 10.sp, maxLines = 1) }
                        }
                        repeat(3 - presets.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text(
                    "El ecualizador depende del efecto de audio disponible en Android y de la ruta de salida.",
                    fontSize = 11.sp, color = MusicaColors.secondary
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } }
    )
}
