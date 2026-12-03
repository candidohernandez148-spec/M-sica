package com.musicaplayer.feature.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.musicaplayer.MusicaColors
import com.musicaplayer.MusicaGlassSurface
import com.musicaplayer.MusicaUiPreferences
import com.musicaplayer.MusicaBackRow
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn

@Composable
fun MusicaSettingsScreen(
    currentVersion: String,
    checkingUpdates: Boolean,
    onBack: () -> Unit,
    onOpenAudioSettings: () -> Unit,
    onRescanLibrary: () -> Unit,
    onChooseFolder: () -> Unit,
    onCheckUpdates: () -> Unit,
    onOpenAbout: () -> Unit,
    uiPreferences: MusicaUiPreferences,
    styleMessage: String?,
    onUiPreferencesChange: (MusicaUiPreferences) -> Unit,
    onImportStyle: () -> Unit,
    onExportStyle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MusicaBackRow("Volver", onBack = onBack)
            Text(
                "Ajustes",
                color = MusicaColors.text,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Personaliza tu experiencia de escucha.",
                color = MusicaColors.secondary,
                fontSize = 13.sp
            )
        }

        SettingsSection("Apariencia") {
            SettingsChoiceRow(
                title = "Tema",
                selected = uiPreferences.themeMode,
                options = listOf("system" to "Sistema", "dark" to "Oscuro", "light" to "Claro"),
                onSelected = { onUiPreferencesChange(uiPreferences.copy(themeMode = it)) }
            )
            SettingsChoiceRow(
                title = "Estilo de color",
                selected = uiPreferences.styleName,
                options = listOf("warm" to "Cálido", "ocean" to "Océano", "forest" to "Bosque", "violet" to "Violeta"),
                onSelected = { onUiPreferencesChange(uiPreferences.copy(styleName = it)) }
            )
            SettingsToggleRow(
                title = "Colores dinámicos de la portada",
                enabled = uiPreferences.dynamicColors,
                onToggle = { onUiPreferencesChange(uiPreferences.copy(dynamicColors = it)) }
            )
            SettingsChoiceRow(
                title = "Diseño de compositores y audiolibros",
                selected = uiPreferences.detailLayout,
                options = listOf("list" to "Lista", "grid" to "Cuadrícula"),
                onSelected = { onUiPreferencesChange(uiPreferences.copy(detailLayout = it)) }
            )
            SettingsAction("Exportar estilo", "Guardar el tema como archivo local para compartirlo", onClick = onExportStyle)
            SettingsAction("Importar estilo", "Aplicar un archivo de estilo de Música", onClick = onImportStyle)
            Text(
                styleMessage ?: "La tipografía usa las fuentes del sistema; no se descargan fuentes ni recursos externos.",
                color = MusicaColors.secondary,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        SettingsSection("Controles del reproductor") {
            SettingsToggleRow("Mini reproductor · Aleatorio", uiPreferences.miniShowShuffle) { onUiPreferencesChange(uiPreferences.copy(miniShowShuffle = it)) }
            SettingsToggleRow("Mini reproductor · Anterior", uiPreferences.miniShowPrevious) { onUiPreferencesChange(uiPreferences.copy(miniShowPrevious = it)) }
            SettingsToggleRow("Mini reproductor · Siguiente", uiPreferences.miniShowNext) { onUiPreferencesChange(uiPreferences.copy(miniShowNext = it)) }
            SettingsToggleRow("Reproductor · Aleatorio", uiPreferences.nowPlayingShowShuffle) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowShuffle = it)) }
            SettingsToggleRow("Reproductor · Anterior", uiPreferences.nowPlayingShowPrevious) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowPrevious = it)) }
            SettingsToggleRow("Reproductor · Siguiente", uiPreferences.nowPlayingShowNext) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowNext = it)) }
            SettingsToggleRow("Reproductor · Repetir", uiPreferences.nowPlayingShowRepeat) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowRepeat = it)) }
            SettingsToggleRow("Reproductor · Letras", uiPreferences.nowPlayingShowLyrics) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowLyrics = it)) }
            SettingsToggleRow("Reproductor · Audio", uiPreferences.nowPlayingShowAudio) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowAudio = it)) }
            SettingsToggleRow("Reproductor · Cola", uiPreferences.nowPlayingShowQueue) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowQueue = it)) }
            SettingsChoiceRow("Toque en portada", uiPreferences.artworkTapAction, listOf("none" to "Nada", "pause" to "Play/Pausa", "favorite" to "Favorito")) {
                onUiPreferencesChange(uiPreferences.copy(artworkTapAction = it))
            }
            SettingsChoiceRow("Doble toque en portada", uiPreferences.artworkDoubleTapAction, listOf("none" to "Nada", "pause" to "Play/Pausa", "favorite" to "Favorito")) {
                onUiPreferencesChange(uiPreferences.copy(artworkDoubleTapAction = it))
            }
            SettingsChoiceRow("Deslizar portada", uiPreferences.artworkSwipeAction, listOf("skip" to "Cambiar pista", "none" to "Desactivado")) {
                onUiPreferencesChange(uiPreferences.copy(artworkSwipeAction = it))
            }
        }

        SettingsSection("Audio y reproducción") {
            SettingsAction(
                title = "Audio y reproducción",
                subtitle = "Ecualizador, temporizador y sincronización de letras",
                onClick = onOpenAudioSettings
            )
        }

        SettingsSection("Biblioteca local") {
            SettingsAction("Actualizar biblioteca", "Buscar cambios en la carpeta seleccionada", onClick = onRescanLibrary)
            SettingsAction("Elegir carpeta de música", "Seleccionar o cambiar la carpeta de la biblioteca", onClick = onChooseFolder)
        }

        SettingsSection("Actualizaciones") {
            SettingsAction(
                title = if (checkingUpdates) "Buscando actualizaciones…" else "Buscar actualizaciones",
                subtitle = "Versión instalada: $currentVersion",
                enabled = !checkingUpdates,
                onClick = onCheckUpdates,
                trailing = if (checkingUpdates) {
                    { CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp) }
                } else null
            )
        }

        SettingsSection("Acerca de Música", showLogo = true) {
            SettingsAction(
                title = "Información de la aplicación",
                subtitle = "Versión, repositorio y opciones para reportar problemas",
                onClick = onOpenAbout
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    showLogo: Boolean = false,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showLogo) {
                Image(
                    painter = painterResource(R.drawable.musica_app_logo),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                title.uppercase(),
                color = MusicaColors.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
        }
        MusicaGlassSurface(
            color = MusicaColors.surface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(content = { content() })
        }
    }
}

@Composable
private fun SettingsAction(
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MusicaColors.secondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (trailing != null) {
            Spacer(Modifier.size(12.dp))
            trailing()
        } else {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = MusicaColors.secondary,
                modifier = Modifier.padding(start = 12.dp).size(22.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsChoiceRow(
    title: String,
    selected: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, color = MusicaColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelected(value) },
                    label = { Text(label, fontSize = 12.sp, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        labelColor = MusicaColors.text,
                        selectedContainerColor = MusicaColors.accentSurface,
                        selectedLabelColor = MusicaColors.accent
                    )
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = enabled, role = Role.Switch, onValueChange = onToggle)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            title,
            color = MusicaColors.text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = enabled, onCheckedChange = null)
    }
}
