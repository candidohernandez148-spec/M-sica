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
    fun prepare()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun release()
}

internal class Media3PlaybackDeck(
    override val player: ExoPlayer
) : PlaybackDeck {
    override fun replaceQueue(items: List<MediaItem>, index: Int, positionMs: Long) {
        player.setMediaItems(items, index, positionMs)
    }

    override fun prepare() = player.prepare()
    override fun play() = player.play()
    override fun pause() = player.pause()
    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    override fun skipNext() = player.seekToNextMediaItem()
    override fun skipPrevious() = player.seekToPreviousMediaItem()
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

    @Volatile
    var generation: Long = 0L
        private set

    private var failedTracksInRequest = 0

    @MainThread
    fun play(items: List<MediaItem>, index: Int, positionMs: Long = C.TIME_UNSET) {
        assertMainThread()
        beginRequest()
        deck.replaceQueue(items, index, positionMs)
        deck.prepare()
        deck.play()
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
        player.shuffleModeEnabled = shuffleEnabled
        player.repeatMode = repeatMode.coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)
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
            generation += 1L
            deck.skipNext()
        }
    }

    @MainThread
    fun skipToPrevious() {
        assertMainThread()
        if (player.hasPreviousMediaItem()) {
            generation += 1L
            deck.skipPrevious()
        }
    }

    @MainThread
    fun skipAfterPlaybackError(): Boolean {
        assertMainThread()
        val retryLimit = player.mediaItemCount.coerceAtMost(MAX_AUTOMATIC_ERROR_SKIPS)
        failedTracksInRequest += 1
        if (failedTracksInRequest > retryLimit || !player.hasNextMediaItem()) {
            deck.pause()
            return false
        }
        generation += 1L
        deck.skipNext()
        deck.prepare()
        deck.play()
        return true
    }

    fun isCurrent(token: Long, index: Int, uri: String): Boolean {
        if (token != generation) return false
        val current = player.currentMediaItem ?: return false
        return player.currentMediaItemIndex == index &&
            current.localConfiguration?.uri?.toString() == uri
    }

    @MainThread
    fun release() {
        assertMainThread()
        generation += 1L
        deck.release()
    }

    private fun beginRequest() {
        generation += 1L
        failedTracksInRequest = 0
    }

    private fun assertMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "Playback commands must be serialized on the service main thread"
        }
    }

    private companion object {
        const val MAX_AUTOMATIC_ERROR_SKIPS = 25
    }
}
