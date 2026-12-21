package com.neoxr.player

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.Charset

class ExternalSubtitlesTest {
    private val srt = "1\r\n00:00:01,000 --> 00:00:03,000\r\n안녕하세요\r\n한글 자막\r\n\r\n2\r\n00:00:04,000 --> 00:00:05,000\r\n다음 장면\r\n"
    private val smi = """<SAMI><HEAD><STYLE>.KRCC {lang:ko-KR;} .ENCC {lang:en-US;}</STYLE></HEAD>
<BODY><SYNC Start=1000><P Class=ENCC>Hello<P Class=KRCC>안녕하세요<BR>한글 자막
<SYNC Start=3000><P Class=ENCC>&nbsp;<P Class=KRCC>&nbsp;
<SYNC Start=4000><P Class=KRCC>다음 &#51109;면
<SYNC Start=5000><P Class=KRCC>&nbsp;</BODY></SAMI>"""
    @Test fun koreanSrtEncodings() {
        for (charset in listOf("UTF-8", "windows-949", "EUC-KR", "UTF-16LE", "UTF-16BE")) {
            val bytes = srt.toByteArray(Charset.forName(charset))
            val t = ExternalSubtitles.parse(bytes, "movie.srt")
            assertEquals(charset, "안녕하세요\n한글 자막", t.textAt(1000))
            assertEquals("", t.textAt(3000))
            assertEquals("다음 장면", t.textAt(4500))
            assertEquals("", t.textAt(5000))
        }
    }
    @Test fun samiKoreanLanguageAndClear() {
        val t = ExternalSubtitles.parse(smi.toByteArray(Charset.forName("windows-949")), "movie.smi")
        assertEquals("안녕하세요\n한글 자막", t.textAt(2000))
        assertEquals("", t.textAt(3000))
        assertEquals("다음 장면", t.textAt(4500))
        assertEquals("", t.textAt(5000))
        assertFalse(t.textAt(2000).contains("Hello"))
    }
    @Test fun bomAndCp949Extension() {
        val t = ExternalSubtitles.parse(byteArrayOf(0xEF.toByte(),0xBB.toByte(),0xBF.toByte()) + srt.toByteArray(), "movie.srt")
        assertEquals("UTF-8", t.encoding)
        val extension = srt.replace("안녕하세요", "뷁똠")
        val t2 = ExternalSubtitles.parse(extension.toByteArray(Charset.forName("windows-949")), "movie.srt")
        assertEquals("뷁똠\n한글 자막", t2.textAt(2000))
    }
    @Test fun seeksAndOverlaps() {
        val t = ExternalSubtitles.Timeline(listOf(
            ExternalSubtitles.Cue(1000,5000,"첫째"),
            ExternalSubtitles.Cue(2000,3000,"둘째")
        ), "UTF-8")
        assertEquals("첫째\n둘째", t.textAt(2500))
        assertEquals("첫째", t.textAt(4500))
        assertEquals("", t.textAt(0))
        assertEquals("첫째", t.textAt(1500))
    }

    @Test fun srtAlignmentKeepsTopAndBottomCuesSeparate() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,000
            {\an8}화면 위
            두 번째 줄

            2
            00:00:02,000 --> 00:00:04,000
            일반 대사 {그대로}
        """.trimIndent()
        val timeline = ExternalSubtitles.parse(srt.toByteArray(), "movie.srt")
        val top = ExternalSubtitles.Caption("화면 위\n두 번째 줄", 8)
        val bottom = ExternalSubtitles.Caption("일반 대사 {그대로}", null)
        assertEquals(listOf(top), timeline.captionsAt(1_000))
        assertEquals(listOf(top, bottom), timeline.captionsAt(2_000))
        assertEquals(listOf(bottom), timeline.captionsAt(3_000))
    }
    @Test(expected = IllegalArgumentException::class)
    fun invalidFile() {
        ExternalSubtitles.parse("not a subtitle".toByteArray(), "bad.srt")
    }
}
