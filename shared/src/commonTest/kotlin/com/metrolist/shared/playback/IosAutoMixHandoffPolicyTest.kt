package com.metrolist.shared.playback

import com.metrolist.shared.model.LyricsProvider
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.repository.AUTO_LYPRIO_PROVIDER_TIMEOUT_MS
import com.metrolist.shared.repository.AUTO_LYRICS_PROVIDER_TIMEOUT_MS
import com.metrolist.shared.repository.lyricsAutoFetchTimeoutMs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosAutoMixHandoffPolicyTest {
    @Test
    fun shouldPreCueOnlyInsideLeadWindowWhenCueIsPositive() {
        assertFalse(shouldPreCueIncomingAutoMix(positionMs = 150_000L, triggerPositionMs = 170_000L, incomingStartMs = 0L))
        assertFalse(shouldPreCueIncomingAutoMix(positionMs = 149_999L, triggerPositionMs = 170_000L, incomingStartMs = 8_000L))
        assertTrue(shouldPreCueIncomingAutoMix(positionMs = 150_000L, triggerPositionMs = 170_000L, incomingStartMs = 8_000L))
        assertTrue(shouldPreCueIncomingAutoMix(positionMs = 169_500L, triggerPositionMs = 170_000L, incomingStartMs = 8_000L))
        assertFalse(shouldPreCueIncomingAutoMix(positionMs = 170_000L, triggerPositionMs = 170_000L, incomingStartMs = 8_000L))
    }

    @Test
    fun incomingBufferedAheadHandlesPacketStartToleranceAndDisjointRanges() {
        val ranges = listOf(0L to 12_000L, 18_120L to 25_000L)
        assertEquals(12_000L, incomingBufferedAheadMs(cuePositionMs = 0L, loadedRangesMs = ranges))
        assertEquals(4_000L, incomingBufferedAheadMs(cuePositionMs = 8_000L, loadedRangesMs = ranges))
        assertEquals(0L, incomingBufferedAheadMs(cuePositionMs = 15_000L, loadedRangesMs = ranges))
        // Frame-aligned range starting 120ms past cue still counts via 250ms tolerance.
        assertEquals(7_000L, incomingBufferedAheadMs(cuePositionMs = 18_000L, loadedRangesMs = ranges))
    }

    @Test
    fun shouldStartIncomingCrossfadeDefersThinRemoteBufferUntilReadyOrFallback() {
        // Thin 1.2s remote buffer right at 8s AutoMix trigger defers launch so opening phrase won't starve.
        assertFalse(
            shouldStartIncomingCrossfade(
                positionMs = 172_000L,
                triggerPositionMs = 172_000L,
                durationMs = 180_000L,
                fadeDurationMs = 8_000L,
                bufferedAheadMs = 1_200L,
                isLocalOrPreview = false,
            ),
        )
        // Once >= 3.5s is buffered ahead, launch immediately.
        assertTrue(
            shouldStartIncomingCrossfade(
                positionMs = 173_000L,
                triggerPositionMs = 172_000L,
                durationMs = 180_000L,
                fadeDurationMs = 8_000L,
                bufferedAheadMs = 3_500L,
                isLocalOrPreview = false,
            ),
        )
        // Local cached tracks and preview auditions launch immediately regardless of range reporting.
        assertTrue(
            shouldStartIncomingCrossfade(
                positionMs = 172_000L,
                triggerPositionMs = 172_000L,
                durationMs = 180_000L,
                fadeDurationMs = 8_000L,
                bufferedAheadMs = 0L,
                isLocalOrPreview = true,
            ),
        )
        // Near end-of-track forced fallback (<= 2.5s remaining) still hands off even on sparse range reports.
        assertTrue(
            shouldStartIncomingCrossfade(
                positionMs = 177_600L,
                triggerPositionMs = 172_000L,
                durationMs = 180_000L,
                fadeDurationMs = 8_000L,
                bufferedAheadMs = 500L,
                isLocalOrPreview = false,
            ),
        )
        // Paused remote AVPlayer stalling with empty range wakes Deck B once the buffer wait cap expires.
        assertFalse(
            shouldStartIncomingCrossfade(
                positionMs = 173_500L,
                triggerPositionMs = 172_000L,
                durationMs = 180_000L,
                fadeDurationMs = 8_000L,
                bufferedAheadMs = 0L,
                isLocalOrPreview = false,
                waitElapsedMs = AUTOMIX_DEFAULT_MAX_BUFFER_WAIT_MS - 1L,
            ),
        )
        assertTrue(
            shouldStartIncomingCrossfade(
                positionMs = 174_000L,
                triggerPositionMs = 172_000L,
                durationMs = 180_000L,
                fadeDurationMs = 8_000L,
                bufferedAheadMs = 0L,
                isLocalOrPreview = false,
                waitElapsedMs = AUTOMIX_DEFAULT_MAX_BUFFER_WAIT_MS,
            ),
        )
    }

    @Test
    fun shouldWaitForPreCueSeekBoundsStalledSeekCallbacks() {
        assertFalse(shouldWaitForPreCueSeek(isPreCueInFlight = false, preCueElapsedMs = 0L, remainingOutgoingMs = 10_000L))
        assertTrue(
            shouldWaitForPreCueSeek(
                isPreCueInFlight = true,
                preCueElapsedMs = AUTOMIX_DEFAULT_PRECUE_WAIT_CAP_MS - 1L,
                remainingOutgoingMs = 10_000L,
            ),
        )
        assertFalse(
            shouldWaitForPreCueSeek(
                isPreCueInFlight = true,
                preCueElapsedMs = AUTOMIX_DEFAULT_PRECUE_WAIT_CAP_MS,
                remainingOutgoingMs = 10_000L,
            ),
        )
        assertFalse(shouldWaitForPreCueSeek(isPreCueInFlight = true, preCueElapsedMs = 200L, remainingOutgoingMs = 1_500L))
    }

    @Test
    fun shouldAbortStalledCrossfadeProtectsMicroStallsAndNearEofHandoffs() {
        // Momentary 400ms buffer dip mid-crossfade must NOT mute incoming deck or reset fade window.
        assertFalse(shouldAbortStalledCrossfade(stallElapsedMs = 400L, remainingOutgoingMs = 6_000L))
        assertFalse(shouldAbortStalledCrossfade(stallElapsedMs = 1_799L, remainingOutgoingMs = 6_000L))
        // Sustained stall with plenty of outgoing track left cleanly falls back.
        assertTrue(shouldAbortStalledCrossfade(stallElapsedMs = 1_800L, remainingOutgoingMs = 6_000L))
        // Near EOF (<= 2.5s left), keep already-audible incoming deck alive instead of restarting from 0:00.
        assertFalse(shouldAbortStalledCrossfade(stallElapsedMs = 3_000L, remainingOutgoingMs = 2_000L))
    }

    @Test
    fun isPendingSeekTimedOutPreventsIndefinitePositionFreeze() {
        assertFalse(isPendingSeekTimedOut(elapsedMs = 0L))
        assertFalse(isPendingSeekTimedOut(elapsedMs = IOS_PENDING_SEEK_TIMEOUT_MS - 1L))
        assertTrue(isPendingSeekTimedOut(elapsedMs = IOS_PENDING_SEEK_TIMEOUT_MS))
        assertTrue(isPendingSeekTimedOut(elapsedMs = IOS_PENDING_SEEK_TIMEOUT_MS + 1_000L))
    }

    @Test
    fun shouldStartPreResolvingNextTrackDefersAutoMixUntilUnbufferedAndSettled() {
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = 0L,
                durationMs = 0L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = -1L,
                durationMs = 180_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = 0L,
                durationMs = 180_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = AUTOMIX_PRE_RESOLVE_MIN_POS_MS - 1L,
                durationMs = 180_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = AUTOMIX_PRE_RESOLVE_MIN_POS_MS,
                durationMs = 180_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
                isBuffering = true,
            ),
        )
        assertTrue(
            shouldStartPreResolvingNextTrack(
                positionMs = AUTOMIX_PRE_RESOLVE_MIN_POS_MS,
                durationMs = 180_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
            ),
        )
        assertTrue(
            shouldStartPreResolvingNextTrack(
                positionMs = 0L,
                durationMs = 40_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = 0L,
                durationMs = 40_000L,
                autoMixEnabled = true,
                crossfadeEnabled = false,
                isBuffering = true,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = 2_999L,
                durationMs = 180_000L,
                autoMixEnabled = false,
                crossfadeEnabled = true,
            ),
        )
        assertTrue(
            shouldStartPreResolvingNextTrack(
                positionMs = 3_000L,
                durationMs = 180_000L,
                autoMixEnabled = false,
                crossfadeEnabled = true,
            ),
        )
        assertTrue(
            shouldStartPreResolvingNextTrack(
                positionMs = 0L,
                durationMs = 40_000L,
                autoMixEnabled = false,
                crossfadeEnabled = true,
            ),
        )
        assertFalse(
            shouldStartPreResolvingNextTrack(
                positionMs = 14_999L,
                durationMs = 180_000L,
                autoMixEnabled = false,
                crossfadeEnabled = false,
            ),
        )
        assertTrue(
            shouldStartPreResolvingNextTrack(
                positionMs = 15_000L,
                durationMs = 180_000L,
                autoMixEnabled = false,
                crossfadeEnabled = false,
            ),
        )
    }

    @Test
    fun promotedSuggestionStaysWarmWhenAutoMixEnabled() {
        assertTrue(shouldPromoteSuggestionImmediately(autoMixEnabled = true))
        assertFalse(shouldPromoteSuggestionImmediately(autoMixEnabled = false))
        assertFalse(
            shouldRevokePromotedSuggestion(
                currentInstanceId = null,
                promotedInstanceId = 7L,
                positionMs = 0L,
                durationMs = 200_000L,
                leadMs = 45_000L,
                extraGraceMs = 10_000L,
                autoMixEnabled = true,
            ),
        )
        // Same playback instance with AutoMix on: keep prepared Deck B even at 0:00 or after backward seek.
        assertFalse(
            shouldRevokePromotedSuggestion(
                currentInstanceId = 7L,
                promotedInstanceId = 7L,
                positionMs = 0L,
                durationMs = 200_000L,
                leadMs = 45_000L,
                extraGraceMs = 10_000L,
                autoMixEnabled = true,
            ),
        )
        // Different playback instance still revokes stale promotion.
        assertTrue(
            shouldRevokePromotedSuggestion(
                currentInstanceId = 8L,
                promotedInstanceId = 7L,
                positionMs = 180_000L,
                durationMs = 200_000L,
                leadMs = 45_000L,
                extraGraceMs = 10_000L,
                autoMixEnabled = true,
            ),
        )
        // Plain crossfade still demotes outside lead + grace window.
        assertTrue(
            shouldRevokePromotedSuggestion(
                currentInstanceId = 7L,
                promotedInstanceId = 7L,
                positionMs = 10_000L,
                durationMs = 200_000L,
                leadMs = 20_000L,
                extraGraceMs = 10_000L,
                autoMixEnabled = false,
            ),
        )
        assertFalse(
            shouldRevokePromotedSuggestion(
                currentInstanceId = 7L,
                promotedInstanceId = 7L,
                positionMs = 175_000L,
                durationMs = 200_000L,
                leadMs = 20_000L,
                extraGraceMs = 10_000L,
                autoMixEnabled = false,
            ),
        )
    }

    @Test
    fun preResolveRetryDelayMsBoundsRetries() {
        assertEquals(1_500L, preResolveRetryDelayMs(1))
        assertEquals(4_000L, preResolveRetryDelayMs(2))
        assertEquals(8_000L, preResolveRetryDelayMs(3))
        assertEquals(null, preResolveRetryDelayMs(4))
        assertEquals(null, preResolveRetryDelayMs(0))
    }

    @Test
    fun shouldExposeAutoMixTransitioningSuppressesPreviewAuditions() {
        assertFalse(shouldExposeAutoMixTransitioning(hasActivePlan = false, isPreviewActive = false))
        assertFalse(shouldExposeAutoMixTransitioning(hasActivePlan = false, isPreviewActive = true))
        // Preview audition must NEVER trigger next-song UI, lyrics, or progress handoff.
        assertFalse(shouldExposeAutoMixTransitioning(hasActivePlan = true, isPreviewActive = true))
        // Genuine end-of-track AutoMix transition exposes handoff normally.
        assertTrue(shouldExposeAutoMixTransitioning(hasActivePlan = true, isPreviewActive = false))
    }

    @Test
    fun shouldUpdateAutoMixPlayerRateRespectsDeadbandAndCooldown() {
        assertFalse(shouldUpdateAutoMixPlayerRate(1.0f, 1.008f, elapsedSinceLastUpdateMs = 500L))
        assertFalse(shouldUpdateAutoMixPlayerRate(1.0f, 1.05f, elapsedSinceLastUpdateMs = 40L))
        assertTrue(shouldUpdateAutoMixPlayerRate(1.0f, 1.05f, elapsedSinceLastUpdateMs = null))
        assertTrue(shouldUpdateAutoMixPlayerRate(1.0f, 1.05f, elapsedSinceLastUpdateMs = 120L))
        assertFalse(shouldUpdateAutoMixPlayerRate(1.0f, Float.NaN, elapsedSinceLastUpdateMs = 500L))
        assertFalse(shouldUpdateAutoMixPlayerRate(1.0f, 0f, elapsedSinceLastUpdateMs = 500L))
    }

    @Test
    fun autoMixDeckFilterHandlesInvalidSampleRateAndRecoversFromNaN() {
        val badRate = AutoMixDeckFilter(sampleRate = 0.0, channelCount = 2)
        badRate.configure(AutoMixDeckDspState(active = true, bassGainDb = -12f, highPassCutoffHz = 500f, lowPassCutoffHz = 2_000f))
        assertEquals(0.25, badRate.processSample(0, 0.25))

        val filter = AutoMixDeckFilter(sampleRate = 48_000.0, channelCount = 2)
        filter.configure(AutoMixDeckDspState(active = true, bassGainDb = -10f, highPassCutoffHz = 300f, lowPassCutoffHz = 4_000f))
        assertEquals(0.0, filter.processSample(0, Double.NaN))
        val recovered = filter.processSample(0, 0.5)
        assertTrue(recovered.isFinite())
    }

    @Test
    fun autoMixPlannerAndAnalyzerHandleExtremeInputsWithoutCrashing() {
        val outSong = SongItem("am_out", "Out", null, emptyList(), null, duration = 12L)
        val inSong = SongItem("am_in", "In", null, emptyList(), null, duration = 12L)
        val extremeConfig =
            AutoMixTransitionConfig(
                preset = AutoMixPreset.BLEND,
                bars = 16,
                outgoingCueOffsetMs = -99_000L,
                incomingCueOffsetMs = 99_000L,
                isCustomized = true,
            )
        val plan =
            AutoMixTransitionStore.planTransition(
                outgoing = outSong,
                incoming = inSong,
                outgoingDurationMs = 5_000L,
                incomingDurationMs = 5_000L,
                overrideConfig = extremeConfig,
            )
        assertTrue(plan.outgoingStartMs >= 0L)
        assertTrue(plan.incomingStartMs >= 0L)
        assertTrue(plan.fadeDurationMs >= 1_500L)

        // Zero or huge sample rates must not overflow Int multiplication or throw.
        val zeroRate = analyzePcmForAutoMix("bad_sr_0", FloatArray(1024), sampleRate = 0, durationMs = 10_000L)
        assertFalse(zeroRate.isRealAudioDecoded)
        val hugeRate = analyzePcmForAutoMix("bad_sr_max", FloatArray(1024), sampleRate = Int.MAX_VALUE, durationMs = 10_000L)
        assertFalse(hugeRate.isRealAudioDecoded)
    }

    @Test
    fun skipSilenceAndSponsorBlockYieldToAutoMixWindowsAndPreview() {
        // Mid-song silence well before AutoMix window still skips normally.
        assertFalse(
            shouldSuppressSilenceSkipForAutoMix(
                silenceStartMs = 40_000L,
                silenceEndMs = 43_000L,
                autoMixWindowStartMs = 160_000L,
                isCrossfadeOrPreviewActive = false,
            ),
        )
        // Silence reaching into the AutoMix guard window or during live transition/preview is suppressed.
        assertTrue(
            shouldSuppressSilenceSkipForAutoMix(
                silenceStartMs = 155_000L,
                silenceEndMs = 162_000L,
                autoMixWindowStartMs = 160_000L,
                isCrossfadeOrPreviewActive = false,
            ),
        )
        assertTrue(
            shouldSuppressSilenceSkipForAutoMix(
                silenceStartMs = 20_000L,
                silenceEndMs = 22_000L,
                autoMixWindowStartMs = null,
                isCrossfadeOrPreviewActive = true,
            ),
        )

        // SponsorBlock runs mid-song but backs off during preview, loading, transitioning, or near mix window.
        assertFalse(
            shouldBlockSponsorBlockForAutoMix(
                isCrossfadeReportingActive = false,
                isAutoMixTransitioning = false,
                isAutoMixPreviewActive = false,
                isAutoMixPreviewLoading = false,
                autoMixEnabled = true,
                positionMs = 60_000L,
                autoMixWindowStartMs = 160_000L,
            ),
        )
        assertTrue(
            shouldBlockSponsorBlockForAutoMix(
                isCrossfadeReportingActive = false,
                isAutoMixTransitioning = true,
                isAutoMixPreviewActive = false,
                isAutoMixPreviewLoading = false,
                autoMixEnabled = true,
                positionMs = 60_000L,
                autoMixWindowStartMs = 160_000L,
            ),
        )
        assertTrue(
            shouldBlockSponsorBlockForAutoMix(
                isCrossfadeReportingActive = false,
                isAutoMixTransitioning = false,
                isAutoMixPreviewActive = true,
                isAutoMixPreviewLoading = false,
                autoMixEnabled = false,
                positionMs = 30_000L,
                autoMixWindowStartMs = null,
            ),
        )
        assertTrue(
            shouldBlockSponsorBlockForAutoMix(
                isCrossfadeReportingActive = false,
                isAutoMixTransitioning = false,
                isAutoMixPreviewActive = false,
                isAutoMixPreviewLoading = false,
                autoMixEnabled = true,
                positionMs = 159_000L,
                autoMixWindowStartMs = 160_000L,
            ),
        )
    }

    @Test
    fun lyricsAutoFetchTimeoutsStayBoundedPerProvider() {
        assertEquals(AUTO_LYPRIO_PROVIDER_TIMEOUT_MS, lyricsAutoFetchTimeoutMs(LyricsProvider.LYPRIO))
        assertEquals(AUTO_LYRICS_PROVIDER_TIMEOUT_MS, lyricsAutoFetchTimeoutMs(LyricsProvider.LRCLIB))
        assertEquals(AUTO_LYRICS_PROVIDER_TIMEOUT_MS, lyricsAutoFetchTimeoutMs(LyricsProvider.BETTERLYRICS))
        assertTrue(AUTO_LYPRIO_PROVIDER_TIMEOUT_MS < 50_000L)
        assertTrue(AUTO_LYRICS_PROVIDER_TIMEOUT_MS <= 7_000L)
    }
}
