/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import com.metrolist.shared.model.LyricsEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LyricsStageLogicTest {
    @Test
    fun shouldPublishStagePositionHandlesBackwardSeeksAndResetToZero() {
        assertTrue(shouldPublishStagePosition(publishedMs = 68_000L, liveMs = 0L))
        assertTrue(shouldPublishStagePosition(publishedMs = 200L, liveMs = 0L))
        assertTrue(shouldPublishStagePosition(publishedMs = 30L, liveMs = 0L))
        assertTrue(shouldPublishStagePosition(publishedMs = 1_500L, liveMs = 1_350L))
        assertFalse(shouldPublishStagePosition(publishedMs = 1_500L, liveMs = 1_470L))
        assertFalse(shouldPublishStagePosition(publishedMs = 0L, liveMs = 0L))
        assertTrue(shouldPublishStagePosition(publishedMs = 1_000L, liveMs = 1_016L))
    }

    @Test
    fun isStagePositionSeekJumpDetectsRestartAndDiscontinuities() {
        assertTrue(isStagePositionSeekJump(previousMs = 68_000L, currentMs = 0L))
        assertTrue(isStagePositionSeekJump(previousMs = 250L, currentMs = 0L))
        assertTrue(isStagePositionSeekJump(previousMs = 10_000L, currentMs = 9_200L))
        assertTrue(isStagePositionSeekJump(previousMs = 10_000L, currentMs = 15_000L))
        assertFalse(isStagePositionSeekJump(previousMs = 10_000L, currentMs = 10_016L))
        assertFalse(isStagePositionSeekJump(previousMs = 0L, currentMs = 0L))
    }

    @Test
    fun resolveSplitRowAtPositionStartsAtTopWhenAtZero() {
        val withIntro =
            listOf(
                LyricsEntry(time = 12_000L, text = "First line"),
                LyricsEntry(time = 24_000L, text = "Second line"),
            )
        val introRows = buildSplitLyricsRows(withIntro, hasTiming = true)
        val introLineRows = introRows.filterIsInstance<SplitLyricsRow.Line>()
        assertEquals(Triple(-1, 0, 0), resolveSplitRowAtPosition(introRows, introLineRows, 0L))
        assertEquals(Triple(1, 1, 2), resolveSplitRowAtPosition(introRows, introLineRows, 25_000L))

        val shortIntro =
            listOf(
                LyricsEntry(time = 200L, text = "Early first line"),
                LyricsEntry(time = 4_000L, text = "Second line"),
            )
        val shortRows = buildSplitLyricsRows(shortIntro, hasTiming = true)
        val shortLineRows = shortRows.filterIsInstance<SplitLyricsRow.Line>()
        assertEquals(Triple(-1, 0, 0), resolveSplitRowAtPosition(shortRows, shortLineRows, 0L))
        assertEquals(Triple(0, 0, 0), resolveSplitRowAtPosition(shortRows, shortLineRows, 200L))
    }

    @Test
    fun splitLyricsStructureKeyIgnoresTranslationsButChangesAcrossTracks() {
        val original =
            buildSplitLyricsRows(
                listOf(
                    LyricsEntry(time = 10_000L, text = "Line A"),
                    LyricsEntry(time = 20_000L, text = "Line B"),
                ),
                hasTiming = true,
            )
        val translated =
            buildSplitLyricsRows(
                listOf(
                    LyricsEntry(time = 10_000L, text = "Line A", translatedText = "翻譯 A"),
                    LyricsEntry(time = 20_000L, text = "Line B", translatedText = "翻譯 B"),
                ),
                hasTiming = true,
            )
        val differentTrackSameCount =
            buildSplitLyricsRows(
                listOf(
                    LyricsEntry(time = 10_000L, text = "Other A"),
                    LyricsEntry(time = 20_000L, text = "Other B"),
                ),
                hasTiming = true,
            )
        assertEquals(splitLyricsStructureKey(original), splitLyricsStructureKey(translated))
        assertNotEquals(splitLyricsStructureKey(original), splitLyricsStructureKey(differentTrackSameCount))
    }
}
