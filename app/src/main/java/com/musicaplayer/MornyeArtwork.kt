package com.musicaplayer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DEFAULT_ARTWORK_DECODE_DIMENSION = 640
private const val NOW_PLAYING_ARTWORK_DECODE_DIMENSION = 1600
private const val ARTWORK_CACHE_BYTES = 10 * 1024 * 1024

/**
 * A small process-local cache prevents the same embedded cover from being
 * decoded repeatedly in library rows and playback surfaces.
 */
private val artworkBitmapCache = object : LruCache<String, Bitmap>(ARTWORK_CACHE_BYTES) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

private fun decodeArtwork(bytes: ByteArray?, maxDimension: Int): Bitmap? {
    if (bytes == null || bytes.isEmpty()) return null
    val cacheKey = "${bytes.size}:${bytes.contentHashCode()}:$maxDimension"
    artworkBitmapCache.get(cacheKey)?.let { cached ->
        if (!cached.isRecycled) return cached
    }

    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val largestDimension = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        // Avoid decoding a huge source bitmap and only shrinking it afterward.
        // Keep at most about 1.5x the target dimension before the final resize.
        while (largestDimension / sampleSize > maxDimension * 1.5f) {
            sampleSize *= 2
        }

        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
        ) ?: return null
        val decodedLargest = maxOf(decoded.width, decoded.height)
        val result = if (decodedLargest > maxDimension) {
            val scale = maxDimension.toFloat() / decodedLargest.toFloat()
            val width = (decoded.width * scale).roundToInt().coerceAtLeast(1)
            val height = (decoded.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, width, height, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else decoded
        artworkBitmapCache.put(cacheKey, result)
        result
    }.getOrNull()
}

@Composable
fun MornyeArtwork(
    bytes: ByteArray?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    maxDecodeDimension: Int = DEFAULT_ARTWORK_DECODE_DIMENSION
) {
    // Keep bitmap work off the main thread and reuse decoded embedded artwork.
    val bitmap by produceState<Bitmap?>(initialValue = null, bytes, maxDecodeDimension) {
        value = withContext(Dispatchers.IO) {
            decodeArtwork(bytes, maxDecodeDimension.coerceIn(128, NOW_PLAYING_ARTWORK_DECODE_DIMENSION))
        }
    }
    val decodedBitmap = bitmap
    Box(
        modifier = modifier.clip(shape).background(MornyeColors.elevated),
        contentAlignment = Alignment.Center
    ) {
        if (decodedBitmap != null && !decodedBitmap.isRecycled) {
            Image(
                bitmap = decodedBitmap.asImageBitmap(),
                contentDescription = "Carátula del álbum",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High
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


/** Fetches only the requested track's embedded cover, keeping the library cache lightweight. */
@Composable
fun MornyeTrackArtwork(
    trackUri: String,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
    maxDecodeDimension: Int = DEFAULT_ARTWORK_DECODE_DIMENSION
) {
    val context = LocalContext.current
    val bytes by produceState<ByteArray?>(initialValue = null, trackUri) {
        value = withContext(Dispatchers.IO) {
            runCatching { LocalMusicLibrary(context).artworkFor(trackUri) }.getOrNull()
        }
    }
    MornyeArtwork(bytes, modifier, shape, maxDecodeDimension)
}
