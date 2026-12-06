package com.musicaplayer

/**
 * Pure request-generation gate used to discard asynchronous results belonging
 * to a queue that the user has already replaced.
 */
internal class PlaybackRequestGate {
    var generation: Long = 0L
        private set
    var failureCount: Int = 0
        private set

    fun begin(): Long {
        generation += 1L
        failureCount = 0
        return generation
    }

    fun invalidate(): Long {
        generation += 1L
        return generation
    }

    fun isCurrent(token: Long): Boolean = token == generation

    fun recordFailure(queueSize: Int, hardLimit: Int): Boolean {
        failureCount += 1
        val limit = queueSize.coerceAtLeast(0).coerceAtMost(hardLimit.coerceAtLeast(0))
        return failureCount <= limit
    }
}
