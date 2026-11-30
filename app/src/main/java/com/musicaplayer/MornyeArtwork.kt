package com.musicaplayer

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_ARTWORK_DECODE_DIMENSION = 512

@Composable
fun MornyeArtwork(
    bytes: ByteArray?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    // Decode embedded album art off the main thread so opening/updating the
    // mini-player never waits for bitmap decoding.
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, bytes) {
        value = withContext(Dispatchers.IO) {
            bytes?.let { artwork ->
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(artwork, 0, artwork.size, bounds)
                    val largestDimension = maxOf(bounds.outWidth, bounds.outHeight)
                    var sampleSize = 1
                    while (largestDimension / sampleSize > MAX_ARTWORK_DECODE_DIMENSION) {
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
        }
    }
    val decodedBitmap = bitmap
    Box(
        modifier = modifier.clip(shape).background(MornyeColors.elevated),
        contentAlignment = Alignment.Center
    ) {
        if (decodedBitmap != null) {
            Image(
                bitmap = decodedBitmap.asImageBitmap(),
                contentDescription = "Carátula del álbum",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                Icons.Default.MusicNote,
                contentDescription = null,
                tint = MornyeColors.secondary,
                modifier = Modifier.fillMaxSize(0.45f)
            )
        }
    }
}
