package com.neoxr.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitlePlaybackTest {
    @Test fun subtitleClockMovesBothDirections() {
        assertEquals(4_500L, SubtitleTiming.position(5_000, 500, 30_000))
        assertEquals(5_100L, SubtitleTiming.position(5_000, -100, 30_000))
        assertEquals(3_800L, SubtitleTiming.position(3_800, 0, 30_000))
        assertEquals(61_000L, SubtitleTiming.position(1_000, -60_000, 120_000))
    }

    @Test fun offsetDoesNotDrawOutsideTheMedia() {
        assertNull(SubtitleTiming.position(499, 500, 30_000))
        assertEquals(0L, SubtitleTiming.position(500, 500, 30_000))
        assertNull(SubtitleTiming.position(29_900, -100, 30_000))
    }

    @Test fun offsetStopsAtSixtySecondsInBothDirections() {
        assertEquals(60_000, SubtitleTiming.adjust(59_900, 500))
        assertEquals(-60_000, SubtitleTiming.adjust(-59_900, -500))
        assertEquals(-500, SubtitleTiming.adjust(-600, 100))
    }

    @Test fun discoveryPrefersKoreanThenExactStemThenOtherLanguages() {
        assertEquals(0, SubtitleFiles.rank("영화.mkv", "영화.ko.srt"))
        assertEquals(0, SubtitleFiles.rank("영화.mkv", "영화.KOR.SMI"))
        assertEquals(0, SubtitleFiles.rank("Movie.mkv", "movie.ko_KR.sami"))
        assertEquals(1, SubtitleFiles.rank("Movie.mkv", "MOVIE.smi"))
        assertEquals(2, SubtitleFiles.rank("Movie.mkv", "Movie.en.srt"))
        assertNull(SubtitleFiles.rank("Movie.mkv", "Movie 2.ko.srt"))
        assertNull(SubtitleFiles.rank("Movie.mkv", "Movie.ko.ass"))
    }
}
