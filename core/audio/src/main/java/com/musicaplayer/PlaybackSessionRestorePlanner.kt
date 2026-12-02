package com.musicaplayer

data class PlaybackQueueRestorePlan(
    val queueUris: List<String>,
    val currentIndex: Int,
    val positionMs: Long,
    val playWhenReady: Boolean
)

object PlaybackSessionRestorePlanner {
    fun create(
        savedQueue: List<String>,
        savedIndex: Int,
        savedPositionMs: Long,
        savedPlayWhenReady: Boolean,
        availableUris: Set<String>
    ): PlaybackQueueRestorePlan {
        val currentUri = savedQueue.getOrNull(savedIndex)
        val retained = savedQueue.filter { it in availableUris }.distinct()
        if (retained.isEmpty()) {
            return PlaybackQueueRestorePlan(emptyList(), 0, 0L, false)
        }

        val restoredIndex = currentUri?.let(retained::indexOf)?.takeIf { it >= 0 }
            ?: retained.indexOfFirst { candidate ->
                val oldIndex = savedQueue.indexOf(candidate)
                oldIndex >= savedIndex.coerceAtLeast(0)
            }.takeIf { it >= 0 }
            ?: 0
        val currentTrackRestored = currentUri != null && currentUri == retained[restoredIndex]

        return PlaybackQueueRestorePlan(
            queueUris = retained,
            currentIndex = restoredIndex,
            positionMs = if (currentTrackRestored) savedPositionMs.coerceAtLeast(0L) else 0L,
            playWhenReady = savedPlayWhenReady && currentTrackRestored
        )
    }
}
