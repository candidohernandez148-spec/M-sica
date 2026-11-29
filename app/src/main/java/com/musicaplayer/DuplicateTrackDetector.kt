package com.musicaplayer

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class DuplicateCandidate(
    val uri: String,
    val title: String,
    val artist: String,
    val durationMs: Long
)

data class DuplicateGroup(
    val key: String,
    val tracks: List<DuplicateCandidate>
)

/**
 * Finds probable duplicate audio files without deleting or modifying anything.
 * Matching requires the same normalized title and artist plus a close duration.
 */
object DuplicateTrackDetector {
    private const val MIN_DURATION_TOLERANCE_MS = 2_000L
    private const val RELATIVE_DURATION_TOLERANCE = 0.015

    fun findGroups(tracks: List<DuplicateCandidate>): List<DuplicateGroup> {
        val candidates = tracks
            .filter { it.uri.isNotBlank() && it.title.isNotBlank() && it.artist.isNotBlank() && it.durationMs > 0L }
            .distinctBy { it.uri }
            .groupBy { keyPart(it.title) to keyPart(it.artist) }

        return candidates.flatMap { (metadataKey, matchingMetadata) ->
            val clusters = mutableListOf<MutableList<DuplicateCandidate>>()
            matchingMetadata.sortedBy { it.durationMs }.forEach { candidate ->
                val cluster = clusters.firstOrNull { group ->
                    val referenceDuration = group.map { it.durationMs }.average()
                    abs(candidate.durationMs - referenceDuration) <= tolerance(referenceDuration)
                }
                if (cluster == null) clusters += mutableListOf(candidate) else cluster += candidate
            }
            clusters.filter { it.size > 1 }.map { group ->
                DuplicateGroup("${metadataKey.first}|${metadataKey.second}", group.sortedBy { it.durationMs })
            }
        }.sortedWith(compareBy<DuplicateGroup> { it.tracks.first().title.lowercase(Locale.ROOT) }
            .thenBy { it.tracks.first().artist.lowercase(Locale.ROOT) })
    }

    private fun tolerance(durationMs: Double): Double =
        max(MIN_DURATION_TOLERANCE_MS.toDouble(), durationMs * RELATIVE_DURATION_TOLERANCE)

    private fun keyPart(value: String): String =
        Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
            .replace("\\p{Mn}+".toRegex(), "")
            .replace("[^\\p{Alnum}]+".toRegex(), " ")
            .trim()
            .lowercase(Locale.ROOT)
}
