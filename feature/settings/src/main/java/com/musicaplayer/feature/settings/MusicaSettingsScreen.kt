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
