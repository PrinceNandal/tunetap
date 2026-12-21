package org.tunetap.history

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tunetap.lyrics.LyricLine
import org.tunetap.lyrics.LyricsRepository

class LyricsTest {
    @Test fun parsesLrcAndFindsTheCurrentLine() {
        val lines = LyricsRepository.parseLrc("[00:01.50] First\n[00:04.00]Second\n\n[01:00.25] Later")
        assertEquals(listOf(LyricLine(1_500, "First"), LyricLine(4_000, "Second"), LyricLine(60_250, "Later")), lines)
        assertEquals(-1, LyricsRepository.currentLine(lines, 1_000))
        assertEquals(1, LyricsRepository.currentLine(lines, 30_000))
        assertEquals(2, LyricsRepository.currentLine(lines, 61_000))
    }

    @Test fun cleansTitlesAndArtists() {
        assertEquals("Love the Way You Lie", LyricsRepository.cleanTitle("Love the Way You Lie (feat. Rihanna)"))
        assertEquals("Here Comes the Sun", LyricsRepository.cleanTitle("Here Comes the Sun - Remastered 2019"))
        assertEquals("The Chainsmokers", LyricsRepository.primaryArtist("The Chainsmokers & Coldplay"))
        assertEquals("Babbu Maan", LyricsRepository.primaryArtist("Babbu Maan, Suzanne D'Mello & Pritam"))
    }
}
