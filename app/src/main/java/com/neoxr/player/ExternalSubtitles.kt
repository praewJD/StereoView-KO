package com.neoxr.player

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Plain-text sidecar subtitles. SAMI styling is deliberately normalized to the player's style. */
object ExternalSubtitles {
    data class Cue(val startMs: Long, val endMs: Long, val text: String, val alignment: Int? = null)
    data class Caption(val text: String, val alignment: Int?)
    data class Decoded(val text: String, val encoding: String)
    class Timeline(val cues: List<Cue>, val encoding: String) {
        private val sorted = cues.sortedBy { it.startMs }
        private val maxEnd = LongArray(sorted.size).also { a ->
            for (i in sorted.indices) a[i] = maxOf(sorted[i].endMs, if (i == 0) 0 else a[i-1])
        }
        private fun activeAt(ms: Long): List<Cue> {
            var lo = 0; var hi = sorted.size
            while (lo < hi) {
                val mid = (lo + hi) / 2
                if (sorted[mid].startMs <= ms) lo = mid + 1 else hi = mid
            }
            val active = mutableListOf<Cue>()
            for (i in lo-1 downTo 0) {
                if (maxEnd[i] <= ms) break
                val c = sorted[i]
                if (c.endMs > ms) active.add(c)
            }
            return active.asReversed()
        }

        fun textAt(ms: Long): String = activeAt(ms).map { it.text }.distinct().joinToString("\n")

        fun captionsAt(ms: Long): List<Caption> = activeAt(ms).groupBy { it.alignment }
            .map { (alignment, cues) -> Caption(cues.map { it.text }.distinct().joinToString("\n"), alignment) }
    }

    private fun strict(bytes: ByteArray, charset: String): String =
        Charset.forName(charset).newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()

    fun decode(bytes: ByteArray, forced: String? = null): Decoded {
        fun starts(vararg b: Int) = bytes.size >= b.size && b.indices.all {
            bytes[it].toInt() and 255 == b[it]
        }
        val bom = when {
            starts(0xEF, 0xBB, 0xBF) -> "UTF-8" to 3
            starts(0xFF, 0xFE) -> "UTF-16LE" to 2
            starts(0xFE, 0xFF) -> "UTF-16BE" to 2
            else -> null
        }
        val data = if (bom != null) bytes.copyOfRange(bom.second, bytes.size) else bytes
        if (forced != null) return Decoded(strict(data, forced), forced)
        if (bom != null) return Decoded(strict(data, bom.first), bom.first)
        val sample = data.take(512)
        if (sample.size >= 8 && data.size % 2 == 0) {
            val even = sample.filterIndexed { i, _ -> i % 2 == 0 }.count { it == 0.toByte() }
            val odd = sample.filterIndexed { i, _ -> i % 2 == 1 }.count { it == 0.toByte() }
            if (odd > sample.size / 8 && odd > even * 3)
                return Decoded(strict(data, "UTF-16LE"), "UTF-16LE")
            if (even > sample.size / 8 && even > odd * 3)
                return Decoded(strict(data, "UTF-16BE"), "UTF-16BE")
        }
        for (name in listOf("UTF-8", "windows-949", "EUC-KR")) {
            try { return Decoded(strict(data, name), name) } catch (_: Exception) {}
        }
        error("Unsupported subtitle encoding")
    }

    private fun stamp(t: String): Long {
        val parts = t.split(':', ',', '.').map { it.toLong() }
        return ((parts[0]*60+parts[1])*60+parts[2])*1000+parts[3]
    }
    private val timing = Regex("""(?m)^[ \t]*(\d{1,3}:\d{2}:\d{2}[,.]\d{3})[ \t]*-->[ \t]*(\d{1,3}:\d{2}:\d{2}[,.]\d{3})[^\r\n]*\r?$""")
    private val srtAlignment = Regex("""\{\\an([1-9])\}""")
    private fun srt(text: String): List<Cue> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = normalized.split(Regex("""\n[ \t]*\n+"""))
        return blocks.mapNotNull { block ->
            val m = timing.find(block) ?: return@mapNotNull null
            val start = stamp(m.groupValues[1]); val end = stamp(m.groupValues[2])
            val raw = block.substring(m.range.last + 1)
            val alignment = srtAlignment.find(raw)?.groupValues?.get(1)?.toInt()
            val body = clean(raw.replace(srtAlignment, ""))
            if (end > start && body.isNotBlank()) Cue(start, end, body, alignment) else null
        }
    }
    private val sync = Regex("""(?is)<sync\b[^>]*\bstart\s*=\s*["']?(\d+)[^>]*>""")
    private val paragraph = Regex("""(?is)<p\b([^>]*)>""")
    private val clazz = Regex("""(?i)\bclass\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s>]+))""")
    private fun sami(text: String): List<Cue> {
        val matches = sync.findAll(text).toList()
        data class Frame(val start: Long, val values: Map<String, String>)
        val frames = matches.mapIndexed { i, m ->
            val block = text.substring(m.range.last+1, matches.getOrNull(i+1)?.range?.first ?: text.length)
            val ps = paragraph.findAll(block).toList()
            val values = linkedMapOf<String, String>()
            if (ps.isEmpty()) values[""] = clean(block)
            for ((j, p) in ps.withIndex()) {
                val cls = clazz.find(p.groupValues[1])?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
                    ?.lowercase(Locale.ROOT) ?: ""
                val body = clean(block.substring(p.range.last+1, ps.getOrNull(j+1)?.range?.first ?: block.length))
                values[cls] = listOfNotNull(values[cls], body).filter { it.isNotBlank() }.joinToString("\n")
            }
            Frame(m.groupValues[1].toLong(), values)
        }.sortedBy { it.start }
        val classes = frames.flatMap { it.values.keys }.distinct()
        val koreanCss = Regex("""(?is)\.([\w-]+)\s*\{[^}]*\blang\s*:\s*(?:ko(?:-kr)?|kr)\b[^}]*\}""")
            .findAll(text).map { it.groupValues[1].lowercase(Locale.ROOT) }.toSet()
        val chosen = classes.firstOrNull { it in koreanCss }
            ?: classes.firstOrNull { it.startsWith("kr") || it.startsWith("ko") || it.contains("korean") }
            ?: classes.maxByOrNull { key -> frames.sumOf { f -> f.values[key].orEmpty().count { it in '\uAC00'..'\uD7A3' } } }
            ?: ""
        // A blank sync explicitly clears the prior line. Other language-only events do not.
        val events = frames.filter { chosen in it.values || (it.values.size == 1 && "" in it.values) }
        return events.mapIndexedNotNull { i, f ->
            val end = events.getOrNull(i+1)?.start ?: (f.start + 5000)
            val body = f.values[chosen] ?: f.values[""].orEmpty()
            if (body.isNotBlank() && end > f.start) Cue(f.start, end, body) else null
        }
    }

    private fun clean(raw: String): String {
        val named = mapOf("nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "hellip" to "…")
        return raw.replace(Regex("(?is)<!--.*?-->"), "")
            .replace(Regex("(?is)<(?:style|script)\\b[^>]*>.*?</(?:style|script)>"), "")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?s)<[^>]*>"), "")
            .replace(Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")) { m ->
                val v = m.groupValues[1]
                try {
                    when {
                        v.startsWith("#x", true) -> String(Character.toChars(v.drop(2).toInt(16)))
                        v.startsWith("#") -> String(Character.toChars(v.drop(1).toInt()))
                        else -> named[v.lowercase(Locale.ROOT)] ?: m.value
                    }
                } catch (_: Exception) { m.value }
            }.replace('\u00a0', ' ').lines().map { it.trim() }
            .dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }.joinToString("\n")
    }

    fun parse(bytes: ByteArray, name: String, forced: String? = null): Timeline {
        require(bytes.size <= 8 * 1024 * 1024) { "Subtitle file is too large" }
        val decoded = decode(bytes, forced)
        val cues = if (name.endsWith(".smi", true) || name.endsWith(".sami", true) ||
            sync.containsMatchIn(decoded.text)) sami(decoded.text) else srt(decoded.text)
        require(cues.isNotEmpty()) { "No valid subtitle cues" }
        return Timeline(cues, decoded.encoding)
    }
}
