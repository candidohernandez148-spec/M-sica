package com.musicaplayer.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF0B0C0E)
private val SurfaceColor = Color(0xFF191B1E)
private val Accent = Color(0xFFB9A6E8)
private val PrimaryText = Color(0xFFF2F0F5)
private val SecondaryText = Color(0xFFA7A3AE)

@Composable
fun MusicaAboutScreen(
    versionName: String,
    onClose: () -> Unit,
    onOpenRepository: () -> Unit,
    onReportIssue: () -> Unit,
    onSuggestImprovement: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF1B1C1D), Background, Color(0xFF08090A)))
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp)
    ) {
        TextButton(onClick = onClose) { Text("Volver", color = Accent) }
        Spacer(Modifier.height(12.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = SurfaceColor,
            shape = RoundedCornerShape(26.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(76.dp).background(Color(0xFF292832), RoundedCornerShape(23.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("M", color = Accent, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                }
                Text("Música", color = PrimaryText, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                Text("Reproductor de música local", color = SecondaryText, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                Text("Versión $versionName", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
            }
        }
        Text("PROYECTO", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.padding(top = 26.dp, bottom = 10.dp))
        Surface(modifier = Modifier.fillMaxWidth(), color = SurfaceColor, shape = RoundedCornerShape(20.dp)) {
            Column {
                AboutAction("Repositorio", "Consultar el código fuente en GitHub", onOpenRepository)
                AboutAction("Reportar un problema", "Ayudar a corregir errores de la aplicación", onReportIssue)
                AboutAction("Sugerir una mejora", "Compartir ideas para futuras versiones", onSuggestImprovement)
            }
        }
        Text(
            "Música funciona con tu biblioteca local. El repositorio y los enlaces de ayuda se abren en Internet; escuchar tus canciones no requiere conexión.",
            color = SecondaryText,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp)
        )
    }
}

@Composable
private fun AboutAction(title: String, description: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 17.dp)
    ) {
        Text(title, color = PrimaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(description, color = SecondaryText, fontSize = 11.sp, modifier = Modifier.padding(top = 3.dp))
    }
}

@Composable
fun MusicaUpdateCheckDialog(
    checking: Boolean,
    message: String,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!checking) onClose() },
        containerColor = SurfaceColor,
        tonalElevation = 0.dp,
        title = { Text("Actualizaciones") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = Accent, strokeWidth = 2.dp)
                Text(message, color = SecondaryText, fontSize = 13.sp)
            }
        },
        confirmButton = {
            if (!checking) TextButton(onClick = onClose) { Text("Cerrar", color = Accent) }
        }
    )
}
