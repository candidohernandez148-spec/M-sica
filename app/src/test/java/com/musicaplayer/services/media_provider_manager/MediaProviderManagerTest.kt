package com.musicaplayer.services.media_provider_manager

import androidx.media3.common.MediaItem
import com.musicaplayer.multisource.MediaProvider
import com.musicaplayer.multisource.MediaProviderDescriptor
import com.musicaplayer.multisource.MediaProviderKind
import com.musicaplayer.multisource.ProviderScanResult
import com.musicaplayer.multisource.ProviderTrack
import com.musicaplayer.services.cache_manager.MediaCacheManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class MediaProviderManagerTest {
    @Test
    fun refreshProviderCachesTracks() = runBlocking {
        val provider = FakeProvider(
            id = "fake",
            tracks = listOf(
                ProviderTrack(
                    id = "content://music/1",
                    title = "Track",
                    artist = "Artist",
                    album = "Album",
                    durationMs = 180_000,
                    sourceId = "fake",
                    mediaItem = MediaItem.Builder()
                        .setMediaId("content://music/1")
                        .build()
                )
            )
        )

        val manager = MediaProviderManager(
            cacheManager = MediaCacheManager(),
            providers = listOf(provider)
        )

        val result = manager.refreshProvider("fake")

        assertNotNull(result)
        assertEquals(1, result?.tracks?.size)
        assertEquals("content://music/1", manager.cachedTracks("fake").single().id)
    }

    @Test
    fun refreshAllReturnsAllProviders() = runBlocking {
        val manager = MediaProviderManager(
            cacheManager = MediaCacheManager(),
            providers = listOf(
                FakeProvider("one", emptyList()),
                FakeProvider("two", emptyList())
            )
        )

        val results = manager.refreshAll()

        assertEquals(2, results.size)
        assertEquals(setOf("one", "two"), results.map { it.providerId }.toSet())
    }
}

private class FakeProvider(
    id: String,
    private val tracks: List<ProviderTrack>
) : MediaProvider {
    override val descriptor = MediaProviderDescriptor(
        id = id,
        displayName = id,
        kind = MediaProviderKind.LOCAL
    )

    override suspend fun refresh(): ProviderScanResult = ProviderScanResult(
        providerId = descriptor.id,
        tracks = tracks,
        fromNetwork = false
    )
}
