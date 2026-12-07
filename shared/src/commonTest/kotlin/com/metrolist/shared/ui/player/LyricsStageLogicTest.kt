/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.ui.mobile.heroCanvasFrameWidth
import com.metrolist.shared.viewmodels.shouldPrefetchNextTrackLyrics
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

    @Test
    fun resolveStageBackdropPaletteKeepsWarmLuminousReadabilityAcrossCovers() {
        val emptyPalette = resolveStageBackdropPalette(emptyList(), artworkLuminance = 0.05f, motionBackgroundReady = false)
        assertTrue(emptyPalette.baseTop.luminance() > 0.04f, "Empty fallback should lift above pitch black")
        assertTrue(emptyPalette.baseTop.red >= emptyPalette.baseTop.blue, "Fallback tone should stay warm")

        val warmBeige =
            resolveStageBackdropPalette(
                washColors = listOf(Color(0xFF8C8174), Color(0xFF5A5248)),
                artworkLuminance = 0.24f,
                motionBackgroundReady = false,
            )
        assertTrue(warmBeige.baseTop.luminance() in 0.08f..0.24f, "Warm beige cover should stay luminous mid-taupe")
        assertTrue(warmBeige.veilAlpha <= 0.42f, "Warm cover should not be crushed under heavy black scrim")
        assertEquals(0f, warmBeige.splitExtraVeilAlpha)

        val brightWhite =
            resolveStageBackdropPalette(
                washColors = listOf(Color(0xFFF6F5F2), Color(0xFFE4E2DD)),
                artworkLuminance = 0.88f,
                motionBackgroundReady = true,
            )
        assertTrue(brightWhite.veilAlpha > warmBeige.veilAlpha, "Bright white cover needs stronger contrast veil")
        assertTrue(brightWhite.splitExtraVeilAlpha > 0f, "Split layout adds soft veil over bright covers")
        assertTrue(brightWhite.baseTop.luminance() <= 0.24f, "Bright tint stays controlled for white lyric legibility")
    }

    @Test
    fun shouldPrefetchNextTrackLyricsTriggersEarlyForAutoMixAndTrackTail() {
        // Right at start of a 3-minute track: wait before prefetching.
        assertFalse(
            shouldPrefetchNextTrackLyrics(
                positionMs = 2_000L,
                durationMs = 180_000L,
                autoMixWindowStartMs = 160_000L,
                autoMixEnabled = true,
            ),
        )
        // AutoMix active triggers early at 12s.
        assertTrue(
            shouldPrefetchNextTrackLyrics(
                positionMs = 12_000L,
                durationMs = 180_000L,
                autoMixWindowStartMs = 160_000L,
                autoMixEnabled = true,
            ),
        )
        // Standard mode waits until 30s unless approaching AutoMix window or track tail.
        assertFalse(
            shouldPrefetchNextTrackLyrics(
                positionMs = 15_000L,
                durationMs = 180_000L,
                autoMixWindowStartMs = null,
                autoMixEnabled = false,
            ),
        )
        assertTrue(
            shouldPrefetchNextTrackLyrics(
                positionMs = 30_000L,
                durationMs = 180_000L,
                autoMixWindowStartMs = null,
                autoMixEnabled = false,
            ),
        )
        // Within 35s before AutoMix window opens triggers immediately even on early seek.
        assertTrue(
            shouldPrefetchNextTrackLyrics(
                positionMs = 10_000L,
                durationMs = 180_000L,
                autoMixWindowStartMs = 42_000L,
                autoMixEnabled = false,
            ),
        )
        // Short track inside final 40s triggers immediately.
        assertTrue(
            shouldPrefetchNextTrackLyrics(
                positionMs = 5_000L,
                durationMs = 35_000L,
                autoMixWindowStartMs = null,
                autoMixEnabled = false,
            ),
        )
    }

    @Test
    fun heroCanvasFrameWidthCapsVerticalCanvasOnLandscapeViewportsOnly() {
        // Portrait phone stays edge-to-edge even for vertical Spotify Canvas.
        assertEquals(390.dp, heroCanvasFrameWidth(390.dp, 844.dp, isVerticalCanvas = true))
        // Non-vertical covers stay edge-to-edge on landscape iPad.
        assertEquals(1194.dp, heroCanvasFrameWidth(1194.dp, 834.dp, isVerticalCanvas = false))
        // Vertical 9:16 Spotify Canvas on landscape iPad is framed to avoid 5-6x over-zoom.
        val tabletWidth = heroCanvasFrameWidth(1194.dp, 834.dp, isVerticalCanvas = true)
        assertTrue(tabletWidth < 700.dp && tabletWidth > 500.dp)
    }

    @Test
    fun quantizeLyricsBlurPxDropsSubpixelNoiseAndSnapsToCacheBuckets() {
        assertEquals(0f, quantizeLyricsBlurPx(0f))
        assertEquals(0f, quantizeLyricsBlurPx(0.30f))
        assertEquals(0f, quantizeLyricsBlurPx(Float.NaN))
        assertEquals(0.75f, quantizeLyricsBlurPx(0.50f))
        assertEquals(1.50f, quantizeLyricsBlurPx(1.42f))
        assertEquals(1.50f, quantizeLyricsBlurPx(1.60f))
        assertEquals(3.00f, quantizeLyricsBlurPx(2.85f))
    }
}
