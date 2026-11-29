package com.musicaplayer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
    val background = Color(0xFF0B0D0E)
    val surface = Color(0xFF171A1B)
    val elevated = Color(0xFF202425)
    val text = Color(0xFFF4F5F2)
    val secondary = Color(0xFFA4AAA7)
    val accent = Color(0xFF8CC7B5)
    val divider = Color(0xFF303635)
}

@Composable
fun MornyeSectionHeader(
    title: String,
    action: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = MornyeColors.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        if (action != null) Text(action, color = MornyeColors.accent, fontSize = 13.sp)
    }
}

@Composable
fun MornyeSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(18.dp)).background(MornyeColors.surface).padding(14.dp),
        content = { content() }
    )
}

@Composable
fun MornyeTrackText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = MornyeColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(subtitle, color = MornyeColors.secondary, fontSize = 12.sp, maxLines = 1)
    }
}
