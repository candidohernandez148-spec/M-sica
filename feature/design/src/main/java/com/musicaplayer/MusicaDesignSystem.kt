package com.musicaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

object MusicaColors {
    val background = Color(0xFF101217)
    val surface = Color(0xFF1B1E25)
    val elevated = Color(0xFF292C34)
    val text = Color(0xFFF7F2EB)
    val secondary = Color(0xFFB5B2B0)
    val accent = Color(0xFFE2C28D)
    val divider = Color(0xFF383A41)
    val accentSurface = Color(0xFF38312B)
    val glassHighlight = Color(0x1FFFFFFF)
}

object MusicaGlassDefaults {
    val Tint = Color.White.copy(alpha = 0.07f)
    val BorderGradient = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.18f),
            Color.White.copy(alpha = 0.04f),
            MusicaColors.accent.copy(alpha = 0.12f)
        )
    )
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
        Text(title, color = MusicaColors.text, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) Text(action, color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
fun MusicaEmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(MusicaColors.accentSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MusicaColors.accent, modifier = Modifier.size(30.dp))
        }
        Text(title, color = MusicaColors.text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        Text(description, color = MusicaColors.secondary, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
        if (action != null) {
            Box(Modifier.padding(top = 16.dp)) { action() }
        }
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
fun MusicaLiquidGlassSurface(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    tint: Color = MusicaGlassDefaults.Tint,
    blurRadius: Dp = 28.dp,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .hazeEffect(state = hazeState) {
                backgroundColor = MusicaColors.background
                this.blurRadius = blurRadius
                noiseFactor = 0.04f
            }
            .background(tint)
            .border(1.dp, MusicaGlassDefaults.BorderGradient, shape)
    ) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.08f),
                        0.35f to Color.Transparent
                    )
                )
        )
        content()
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
    val glassAlpha = if (hazeState == null) 0.98f else 0.78f
    if (hazeState != null) {
        MusicaLiquidGlassSurface(
            hazeState = hazeState,
            modifier = modifier,
            shape = shape,
            tint = color.copy(alpha = glassAlpha),
            blurRadius = 30.dp
        ) {
            content()
        }
    } else {
        val glassBrush = Brush.linearGradient(
            colors = listOf(
                color.copy(alpha = glassAlpha),
                color.copy(alpha = glassAlpha * 0.95f),
                color.copy(alpha = glassAlpha)
            )
        )
        val edgeBrush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.10f),
                Color.White.copy(alpha = 0.025f),
                MusicaColors.accent.copy(alpha = 0.08f)
            )
        )
        Box(
            modifier = modifier
                .clip(shape)
                .background(glassBrush)
                .border(1.dp, edgeBrush, shape)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.045f))
            )
            content()
        }
    }
}
