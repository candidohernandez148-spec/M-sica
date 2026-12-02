package com.musicaplayer.services.audio_handler

import androidx.media3.common.Player
import com.musicaplayer.multisource.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicaAudioHandler @Inject constructor() {
    fun togglePlayback(player: Player) {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun playQueue(player: Player, queue: List<ProviderTrack>, startIndex: Int = 0) {
        val safeIndex = startIndex.coerceIn(0, queue.lastIndex.coerceAtLeast(0))
        val items = queue.map { it.mediaItem }
        if (items.isEmpty()) return
        player.setMediaItems(items, safeIndex, 0L)
        player.prepare()
        player.play()
    }
}
