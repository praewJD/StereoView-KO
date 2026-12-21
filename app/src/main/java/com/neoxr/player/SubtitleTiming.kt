package com.neoxr.player

internal object SubtitleTiming {
    private const val MAX_OFFSET_MS = 60_000

    fun adjust(offsetMs: Int, deltaMs: Int): Int =
        (offsetMs + deltaMs).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)

    /** A positive offset delays the subtitle. Null means outside the media. */
    fun position(videoMs: Long, offsetMs: Int, durationMs: Long): Long? {
        val subtitleMs = videoMs - offsetMs
        return subtitleMs.takeIf { it >= 0 && (durationMs <= 0 || it < durationMs) }
    }
}
