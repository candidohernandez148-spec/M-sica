package com.musicaplayer.feature.home

import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.ListeningHistoryEntry

import java.util.Random
import java.util.Locale

object DailyPlaylistRecommendations {
    fun create(
        tracks: List<LocalMusicTrack>,
        dateKey: String,
        history: Map<String, ListeningHistoryEntry> = emptyMap(),
        favoriteUris: Set<String> = emptySet()
    ): List<DailyPlaylistMix> {
        if (tracks.isEmpty()) return emptyList()
        val seed = dateKey.hashCode().toLong()
        val now = System.currentTimeMillis()
        val tracksByUri = tracks.associateBy { it.uri.toString() }
        val artistAffinity = HashMap<String, Long>()
        val genreAffinity = HashMap<String, Long>()

        history.forEach { (uri, entry) ->
            val track = tracksByUri[uri] ?: return@forEach
            val weight = entry.playCount.coerceAtLeast(0).toLong().coerceAtMost(100_000L)
            track.artist.trim().lowercase(Locale.ROOT).takeIf(String::isNotBlank)?.let { artist ->
                artistAffinity[artist] = (artistAffinity[artist] ?: 0L) + weight
            }
            track.genre.orEmpty().trim().lowercase(Locale.ROOT).takeIf(String::isNotBlank)?.let { genre ->
                genreAffinity[genre] = (genreAffinity[genre] ?: 0L) + weight
            }
        }

        fun score(track: LocalMusicTrack): Double {
            val uri = track.uri.toString()
            val entry = history[uri]
            val ageDays = if (entry == null || entry.lastPlayedAt <= 0L) 365.0
                else ((now - entry.lastPlayedAt).coerceAtLeast(0L) / 86_400_000.0)
            val recency = if (entry == null) 0.0 else 12.0 / (1.0 + ageDays / 3.0)
            val ownPlays = (entry?.playCount ?: 0).coerceIn(0, 30) * 3.0
            val artist = artistAffinity[track.artist.trim().lowercase(Locale.ROOT)] ?: 0L
            val genre = genreAffinity[track.genre.orEmpty().trim().lowercase(Locale.ROOT)] ?: 0L
            val favoriteBoost = if (uri in favoriteUris) 8.0 else 0.0
            return ownPlays + recency + (artist.coerceAtMost(100L) * 0.45) +
                (genre.coerceAtMost(100L) * 0.2) + favoriteBoost
        }

        val scores = HashMap<String, Double>(tracks.size * 2)
        val tieBreakers = HashMap<String, Int>(tracks.size * 2)
        tracks.forEach { track ->
            val trackUri = track.uri.toString()
            scores[trackUri] = score(track)
            tieBreakers[trackUri] = Random(seed xor trackUri.hashCode().toLong()).nextInt()
        }
        val ranked = tracks.sortedWith(
            compareByDescending<LocalMusicTrack> { scores[it.uri.toString()] ?: 0.0 }
                .thenBy { tieBreakers[it.uri.toString()] ?: 0 }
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
                val artist = track.artist.trim().lowercase(Locale.ROOT)
                val genre = track.genre.orEmpty().trim().lowercase(Locale.ROOT)
                (artist.isNotBlank() && artist !in seenArtists) ||
                    (genre.isNotBlank() && genre !in seenGenres)
            }.let { if (it < 0) 0 else it }
            val track = remaining.removeAt(nextIndex)
            variety += track
            track.artist.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let(seenArtists::add)
            track.genre.orEmpty().trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let(seenGenres::add)
        }

        val hasListeningProfile = history.isNotEmpty() || favoriteUris.isNotEmpty()
        val personalizedSubtitle = if (!hasListeningProfile)
            "Empezará a aprender con lo que escuches"
        else "Basada en tus reproducciones, favoritos y hábitos"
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
