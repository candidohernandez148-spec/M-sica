package com.musicaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.unit.sp

object MusicaColors {
    val background = Color(0xFF101113)
    val surface = Color(0xFF191B1E)
    val elevated = Color(0xFF24262A)
    val text = Color(0xFFF1F0ED)
    val secondary = Color(0xFFA5A6A4)
    val accent = Color(0xFFC5AD82)
    val divider = Color(0xFF303236)
    val glassHighlight = Color(0x1FFFFFFF)
}

@Composable
fun MusicaSectionHeader(
    title: String,
    action: String? = null,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(
            top = if (compact) 8.dp else 18.dp,
            bottom = if (compact) 4.dp else 10.dp
        ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = MusicaColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (action != null) Text(action, color = MusicaColors.accent, fontSize = 13.sp)
    }
}

@Composable
fun MusicaSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    MusicaGlassSurface(
        color = MusicaColors.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) { Column(Modifier.padding(14.dp), content = { content() }) }
}

@Composable
fun MusicaTrackText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = MusicaColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(subtitle, color = MusicaColors.secondary, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
fun MusicaGlassSurface(
    color: Color = MusicaColors.surface,
    shape: Shape = RoundedCornerShape(20.dp),
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    content: @Composable () -> Unit
) {
    val glassAlpha = if (hazeState == null) 0.94f else 0.38f
    val glassBrush = Brush.linearGradient(
        colors = listOf(
            color.copy(alpha = glassAlpha),
            color.copy(alpha = glassAlpha * 0.88f),
            color.copy(alpha = glassAlpha * 0.94f)
        )
    )
    val edgeBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.13f),
            Color.White.copy(alpha = 0.035f),
            MusicaColors.accent.copy(alpha = 0.10f)
        )
    )
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .then(if (hazeState != null) Modifier.hazeEffect(state = hazeState, shape = shape) {
                blurRadius = 30.dp
                noiseFactor = 0.05f
                fallbackTint = color.copy(alpha = 0.24f)
            } else Modifier)
            .clip(shape)
            .background(glassBrush)
            .border(1.dp, edgeBrush, shape)
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.045f))
        )
        content()
    }
}
