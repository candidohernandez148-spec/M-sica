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
import androidx.compose.ui.unit.sp

/** Compact, dark Mornye-inspired palette and reusable library primitives. */
object MornyeColors {
    val background = Color(0xFF0D1517)
    val surface = Color(0xFF172124)
    val elevated = Color(0xFF202D30)
    val text = Color(0xFFF4F5F2)
    val secondary = Color(0xFFAABAB5)
    val accent = Color(0xFF1DB954)
    val divider = Color(0xFF34484A)
    val glassHighlight = Color(0x33FFFFFF)
}

@Composable
fun MornyeSectionHeader(
    title: String,
    action: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = MornyeColors.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (action != null) Text(action, color = MornyeColors.accent, fontSize = 13.sp)
    }
}

@Composable
fun MornyeSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    MornyeGlassSurface(
        color = MornyeColors.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
    ) { Column(Modifier.padding(14.dp), content = { content() }) }
}

@Composable
fun MornyeTrackText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(subtitle, color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1)
    }
}


/**
 * Lightweight Liquid Glass treatment: translucent layered tint and a fine
 * reflective stroke. It intentionally avoids per-card backdrop blur so lists
 * remain smooth on mid-range devices.
 */
@Composable
fun MornyeGlassSurface(
    color: Color = MornyeColors.surface,
    shape: Shape = RoundedCornerShape(20.dp),
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val glassBrush = Brush.linearGradient(
        colors = listOf(
            color.copy(alpha = 0.84f),
            color.copy(alpha = 0.72f),
            color.copy(alpha = 0.80f)
        )
    )
    val edgeBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.22f),
            Color.White.copy(alpha = 0.07f),
            MornyeColors.accent.copy(alpha = 0.14f)
        )
    )
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .clip(shape)
            .background(glassBrush)
            .border(1.dp, edgeBrush, shape)
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.08f))
        )
        content()
    }
}
