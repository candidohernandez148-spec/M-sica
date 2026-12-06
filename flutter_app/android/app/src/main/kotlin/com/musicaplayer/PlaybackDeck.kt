package com.musicaplayer

import android.os.Looper
import androidx.annotation.MainThread
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * The service talks to a playback deck rather than owning engine operations
 * directly. This keeps queue/session policy independent from Media3 itself.
 */
internal interface PlaybackDeck {
    val player: ExoPlayer
    fun replaceQueue(items: List<MediaItem>, index: Int, positionMs: Long)
    fun replaceItem(index: Int, item: MediaItem)
    fun addToQueue(item: MediaItem)
    fun setShuffle(enabled: Boolean)
    fun setRepeatMode(mode: Int)
    fun prepare()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun clearQueue()
    fun release()
}

internal class Media3PlaybackDeck(
    override val player: ExoPlayer
) : PlaybackDeck {
    override fun replaceQueue(items: List<MediaItem>, index: Int, positionMs: Long) {
        player.setMediaItems(items, index, positionMs)
    }

    override fun replaceItem(index: Int, item: MediaItem) = player.replaceMediaItem(index, item)
    override fun addToQueue(item: MediaItem) = player.addMediaItem(item)
    override fun setShuffle(enabled: Boolean) { player.shuffleModeEnabled = enabled }
    override fun setRepeatMode(mode: Int) {
        player.repeatMode = mode.coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
    }
    override fun prepare() = player.prepare()
    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    override fun skipNext() = player.seekToNextMediaItem()
    override fun skipPrevious() = player.seekToPreviousMediaItem()
    override fun clearQueue() = player.clearMediaItems()
    override fun release() = player.release()
}

/**
 * Single owner for queue mutations and transport commands.
 *
 * MediaSessionService callbacks and Media3 callbacks are delivered on the
 * service's main looper. Enforcing that invariant serializes all engine
 * mutations; generation tokens reject stale asynchronous SAF fallback work.
 */
internal class MusicPlayerHandler(
    private val deck: PlaybackDeck
) {
    val player: ExoPlayer get() = deck.player

    private val requestGate = PlaybackRequestGate()
    val generation: Long get() = requestGate.generation

    @MainThread
    fun play(items: List<MediaItem>, index: Int, positionMs: Long = C.TIME_UNSET) {
        assertMainThread()
        beginRequest()
        deck.replaceQueue(items, index, positionMs)
        deck.prepare()
        deck.play()
    }

    @MainThread
    fun stageRestoredQueue(items: List<MediaItem>, index: Int, positionMs: Long) {
        assertMainThread()
        beginRequest()
        deck.replaceQueue(items, index, positionMs)
    }

    @MainThread
    fun replaceCurrentSource(index: Int, item: MediaItem) {
        assertMainThread()
        if (index !in 0 until player.mediaItemCount) return
        deck.replaceItem(index, item)
        deck.prepare()
        deck.play()
    }

    @MainThread
    fun replaceCurrentMetadata(index: Int, item: MediaItem) {
        assertMainThread()
        if (index in 0 until player.mediaItemCount) deck.replaceItem(index, item)
    }

    @MainThread
    fun addToQueue(item: MediaItem) {
        assertMainThread()
        if (player.mediaItemCount < MAX_QUEUE_TRACKS) deck.addToQueue(item)
    }

    @MainThread
    fun setShuffle(enabled: Boolean) {
        assertMainThread()
        deck.setShuffle(enabled)
        // Media3 shuffle order is a permutation: each queue item is visited
        // once per cycle. Never auto-repeat a track or restart the queue.
        if (enabled) deck.setRepeatMode(Player.REPEAT_MODE_OFF)
    }

    @MainThread
    fun setRepeatMode(mode: Int) {
        assertMainThread()
        // Repeat is intentionally disabled during shuffle so a song cannot
        // repeat before the rest of the queue has been played.
        deck.setRepeatMode(
            if (player.shuffleModeEnabled) Player.REPEAT_MODE_OFF else mode
        )
    }

    @MainThread
    fun clearQueue() {
        assertMainThread()
        beginRequest()
        deck.pause()
        deck.clearQueue()
    }

    @MainThread
    fun updateQueue(
        items: List<MediaItem>,
        index: Int,
        positionMs: Long,
        playWhenReady: Boolean,
        shuffleEnabled: Boolean,
        repeatMode: Int
    ) {
        assertMainThread()
        beginRequest()
        deck.setShuffle(shuffleEnabled)
        deck.setRepeatMode(
            if (shuffleEnabled) Player.REPEAT_MODE_OFF else repeatMode
        )
        deck.replaceQueue(items, index, positionMs)
        deck.prepare()
        if (playWhenReady) deck.play() else deck.pause()
    }

    @MainThread
    fun resume() {
        assertMainThread()
        if (player.mediaItemCount == 0) return
        if (player.playbackState == Player.STATE_IDLE) deck.prepare()
        deck.play()
    }

    @MainThread
    fun pause() {
        assertMainThread()
        deck.pause()
    }

    @MainThread
    fun seekTo(positionMs: Long) {
        assertMainThread()
        deck.seekTo(positionMs.coerceAtLeast(0L))
    }

    @MainThread
    fun skipToNext() {
        assertMainThread()
        if (player.hasNextMediaItem()) {
            requestGate.invalidate()
            deck.skipNext()
        }
    }

    @MainThread
    fun skipToPrevious() {
        assertMainThread()
        if (player.hasPreviousMediaItem()) {
            requestGate.invalidate()
            deck.skipPrevious()
        }
    }

    @MainThread
    fun skipAfterPlaybackError(): Boolean {
        assertMainThread()
        val retryLimit = player.mediaItemCount.coerceAtMost(MAX_AUTOMATIC_ERROR_SKIPS)
        if (!requestGate.recordFailure(player.mediaItemCount, MAX_AUTOMATIC_ERROR_SKIPS) ||
            requestGate.failureCount > retryLimit || !player.hasNextMediaItem()) {
            deck.pause()
            return false
        }
        requestGate.invalidate()
        deck.skipNext()
        deck.prepare()
        deck.play()
        return true
    }

    fun isCurrent(token: Long, index: Int, uri: String): Boolean {
        if (!requestGate.isCurrent(token)) return false
        val current = player.currentMediaItem ?: return false
        return player.currentMediaItemIndex == index &&
            current.localConfiguration?.uri?.toString() == uri
    }

    @MainThread
    fun release() {
        assertMainThread()
        requestGate.invalidate()
        deck.release()
    }

    private fun beginRequest() {
        requestGate.begin()
    }

    private fun assertMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Playback commands must be serialized on the service main thread"
        }
    }

    private companion object {
        const val MAX_AUTOMATIC_ERROR_SKIPS = 25
        const val MAX_QUEUE_TRACKS = 1000
    }
}
