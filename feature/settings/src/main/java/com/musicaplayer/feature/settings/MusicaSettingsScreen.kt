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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) {
                Text("Volver", color = MusicaColors.accent)
            }
            Text(
                "Personaliza tu experiencia de escucha.",
                color = MusicaColors.secondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            Spacer(Modifier.size(8.dp))
            Text(
                "Ajustes",
                color = MusicaColors.text,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold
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
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        SettingsSection("Controles del reproductor") {
            SettingsToggleRow("Mini-player: aleatorio", uiPreferences.miniShowShuffle) { onUiPreferencesChange(uiPreferences.copy(miniShowShuffle = it)) }
            SettingsToggleRow("Mini-player: anterior", uiPreferences.miniShowPrevious) { onUiPreferencesChange(uiPreferences.copy(miniShowPrevious = it)) }
            SettingsToggleRow("Mini-player: siguiente", uiPreferences.miniShowNext) { onUiPreferencesChange(uiPreferences.copy(miniShowNext = it)) }
            SettingsToggleRow("Now Playing: aleatorio", uiPreferences.nowPlayingShowShuffle) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowShuffle = it)) }
            SettingsToggleRow("Now Playing: anterior", uiPreferences.nowPlayingShowPrevious) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowPrevious = it)) }
            SettingsToggleRow("Now Playing: siguiente", uiPreferences.nowPlayingShowNext) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowNext = it)) }
            SettingsToggleRow("Now Playing: repetir", uiPreferences.nowPlayingShowRepeat) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowRepeat = it)) }
            SettingsToggleRow("Now Playing: letras", uiPreferences.nowPlayingShowLyrics) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowLyrics = it)) }
            SettingsToggleRow("Now Playing: audio", uiPreferences.nowPlayingShowAudio) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowAudio = it)) }
            SettingsToggleRow("Now Playing: cola", uiPreferences.nowPlayingShowQueue) { onUiPreferencesChange(uiPreferences.copy(nowPlayingShowQueue = it)) }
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
            SettingsAction(
                title = "Actualizar biblioteca",
                subtitle = "Buscar cambios en la carpeta seleccionada",
                onClick = onRescanLibrary
            )
            SettingsAction(
                title = "Elegir carpeta de música",
                subtitle = "Seleccionar o cambiar la carpeta de la biblioteca",
                onClick = onChooseFolder
            )
        }

        SettingsSection("Actualizaciones") {
            SettingsAction(
                title = if (checkingUpdates) "Buscando actualizaciones…" else "Buscar actualizaciones",
                subtitle = "Versión instalada: $currentVersion",
                enabled = !checkingUpdates,
                onClick = onCheckUpdates,
                trailing = if (checkingUpdates) {
                    { CircularProgressIndicator(Modifier.size(20.dp), color = MusicaColors.accent, strokeWidth = 2.dp) }
                } else {
                    null
                }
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = MusicaColors.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                subtitle,
                color = MusicaColors.secondary,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
        if (trailing != null) {
            trailing()
        } else {
            Text(
                "›",
                color = MusicaColors.secondary,
                fontSize = 24.sp,
                modifier = Modifier.padding(start = 12.dp).clearAndSetSemantics { }
            )
        }
    }
}


@Composable
private fun SettingsChoiceRow(
    title: String,
    selected: String,
    options: List<Pair<String, String>>,
    onSelected: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, color = MusicaColors.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (value, label) ->
                TextButton(onClick = { onSelected(value) }) {
                    Text(label, color = if (selected == value) MusicaColors.accent else MusicaColors.secondary, fontSize = 12.sp)
                }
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
        Modifier.fillMaxWidth().clickable(role = Role.Button) { onToggle(!enabled) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = MusicaColors.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = { onToggle(!enabled) }) {
            Text(if (enabled) "Activado" else "Desactivado", color = if (enabled) MusicaColors.accent else MusicaColors.secondary, fontSize = 12.sp)
        }
    }
}
