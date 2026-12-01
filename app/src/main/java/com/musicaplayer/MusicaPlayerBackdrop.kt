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

private const val BACKDROP_ARTWORK_MAX_DIMENSION = 256

/** Builds the muted cover-derived gradient using a small sampled cover bitmap. */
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
    return Brush.verticalGradient(
        colors = listOf(
            lerp(coverColor, Color(0xFF101113), 0.62f),
            lerp(coverColor, Color(0xFF101113), 0.84f),
            MusicaColors.background
        )
    )
}
