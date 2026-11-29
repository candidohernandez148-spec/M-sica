package com.musicaplayer

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Builds the muted cover-derived gradient used behind Mornye's full player. */
@Composable
fun rememberMornyePlayerBackdrop(artworkBytes: ByteArray?): Brush {
    val coverColor by produceState(Color(0xFF353B3A), artworkBytes) {
        value = withContext(Dispatchers.Default) {
            val bitmap = artworkBytes?.let {
                runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull()
            }
            if (bitmap == null) Color(0xFF353B3A)
            else {
                val palette = Palette.from(bitmap).generate()
                val rgb = palette.mutedSwatch?.rgb
                    ?: palette.darkMutedSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: android.graphics.Color.DKGRAY
                Color(rgb)
            }
        }
    }
    return Brush.verticalGradient(
        colors = listOf(
            lerp(coverColor, Color.Black, 0.46f),
            lerp(coverColor, Color.Black, 0.78f),
            MornyeColors.background
        )
    )
}
