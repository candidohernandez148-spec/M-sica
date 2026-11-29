package com.musicaplayer
data class LyricLine(val timeMs: Long, val text: String)
object LrcParser {
    private val timestamp = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offset = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    fun parse(content: String): List<LyricLine> {
        val globalOffset = offset.find(content)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return content.lineSequence().flatMap { line ->
            val matches = timestamp.findAll(line).toList()
            if (matches.isEmpty()) emptySequence() else {
                val text = line.replace(timestamp, "").trim()
                matches.asSequence().map { match ->
                    val minutes = match.groupValues[1].toLong()
                    val seconds = match.groupValues[2].toLong()
                    val fraction = match.groupValues[3].let {
                        when (it.length) { 1 -> it.toLong() * 100L; 2 -> it.toLong() * 10L; 3 -> it.toLong(); else -> 0L }
                    }
                    LyricLine((minutes * 60_000L + seconds * 1_000L + fraction + globalOffset).coerceAtLeast(0L), text)
                }
            }
        }.sortedBy { it.timeMs }.toList()
    }
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int = lines.indexOfLast { it.timeMs <= positionMs }
}
