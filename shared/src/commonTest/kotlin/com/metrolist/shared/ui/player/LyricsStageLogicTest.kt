/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_LIVE
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_OMV
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_VIDEO
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.HeroPick
import com.metrolist.shared.settings.HeroPickKind
import com.metrolist.shared.settings.PlayerBackgroundStyle
import com.metrolist.shared.ui.mobile.HeroPreviewAudioStream
import com.metrolist.shared.ui.mobile.HeroPreviewSessionCache
import com.metrolist.shared.ui.mobile.HeroPreviewStream
import com.metrolist.shared.ui.mobile.MobileDetailPageCache
import com.metrolist.shared.ui.mobile.clampHeroPreviewSeekMs
import com.metrolist.shared.ui.mobile.heroCanvasFrameWidth
import com.metrolist.shared.ui.mobile.heroPreviewCanvasProbeSongs
import com.metrolist.shared.ui.mobile.isHeroPreviewLowQualitySd
import com.metrolist.shared.ui.mobile.selectHeroPreviewRaceWave
import com.metrolist.shared.ui.settings.isFeaturedCollabHeroMv
import com.metrolist.shared.ui.settings.mergeArtistHeroMvCandidates
import com.metrolist.shared.ui.settings.songMatchesArtistForHeroMv
import com.metrolist.shared.viewmodels.shouldPrefetchNextTrackLyrics
import com.metrolist.shared.youtube.playback.PlaybackResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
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
    fun heroCanvasFrameWidthAlwaysFillsViewportIncludingLandscapeIpad() {
        // Portrait phone stays edge-to-edge for vertical Spotify Canvas.
        assertEquals(390.dp, heroCanvasFrameWidth(390.dp, 844.dp, isVerticalCanvas = true))
        // Non-vertical covers stay edge-to-edge on landscape iPad.
        assertEquals(1194.dp, heroCanvasFrameWidth(1194.dp, 834.dp, isVerticalCanvas = false))
        // Vertical 9:16 Spotify Canvas on landscape iPad also fills the full viewport edge-to-edge.
        assertEquals(1194.dp, heroCanvasFrameWidth(1194.dp, 834.dp, isVerticalCanvas = true))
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

    @Test
    fun shouldShowStageLyricsLoadingKeepsSpinnerDuringRetryAndReconnect() {
        assertTrue(shouldShowStageLyricsLoading(true, false, false, false, false))
        assertTrue(shouldShowStageLyricsLoading(true, false, false, false, true))
        assertTrue(shouldShowStageLyricsLoading(false, true, false, false, false))
        assertTrue(shouldShowStageLyricsLoading(false, false, true, false, false))
        assertTrue(shouldShowStageLyricsLoading(false, false, false, true, false))
        // Existing lyrics stay visible while track buffers/reconnects.
        assertFalse(shouldShowStageLyricsLoading(false, true, true, true, true))
        // Truly settled empty track displays not-found + retry without collapsing the stage.
        assertFalse(shouldShowStageLyricsLoading(false, false, false, false, false))
    }

    @Test
    fun buildAndResolveSplitLyricsRowsNeverSticksOnDotsForUnsortedOrOverlappingLines() {
        val entries =
            listOf(
                LyricsEntry(time = 18_000L, text = "Later duet line", endTime = 22_000L),
                LyricsEntry(time = 8_000L, text = "First opening line", endTime = 11_000L),
                LyricsEntry(time = 12_000L, text = "Second verse line", endTime = 15_000L),
            )
        val rows = buildSplitLyricsRows(entries, hasTiming = true)
        val lineRows = rows.filterIsInstance<SplitLyricsRow.Line>()
        assertEquals(listOf(8_000L, 12_000L, 18_000L), lineRows.map { it.entry.time })
        // Intro dots appear before 8_000ms.
        assertEquals(-1, resolveSplitRowAtPosition(rows, lineRows, posMs = 3_000L).first)
        // At 9_500ms, active line must be the 8_000ms opening line, not stuck on intro dots.
        assertEquals(0, resolveSplitRowAtPosition(rows, lineRows, posMs = 9_500L).first)
        // At 13_000ms, advances smoothly to the 12_000ms line without early break.
        assertEquals(1, resolveSplitRowAtPosition(rows, lineRows, posMs = 13_000L).first)
        // Genuine instrumental break (>3s gap: 15_000..18_000) shows dots when no line is singing.
        assertEquals(2, resolveSplitRowAtPosition(rows, lineRows, posMs = 19_000L).first)
    }

    @Test
    fun resolveSplitRowPrefersActiveSingingLineOverOverlappingDotsRow() {
        val line0 =
            SplitLyricsRow.Line(
                key = "l0",
                entry = LyricsEntry(time = 10_000L, text = "Holding note", endTime = 16_000L),
                lineIndex = 0,
                endMs = 16_000L,
                hasRealWordTiming = true,
                backgroundLine = null,
            )
        val overlapDots =
            SplitLyricsRow.Dots(
                key = "dots",
                gapStartMs = 12_000L,
                gapEndMs = 18_000L,
                isIntro = false,
                beforeLineIndex = 1,
            )
        val line1 =
            SplitLyricsRow.Line(
                key = "l1",
                entry = LyricsEntry(time = 18_500L, text = "Next phrase", endTime = 22_000L),
                lineIndex = 1,
                endMs = 22_000L,
                hasRealWordTiming = true,
                backgroundLine = null,
            )
        val rows = listOf(line0, overlapDots, line1)
        val lineRows = listOf(line0, line1)
        // Still singing at 14_000ms -> stays on line 0 instead of sticking on dots.
        assertEquals(0, resolveSplitRowAtPosition(rows, lineRows, posMs = 14_000L).first)
        // Truly in instrumental break at 17_000ms -> shows dots before line 1.
        val gap = resolveSplitRowAtPosition(rows, lineRows, posMs = 17_000L)
        assertEquals(-1, gap.first)
        assertEquals(1, gap.second)
    }

    @Test
    fun applePortraitLyricsLayoutActivatesForIphoneAndIpadPortraitOnly() {
        assertTrue(
            shouldUseApplePortraitLyricsLayout(
                isTv = false,
                isAppleMobile = true,
                stageSplitLayout = false,
                maxHeight = 852.dp,
            ),
        )
        assertTrue(
            shouldUseApplePortraitLyricsLayout(
                isTv = false,
                isAppleMobile = true,
                stageSplitLayout = false,
                maxHeight = 667.dp,
            ),
        )
        assertFalse(
            shouldUseApplePortraitLyricsLayout(
                isTv = false,
                isAppleMobile = true,
                stageSplitLayout = true,
                maxHeight = 834.dp,
            ),
        )
        assertFalse(
            shouldUseApplePortraitLyricsLayout(
                isTv = false,
                isAppleMobile = false,
                stageSplitLayout = false,
                maxHeight = 852.dp,
            ),
        )
        assertFalse(
            shouldUseApplePortraitLyricsLayout(
                isTv = true,
                isAppleMobile = true,
                stageSplitLayout = false,
                maxHeight = 1080.dp,
            ),
        )
        assertFalse(
            shouldUseApplePortraitLyricsLayout(
                isTv = false,
                isAppleMobile = true,
                stageSplitLayout = false,
                maxHeight = 390.dp,
            ),
        )
    }

    @Test
    fun appleMusicPortraitActionTintNeverReturnsNearBlackOnDarkBackdrop() {
        val (blackBg, blackFg) = appleMusicPortraitActionTint(Color.Black, isDarkBackdrop = true)
        assertEquals(Color.White, blackFg)
        assertTrue(blackBg.alpha >= 0.25f)
        assertTrue(blackBg.luminance() > 0.5f)
        assertEquals(24.dp, appleMusicPortraitHorizontalPadding(393.dp))
        assertEquals(40.dp, appleMusicPortraitHorizontalPadding(834.dp))
    }

    @Test
    fun heroPreviewAudioAndVideoCandidateChainsDeduplicateAndFilterFailed() {
        val rangeResource =
            PlaybackResource(
                videoId = "v1",
                url = "https://example.com/audio-range.m4a",
                headers = emptyMap(),
                loudnessDb = null,
                expiresAt = null,
                mimeType = "audio/mp4",
                requireBoundedRange = true,
            )
        val audio =
            HeroPreviewAudioStream(
                url = "https://example.com/a1.m4a",
                headers = emptyMap(),
                label = "PRIMARY",
                fallbacks =
                    listOf(
                        HeroPreviewAudioStream(url = "https://example.com/a1.m4a", headers = emptyMap(), label = "DUP"),
                        HeroPreviewAudioStream(
                            url = rangeResource.url,
                            headers = emptyMap(),
                            label = "RANGE",
                            resource = rangeResource,
                        ),
                    ),
            )
        assertEquals(listOf("PRIMARY", "RANGE"), audio.allCandidates().map { it.label })
        val afterFirstFailed = audio.withoutFailedCandidates(setOf("https://example.com/a1.m4a"))
        assertEquals(listOf("RANGE"), afterFirstFailed?.allCandidates()?.map { it.label })
        assertNull(audio.withoutFailedCandidates(setOf("https://example.com/a1.m4a", rangeResource.url)))

        val video =
            HeroPreviewStream(
                url = "https://example.com/v.mp4",
                headers = emptyMap(),
                label = "VIDEO_ONLY",
                fallbacks =
                    listOf(
                        HeroPreviewStream(
                            url = "https://example.com/v.mp4",
                            headers = emptyMap(),
                            audioUrl = null,
                            label = "VIDEO_WITH_RESOURCE",
                            audioResource = rangeResource,
                        ),
                    ),
            )
        assertEquals(listOf("VIDEO_ONLY", "VIDEO_WITH_RESOURCE"), video.allCandidates().map { it.label })
        val filteredVideo = video.withoutFailedCandidates(setOf("https://example.com/v.mp4" to null))
        assertEquals(listOf("VIDEO_WITH_RESOURCE"), filteredVideo?.allCandidates()?.map { it.label })
    }

    @Test
    fun clampHeroPreviewSeekMsPreventsPastEofSeeksOnShortOrUnknownClips() {
        assertEquals(20_000L, clampHeroPreviewSeekMs(targetMs = 20_000L, durationMs = null))
        assertEquals(20_000L, clampHeroPreviewSeekMs(targetMs = 20_000L, durationMs = 0L))
        assertEquals(42_000L, clampHeroPreviewSeekMs(targetMs = 42_000L, durationMs = 180_000L))
        assertEquals(3_500L, clampHeroPreviewSeekMs(targetMs = 20_000L, durationMs = 10_000L))
        assertEquals(0L, clampHeroPreviewSeekMs(targetMs = 20_000L, durationMs = 1_000L))
        assertEquals(0L, clampHeroPreviewSeekMs(targetMs = -500L, durationMs = 120_000L))
    }

    @Test
    fun heroPreviewCanvasProbeSongsSkipsMvPicksAndAvoidsUnrelatedProbes() {
        fun song(
            id: String,
            isMv: Boolean = false,
        ) = SongItem(
            id = id,
            title = id,
            thumbnail = null,
            artists = emptyList(),
            album = null,
            musicVideoType = if (isMv) MUSIC_VIDEO_TYPE_OMV else null,
        )

        val songs = listOf(song("mv1", isMv = true), song("s1"), song("s2"), song("mv2", isMv = true))
        assertEquals(emptyList(), heroPreviewCanvasProbeSongs(songs, HeroPick("missing-mv", HeroPickKind.MV)))
        assertEquals(listOf("s2"), heroPreviewCanvasProbeSongs(songs, HeroPick("s2", HeroPickKind.CANVAS)).map { it.id })
        assertEquals(listOf("s1", "s2", "mv1", "mv2"), heroPreviewCanvasProbeSongs(songs, null).map { it.id })
    }

    @Test
    fun warmAlbumPlayerBackdropAndRimEdgeGlowLift() {
        assertFalse(shouldAllowUnexpandedCanvasBackdrop())
        assertFalse(shouldAllowLyricsStageMotionBackground())
        assertFalse(shouldAllowPlayerArtworkAnimatedCover())
        assertTrue(shouldUseWarmAlbumPlayerBackdrop(PlayerBackgroundStyle.SOLID, isPureBlackTheme = false, hasThumbnail = true))
        assertTrue(shouldUseWarmAlbumPlayerBackdrop(PlayerBackgroundStyle.LIQUID, isPureBlackTheme = false, hasThumbnail = true))
        assertTrue(shouldUseWarmAlbumPlayerBackdrop(PlayerBackgroundStyle.BLURRED_ARTWORK, isPureBlackTheme = false, hasThumbnail = true))
        assertFalse(shouldUseWarmAlbumPlayerBackdrop(PlayerBackgroundStyle.SOLID, isPureBlackTheme = true, hasThumbnail = true))
        assertFalse(shouldUseWarmAlbumPlayerBackdrop(PlayerBackgroundStyle.SOLID, isPureBlackTheme = false, hasThumbnail = false))

        val dark = Color(0xFF10180C)
        val lifted = ambientRimEdgeColor(dark)
        assertEquals(1f, lifted.alpha)
        assertTrue(lifted.luminance() > dark.luminance())
    }

    @Test
    fun heroPreviewAndDetailCachesTrackHitsMissesAndInvalidations() {
        HeroPreviewSessionCache.clearForTests()
        val key = HeroPreviewSessionCache.canvasKey("UC123", null)
        assertNull(HeroPreviewSessionCache.getCanvas(key))
        HeroPreviewSessionCache.putCanvas(key, null)
        assertEquals(true to null, HeroPreviewSessionCache.getCanvas(key))

        val sampleSong = SongItem("mv9", "MV", null, emptyList(), null, musicVideoType = MUSIC_VIDEO_TYPE_OMV)
        val hit = HeroPreviewSessionCache.CanvasHit("https://example.com/c.mp4", sampleSong)
        HeroPreviewSessionCache.putCanvas(key, hit)
        assertEquals(true to hit, HeroPreviewSessionCache.getCanvas(key))

        val stream = HeroPreviewStream("https://example.com/v.mp4", emptyMap(), label = "TEST")
        HeroPreviewSessionCache.putMvStream("mv9", stream)
        assertEquals(stream, HeroPreviewSessionCache.getMvStream("mv9"))
        HeroPreviewSessionCache.invalidateMvStream("mv9")
        assertNull(HeroPreviewSessionCache.getMvStream("mv9"))

        val sections = mapOf("songs" to listOf(sampleSong))
        MobileDetailPageCache.putPlaylist("VLPLabc", sections)
        assertEquals(sections, MobileDetailPageCache.playlist("PLabc"))
        MobileDetailPageCache.invalidatePlaylist("PLabc")
        assertNull(MobileDetailPageCache.playlist("VLPLabc"))
    }

    @Test
    fun selectHeroPreviewRaceWaveDiversifiesTransportsAndCapsCaptureSlots() {
        val rangeA =
            PlaybackResource(
                videoId = "mv1",
                url = "https://example.com/range-a.m4a",
                headers = emptyMap(),
                loudnessDb = null,
                expiresAt = null,
                mimeType = "audio/mp4",
                requireBoundedRange = true,
            )
        val rangeB = rangeA.copy(url = "https://example.com/range-b.m4a")
        val opusSlow = rangeA.copy(url = "https://example.com/slow.webm", mimeType = "audio/webm", codecs = "opus")
        val candidates =
            listOf(
                HeroPreviewStream(
                    url = "https://example.com/v1.mp4",
                    headers = emptyMap(),
                    audioUrl = "https://example.com/a1.m4a",
                    label = "VISIONOS_0_1_ADAPT_1080p",
                ),
                HeroPreviewStream(
                    url = "https://example.com/v2.mp4",
                    headers = emptyMap(),
                    audioUrl = "https://example.com/a2.m4a",
                    label = "ANDROID_VR_ADAPT_1080p",
                ),
                HeroPreviewStream(
                    url = "https://example.com/v3.mp4",
                    headers = emptyMap(),
                    audioUrl = rangeA.url,
                    label = "TVHTML5_RANGE",
                    audioResource = rangeA,
                ),
                HeroPreviewStream(
                    url = "https://example.com/v4.mp4",
                    headers = emptyMap(),
                    audioUrl = rangeB.url,
                    label = "WEB_REMIX_RANGE",
                    audioResource = rangeB,
                ),
                HeroPreviewStream("https://example.com/v5.m3u8", emptyMap(), label = "IOS_HLS"),
                HeroPreviewStream("https://example.com/v6.mp4", emptyMap(), label = "IOS_PRODUCER_PROG_360p"),
            )
        val wave = selectHeroPreviewRaceWave(candidates, maxConcurrent = 3)
        assertEquals(listOf("VISIONOS_0_1_ADAPT_1080p", "TVHTML5_RANGE", "IOS_HLS"), wave.map { it.label })

        val twoCapturesAndProg =
            listOf(
                HeroPreviewStream(
                    url = "https://example.com/v3.mp4",
                    headers = emptyMap(),
                    audioUrl = rangeA.url,
                    label = "RANGE_A",
                    audioResource = rangeA,
                ),
                HeroPreviewStream(
                    url = "https://example.com/v4.mp4",
                    headers = emptyMap(),
                    audioUrl = rangeB.url,
                    label = "RANGE_B",
                    audioResource = rangeB,
                ),
                HeroPreviewStream("https://example.com/v6.mp4", emptyMap(), label = "IOS_PRODUCER_PROG_360p"),
            )
        assertEquals(
            listOf("RANGE_A", "IOS_PRODUCER_PROG_360p"),
            selectHeroPreviewRaceWave(twoCapturesAndProg, maxConcurrent = 3).map { it.label },
        )

        val slowOnly =
            listOf(
                HeroPreviewStream(
                    url = "https://example.com/vs.mp4",
                    headers = emptyMap(),
                    audioUrl = opusSlow.url,
                    label = "OPUS_CAPTURE",
                    audioResource = opusSlow,
                ),
            )
        assertEquals(listOf("OPUS_CAPTURE"), selectHeroPreviewRaceWave(slowOnly, maxConcurrent = 3).map { it.label })

        val sdStream = HeroPreviewStream("https://example.com/p.mp4", emptyMap(), label = "IOS_PRODUCER_PROG_360p")
        val hdStream = HeroPreviewStream("https://example.com/p.mp4", emptyMap(), label = "VISIONOS_0_1_ADAPT_1080p")
        val hlsStream = HeroPreviewStream("https://example.com/p.m3u8", emptyMap(), label = "IOS_HLS")
        assertTrue(isHeroPreviewLowQualitySd(sdStream))
        assertFalse(isHeroPreviewLowQualitySd(hdStream))
        assertFalse(isHeroPreviewLowQualitySd(hlsStream))
    }

    @Test
    fun artistHeroMvPickerKeepsAllSongVersionsAndFeaturedCollabs() {
        val artistId = "UC_IU_ID"
        val artistName = "IU"
        val ownOriginal =
            SongItem(
                id = "v_orig",
                title = "Blueming",
                thumbnail = null,
                artists = listOf(ArtistTiny(artistId, "IU")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        val ownSameTitleAltVersion =
            SongItem(
                id = "v_alt",
                title = "Blueming",
                thumbnail = null,
                artists = listOf(ArtistTiny(artistId, "IU")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        val ownLiveVersion =
            SongItem(
                id = "v_live",
                title = "Blueming (Live Clip)",
                thumbnail = null,
                artists = listOf(ArtistTiny(artistId, "IU")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_LIVE,
            )
        val featByChannelId =
            SongItem(
                id = "v_feat_id",
                title = "People Pt.2",
                thumbnail = null,
                artists = listOf(ArtistTiny("UC_OTHER", "Agust D"), ArtistTiny(artistId, "아이유")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        val featByTitle =
            SongItem(
                id = "v_feat_title",
                title = "SoulMate (feat. IU)",
                thumbnail = null,
                artists = listOf(ArtistTiny("UC_ZICO", "ZICO")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        val unrelatedSubstring =
            SongItem(
                id = "v_unrelated",
                title = "Stadium Anthem",
                thumbnail = null,
                artists = listOf(ArtistTiny("UC_NOPE", "Medium Band")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        val bulkOwn =
            (1..25).map { idx ->
                SongItem(
                    id = "v_bulk_$idx",
                    title = "Track $idx",
                    thumbnail = null,
                    artists = listOf(ArtistTiny(artistId, "IU")),
                    album = null,
                    musicVideoType = MUSIC_VIDEO_TYPE_VIDEO,
                )
            }

        assertTrue(songMatchesArtistForHeroMv(featByChannelId, artistId, artistName))
        assertTrue(songMatchesArtistForHeroMv(featByTitle, artistId, artistName))
        assertFalse(songMatchesArtistForHeroMv(unrelatedSubstring, artistId, artistName))
        assertTrue(isFeaturedCollabHeroMv(featByChannelId, artistId, artistName))
        assertTrue(isFeaturedCollabHeroMv(featByTitle, artistId, artistName))
        assertFalse(isFeaturedCollabHeroMv(ownOriginal, artistId, artistName))

        val merged =
            mergeArtistHeroMvCandidates(
                ownShelfSongs = listOf(ownOriginal, ownLiveVersion) + bulkOwn,
                searchedSongs = listOf(ownSameTitleAltVersion, featByChannelId, featByTitle, unrelatedSubstring),
                artistId = artistId,
                artistName = artistName,
                savedMvSongId = "v_feat_title",
            )
        val ids = merged.map { it.id }
        // Saved pick ranks first, then own official MV, alt official version, then featured official MV.
        assertEquals("v_feat_title", ids.first())
        assertTrue("v_orig" in ids)
        assertTrue("v_alt" in ids)
        assertTrue("v_live" in ids)
        assertTrue("v_feat_id" in ids)
        assertFalse("v_unrelated" in ids)
        // Retains more than the old 20-row limit.
        assertEquals(30, merged.size)
        // Official MVs come before live/non-OMV versions.
        assertTrue(ids.indexOf("v_feat_id") < ids.indexOf("v_live"))
    }

    @Test
    fun songMatchesArtistForHeroMvHandlesCjkAndPunctuatedNames() {
        val cjkFeat =
            SongItem(
                id = "cjk1",
                title = "屋頂 (feat. 周杰倫)",
                thumbnail = null,
                artists = listOf(ArtistTiny("UC_LANDY", "溫嵐")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        assertTrue(songMatchesArtistForHeroMv(cjkFeat, "UC_JAY", "周杰倫"))
        assertTrue(isFeaturedCollabHeroMv(cjkFeat, "UC_JAY", "周杰倫"))

        val hyphenFeat =
            SongItem(
                id = "gd1",
                title = "Palette (feat. G-DRAGON)",
                thumbnail = null,
                artists = listOf(ArtistTiny("UC_IU", "IU")),
                album = null,
                musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            )
        assertTrue(songMatchesArtistForHeroMv(hyphenFeat, "UC_GD", "G-Dragon"))
        assertTrue(isFeaturedCollabHeroMv(hyphenFeat, "UC_GD", "G-Dragon"))
    }
}
