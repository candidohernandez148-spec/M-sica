package com.musicaplayer.services.cache_manager

import com.musicaplayer.multisource.ProviderTrack
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaCacheManager @Inject constructor() {
    private val cache = ConcurrentHashMap<String, List<ProviderTrack>>()

    fun tracks(providerId: String): List<ProviderTrack> = cache[providerId].orEmpty()

    fun save(providerId: String, tracks: List<ProviderTrack>) {
        cache[providerId] = tracks
    }

    fun clear(providerId: String? = null) {
        if (providerId == null) {
            cache.clear()
        } else {
            cache.remove(providerId)
        }
    }
}
