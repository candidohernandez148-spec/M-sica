package com.musicaplayer

import java.util.Random

data class DailyPlaylistMix(
    val key: String,
    val title: String,
    val subtitle: String,
    val tracks: List<LocalMusicTrack>
)

/** Creates stable, offline-only daily mixes from the user's indexed music. */
object DailyPlaylistRecommendations {
    fun create(tracks: List<LocalMusicTrack>, dateKey: String): List<DailyPlaylistMix> {
        if (tracks.isEmpty()) return emptyList()
        val seed = dateKey.hashCode().toLong()
        val shuffled = tracks.shuffled(Random(seed))
        val daily = shuffled.take(20)
        val lossless = tracks.filter { track ->
            track.isLossless == true ||
                track.codec.orEmpty().contains("flac", ignoreCase = true) ||
                track.codec.orEmpty().contains("alac", ignoreCase = true) ||
                track.codec.orEmpty().contains("wav", ignoreCase = true)
        }.shuffled(Random(seed xor 0x51A7L)).take(20)
        val highQuality = (lossless.ifEmpty { shuffled }).distinctBy { it.uri.toString() }.take(20)

        val variety = mutableListOf<LocalMusicTrack>()
        val remaining = shuffled.toMutableList()
        val seenArtists = HashSet<String>()
        val seenGenres = HashSet<String>()
        while (remaining.isNotEmpty() && variety.size < 20) {
            val nextIndex = remaining.indexOfFirst { track ->
                val artist = track.artist.trim().lowercase()
                val genre = track.genre.orEmpty().trim().lowercase()
                (artist.isNotBlank() && artist !in seenArtists) ||
                    (genre.isNotBlank() && genre !in seenGenres)
            }.let { if (it < 0) 0 else it }
            val track = remaining.removeAt(nextIndex)
            variety += track
            track.artist.trim().lowercase().takeIf { it.isNotBlank() }?.let(seenArtists::add)
            track.genre.orEmpty().trim().lowercase().takeIf { it.isNotBlank() }?.let(seenGenres::add)
        }

        return listOf(
            DailyPlaylistMix("today", "Tu selección de hoy", "Una mezcla para empezar el día", daily),
            DailyPlaylistMix(
                "quality",
                if (lossless.isNotEmpty()) "Calidad sin pérdidas" else "Tu música en rotación",
                if (lossless.isNotEmpty()) "FLAC, ALAC y WAV de tu colección" else "Una selección variada de tu biblioteca",
                highQuality
            ),
            DailyPlaylistMix("discovery", "Un poco de todo", "Artistas y estilos variados", variety)
        ).filter { it.tracks.isNotEmpty() }
    }
}
