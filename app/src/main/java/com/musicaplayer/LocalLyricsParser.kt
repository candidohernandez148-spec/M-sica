package com.musicaplayer

data class LyricLine(val timeMs: Long?, val text: String)

object LocalLyricsParser {
    private val timestamp = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    /** Parses local LRC/MLRC timestamps; plain text lyrics remain readable too. */
    fun parse(source: String?): List<LyricLine> {
        if (source.isNullOrBlank()) return emptyList()
        val result = mutableListOf<LyricLine>()
        source.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("[ar:", true) ||
                line.startsWith("[ti:", true) || line.startsWith("[al:", true) ||
                line.startsWith("[by:", true) || line.startsWith("[offset:", true)
            ) return@forEach
            val matches = timestamp.findAll(line).toList()
            if (matches.isEmpty()) {
                result += LyricLine(null, line)
            } else {
                val text = line.substring(matches.last().range.last + 1).trim()
                if (text.isNotEmpty()) {
                    matches.forEach { match ->
                        val minutes = match.groupValues[1].toLong()
                        val seconds = match.groupValues[2].toLong()
                        val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
                        result += LyricLine((minutes * 60 + seconds) * 1000 + fraction, text)
                    }
                }
            }
        }
        return result.sortedWith(compareBy<LyricLine> { it.timeMs ?: Long.MAX_VALUE })
    }

    /** Positive offsets delay the displayed lyric; negative offsets advance it. */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long, offsetMs: Long = 0L): Int {
        val timed = lines.indices.filter { lines[it].timeMs != null }
        if (timed.isEmpty()) return -1
        val adjustedPosition = positionMs - offsetMs
        return timed.lastOrNull { lines[it].timeMs!! <= adjustedPosition } ?: timed.first()
    }
}
