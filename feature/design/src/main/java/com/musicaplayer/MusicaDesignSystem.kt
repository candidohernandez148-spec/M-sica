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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.graphics.BitmapFactory
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

object MusicaColors {
    var background by mutableStateOf(Color(0xFF101217))
        private set
    var surface by mutableStateOf(Color(0xFF1B1E25))
        private set
    var elevated by mutableStateOf(Color(0xFF292C34))
        private set
    var text by mutableStateOf(Color(0xFFF7F2EB))
        private set
    var secondary by mutableStateOf(Color(0xFFB5B2B0))
        private set
    var accent by mutableStateOf(Color(0xFFE2C28D))
        private set
    var divider by mutableStateOf(Color(0xFF383A41))
        private set
    var accentSurface by mutableStateOf(Color(0xFF38312B))
        private set
    var glassHighlight by mutableStateOf(Color(0x1FFFFFFF))
        private set
    private var darkPalette = true
    private var accentOverride: Color? = null

    fun applyTheme(isDark: Boolean, baseAccent: Color) {
        darkPalette = isDark
        val accentColor = accentOverride ?: baseAccent
        accent = accentColor
        if (isDark) {
            background = Color(0xFF101217)
            surface = Color(0xFF1B1E25)
            elevated = Color(0xFF292C34)
            text = Color(0xFFF7F2EB)
            secondary = Color(0xFFB5B2B0)
            divider = Color(0xFF383A41)
            accentSurface = androidx.compose.ui.graphics.lerp(accentColor, background, 0.78f)
            glassHighlight = Color(0x1FFFFFFF)
        } else {
            background = Color(0xFFF5F4F0)
            surface = Color(0xFFFFFFFF)
            elevated = Color(0xFFEAE8E2)
            text = Color(0xFF22252A)
            secondary = Color(0xFF656A70)
            divider = Color(0xFFD9D7D0)
            accentSurface = androidx.compose.ui.graphics.lerp(accentColor, Color.White, 0.82f)
            glassHighlight = Color(0x22000000)
        }
    }

    fun updateAccent(accentColor: Color) {
        accentOverride = accentColor
        accent = accentColor
        accentSurface = if (darkPalette) {
            androidx.compose.ui.graphics.lerp(accentColor, background, 0.78f)
        } else {
            androidx.compose.ui.graphics.lerp(accentColor, Color.White, 0.82f)
        }
    }

    suspend fun accentFromArtwork(bytes: ByteArray?): Color? = withContext(Dispatchers.Default) {
        if (bytes == null || bytes.isEmpty()) return@withContext null
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 256) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull() ?: return@withContext null
        try {
            val palette = Palette.from(bitmap).generate()
            val rgb = palette.mutedSwatch?.rgb
                ?: palette.vibrantSwatch?.rgb
                ?: palette.darkMutedSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: return@withContext null
            Color(rgb)
        } finally {
            bitmap.recycle()
        }
    }
}

private fun Context.findActivityWindow(): Window? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current.window
        current = current.baseContext
    }
    return null
}

@Composable
fun MusicaDynamicTheme(
    preferences: MusicaUiPreferences,
    content: @Composable () -> Unit
) {
    val dark = when (preferences.themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val baseAccent = MusicaUiSettings.styleAccent(preferences.styleName)
    remember(dark, baseAccent) { MusicaColors.applyTheme(dark, baseAccent) }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivityWindow()
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !dark
                controller.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = MusicaColors.accent,
            onPrimary = MusicaColors.background,
            primaryContainer = MusicaColors.accentSurface,
            onPrimaryContainer = MusicaColors.text,
            secondary = MusicaColors.accent,
            onSecondary = MusicaColors.background,
            secondaryContainer = MusicaColors.elevated,
            onSecondaryContainer = MusicaColors.text,
            background = MusicaColors.background,
            onBackground = MusicaColors.text,
            surface = MusicaColors.surface,
            surfaceVariant = MusicaColors.elevated,
            onSurface = MusicaColors.text,
            onSurfaceVariant = MusicaColors.secondary,
            outline = MusicaColors.divider,
            surfaceTint = MusicaColors.accent
        )
    } else {
        lightColorScheme(
            primary = MusicaColors.accent,
            onPrimary = Color(0xFF202124),
            primaryContainer = MusicaColors.accentSurface,
            onPrimaryContainer = MusicaColors.text,
            secondary = MusicaColors.accent,
            onSecondary = Color(0xFF202124),
            secondaryContainer = MusicaColors.elevated,
            onSecondaryContainer = MusicaColors.text,
            background = MusicaColors.background,
            onBackground = MusicaColors.text,
            surface = MusicaColors.surface,
            surfaceVariant = MusicaColors.elevated,
            onSurface = MusicaColors.text,
            onSurfaceVariant = MusicaColors.secondary,
            outline = MusicaColors.divider,
            surfaceTint = MusicaColors.accent
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

object MusicaGlassDefaults {
    val Tint = Color.White.copy(alpha = 0.07f)
    val BorderGradient: Brush
        get() = Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.04f),
                MusicaColors.accent.copy(alpha = 0.12f)
            )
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
        Text(title, color = MusicaColors.text, fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        if (action != null) Text(action, color = MusicaColors.secondary, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
fun MusicaBackRow(
    label: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onBack)
            .padding(end = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = null,
            tint = MusicaColors.accent,
            modifier = Modifier.padding(horizontal = 10.dp).size(20.dp)
        )
        Text(label, color = MusicaColors.accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
        Text(title, color = MusicaColors.text, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp).semantics { heading() })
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
