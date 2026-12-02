package com.musicaplayer

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.palette.graphics.Palette
import com.musicaplayer.ui.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val BACKDROP_ARTWORK_MAX_DIMENSION = 256

@Composable
fun rememberMusicaPlayerBackdrop(artworkBytes: ByteArray?): Brush {
    val coverColor by produceState(Color(0xFF353638), artworkBytes) {
        value = withContext(Dispatchers.Default) {
            val bitmap = artworkBytes?.let { artwork ->
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(artwork, 0, artwork.size, bounds)
                    val largestDimension = maxOf(bounds.outWidth, bounds.outHeight)
                    var sampleSize = 1
                    while (largestDimension / sampleSize > BACKDROP_ARTWORK_MAX_DIMENSION) {
                        sampleSize *= 2
                    }
                    BitmapFactory.decodeByteArray(
                        artwork,
                        0,
                        artwork.size,
                        BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    )
                }.getOrNull()
            }
            if (bitmap == null) {
                Color(0xFF353B3A)
            } else {
                try {
                    val palette = Palette.from(bitmap).generate()
                    val rgb = palette.mutedSwatch?.rgb
                        ?: palette.darkMutedSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: android.graphics.Color.DKGRAY
                    Color(rgb)
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }
    val animatedColor by animateColorAsState(
        targetValue = coverColor,
        animationSpec = tween(Motion.DURATION_SLOW, easing = Motion.Emphasized),
        label = "backdropColor"
    )
    return Brush.verticalGradient(
        colors = listOf(
            lerp(animatedColor, Color(0xFF101113), 0.62f).copy(alpha = 0.82f),
            lerp(animatedColor, Color(0xFF101113), 0.84f).copy(alpha = 0.90f),
            MusicaColors.background.copy(alpha = 0.94f)
        )
    )
}
