package com.musicaplayer.services.media_provider_manager

import com.musicaplayer.multisource.MediaProvider
import com.musicaplayer.multisource.MediaProviderDescriptor
import com.musicaplayer.multisource.ProviderScanResult
import com.musicaplayer.multisource.ProviderTrack
import com.musicaplayer.services.cache_manager.MediaCacheManager
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaProviderManager @Inject constructor(
    private val cacheManager: MediaCacheManager,
    providers: List<MediaProvider>
) {
    private val providersById: Map<String, MediaProvider> = providers.associateBy { it.descriptor.id }
    private val descriptors: List<MediaProviderDescriptor> = providers.map { it.descriptor }

    fun providers(): List<MediaProviderDescriptor> = descriptors

    fun cachedTracks(providerId: String): List<ProviderTrack> = cacheManager.tracks(providerId)

    suspend fun refreshProvider(providerId: String): ProviderScanResult? {
        val provider = providersById[providerId] ?: return null
        val result = provider.refresh()
        cacheManager.save(providerId, result.tracks)
        return result
    }

    suspend fun refreshAll(): List<ProviderScanResult> = buildList {
        for (provider in providersById.values) {
            val result = provider.refresh()
            cacheManager.save(provider.descriptor.id, result.tracks)
            add(result)
        }
    }
}
