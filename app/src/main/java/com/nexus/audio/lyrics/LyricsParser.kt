package com.nexus.audio.lyrics

data class LyricWord(val timeMs: Long, val text: String)
data class LyricLine(val timeMs: Long?, val text: String, val words: List<LyricWord> = emptyList())
data class Lyrics(val lines: List<LyricLine>, val offsetMs: Long = 0) {
    val synchronized: Boolean get() = lines.any { it.timeMs != null }
    fun activeIndex(positionMs: Long, userOffsetMs: Long = 0): Int {
        if (!synchronized) return -1
        val target = positionMs + offsetMs + userOffsetMs
        var low = 0; var high = lines.lastIndex; var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if ((lines[mid].timeMs ?: Long.MAX_VALUE) <= target) { answer = mid; low = mid + 1 } else high = mid - 1
        }
        return answer
    }
    fun seekTime(index: Int, userOffsetMs: Long): Long? =
        lines.getOrNull(index)?.timeMs?.let { (it - offsetMs - userOffsetMs).coerceAtLeast(0) }
}
object LyricsParser {
    private val stamp = Regex("""\[(\d{1,4}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val wordStamp = Regex("""<(\d{1,4}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val offset = Regex("""^\s*\[offset:\s*([+-]?\d+)\s*]\s*$""", RegexOption.IGNORE_CASE)
    private val metadata = Regex("""^\s*\[[A-Za-z]+:.*]\s*$""")
    private fun time(m: MatchResult): Long? {
        val seconds = m.groupValues[2].toIntOrNull() ?: return null
        if (seconds >= 60) return null
        return m.groupValues[1].toLong() * 60000 + seconds * 1000 + m.groupValues[3].padEnd(3,'0').take(3).toLong()
    }
    fun parse(raw: String): Lyrics {
        val plain = mutableListOf<LyricLine>()
        val timed = mutableListOf<LyricLine>()
        var correction = 0L
        for (original in raw.removePrefix("\uFEFF").lineSequence().take(20000)) {
            val line = original.trimEnd('\r')
            offset.matchEntire(line)?.let { correction = it.groupValues[1].toLongOrNull()?.coerceIn(-600000,600000) ?: 0; return@let }
            if (offset.matches(line) || metadata.matches(line)) continue
            val stamps = stamp.findAll(line).takeWhile { it.range.first == 0 || line[it.range.first-1] == ']' }.toList()
            if (stamps.isEmpty()) { if (line.isNotBlank()) plain.add(LyricLine(null,line)); continue }
            val body = line.substring(stamps.last().range.last + 1).trim()
            val matches = wordStamp.findAll(body).toList()
            val words = matches.mapIndexedNotNull { i, m ->
                time(m)?.let { LyricWord(it,body.substring(m.range.last+1,matches.getOrNull(i+1)?.range?.first ?: body.length)) }
            }
            val text = wordStamp.replace(body,"").trim()
            stamps.forEach { s -> time(s)?.let { t -> timed.add(LyricLine(t,text,if(stamps.size == 1) words else emptyList())) } }
        }
        return if (timed.isNotEmpty()) Lyrics(timed.sortedBy { it.timeMs },correction) else Lyrics(plain)
    }
}
