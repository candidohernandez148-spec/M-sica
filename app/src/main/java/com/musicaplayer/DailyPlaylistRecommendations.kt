package com.musicaplayer

import java.util.Random

data class DailyPlaylistMix(
    val key: String,
    val title: String,
    val subtitle: String,
    val tracks: List<LocalMusicTrack>
)

/** Builds daily recommendations from on-device listening habits and local tags. */
object DailyPlaylistRecommendations {
    fun create(
        tracks: List<LocalMusicTrack>,
        dateKey: String,
        history: Map<String, ListeningHistoryEntry> = emptyMap()
    ): List<DailyPlaylistMix> {
        if (tracks.isEmpty()) return emptyList()
        val seed = dateKey.hashCode().toLong()
        val now = System.currentTimeMillis()
        val artistAffinity = history.entries.groupBy { entry ->
            tracks.firstOrNull { it.uri.toString() == entry.key }?.artist.orEmpty().trim().lowercase()
        }.filterKeys { it.isNotBlank() }.mapValues { (_, entries) -> entries.sumOf { it.value.playCount } }
        val genreAffinity = history.entries.groupBy { entry ->
            tracks.firstOrNull { it.uri.toString() == entry.key }?.genre.orEmpty().trim().lowercase()
        }.filterKeys { it.isNotBlank() }.mapValues { (_, entries) -> entries.sumOf { it.value.playCount } }

        fun score(track: LocalMusicTrack): Double {
            val entry = history[track.uri.toString()]
            val ageDays = if (entry == null || entry.lastPlayedAt <= 0L) 365.0
                else ((now - entry.lastPlayedAt).coerceAtLeast(0L) / 86_400_000.0)
            val recency = if (entry == null) 0.0 else 12.0 / (1.0 + ageDays / 3.0)
            val ownPlays = (entry?.playCount ?: 0) * 4.0
            val artist = artistAffinity[track.artist.trim().lowercase()] ?: 0
            val genre = genreAffinity[track.genre.orEmpty().trim().lowercase()] ?: 0
            return ownPlays + recency + artist * 0.7 + genre * 0.25
        }

        val ranked = tracks.sortedWith(
            compareByDescending<LocalMusicTrack> { score(it) }
                .thenBy { Random(seed xor it.uri.toString().hashCode().toLong()).nextInt() }
        )
        val daily = ranked.take(20)
        val lossless = ranked.filter { track ->
            track.isLossless == true ||
                track.codec.orEmpty().contains("flac", ignoreCase = true) ||
                track.codec.orEmpty().contains("alac", ignoreCase = true) ||
                track.codec.orEmpty().contains("wav", ignoreCase = true)
        }.take(20)
        val qualityTracks = (lossless.ifEmpty { ranked }).distinctBy { it.uri.toString() }.take(20)

        val variety = mutableListOf<LocalMusicTrack>()
        val remaining = ranked.toMutableList()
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

        val personalizedSubtitle = if (history.isEmpty())
            "Empezará a aprender con lo que escuches"
        else "Basada en tus reproducciones recientes y habituales"
        return listOf(
            DailyPlaylistMix("today", "Tu selección de hoy", personalizedSubtitle, daily),
            DailyPlaylistMix(
                "quality",
                if (lossless.isNotEmpty()) "Calidad sin pérdidas" else "Tu música en rotación",
                if (lossless.isNotEmpty()) "Tus FLAC, ALAC y WAV preferidos" else "Selección según tus gustos",
                qualityTracks
            ),
            DailyPlaylistMix("discovery", "Un poco de todo", "Tus artistas y estilos, con variedad", variety)
        ).filter { it.tracks.isNotEmpty() }
    }
}
