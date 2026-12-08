package com.metrolist.shared.playback

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.canSwitchToAudioTrack
import com.metrolist.shared.model.isLive
import com.metrolist.shared.model.isLiveType

internal fun iosPlaybackSampleIntervalMs(uiObserving: Boolean): Long = if (uiObserving) 100L else 1_000L

internal fun nextIosPlaybackBoundaryMs(
    positionMs: Long,
    durationMs: Long,
    fadeDurationMs: Long,
    silenceIntervals: List<SilenceInterval>,
    lastSilenceSkipEndMs: Long,
    preparationDurationMs: Long = durationMs,
): Long? {
    val transitionPoints =
        buildList {
            add(3_001L)
            if (durationMs > 0L) {
                add(durationMs)
                if (fadeDurationMs > 0L) add((durationMs - fadeDurationMs).coerceAtLeast(1L))
            }
            if (preparationDurationMs > 0L) add(minOf(15_000L, (preparationDurationMs - 30_000L).coerceAtLeast(1L)))
            silenceIntervals.forEach { if (it.endMs > lastSilenceSkipEndMs) add(it.startMs) }
        }
    return transitionPoints.filter { it > positionMs }.minOrNull()
}

internal const val AUTOMIX_DEFAULT_PRE_CUE_LEAD_MS = 20_000L
internal const val AUTOMIX_DEFAULT_MIN_START_BUFFER_MS = 3_500L
internal const val AUTOMIX_DEFAULT_MAX_BUFFER_WAIT_MS = 2_000L
internal const val AUTOMIX_DEFAULT_PRECUE_WAIT_CAP_MS = 2_000L
internal const val AUTOMIX_DEFAULT_STALL_GRACE_MS = 1_800L
internal const val AUTOMIX_DEFAULT_FORCED_START_REMAINING_MS = 2_500L
internal const val AUTOMIX_LOOKAHEAD_WARM_DELAY_MS = 3_500L
internal const val AUTOMIX_PRIMARY_TAP_TIMEOUT_MS = 3_000L
internal const val AUTO_AUDIO_SWITCH_TIMEOUT_MS = 2_500L
internal const val AUTO_AUDIO_SWITCH_PARALLEL_DELAY_MS = 350L
internal const val IOS_MV_PREWARM_SETTLE_DELAY_MS = 2_500L
internal const val IOS_LOCAL_ANALYSIS_DEFER_MS = 1_200L
internal const val IOS_PENDING_SEEK_TIMEOUT_MS = 2_500L
private const val AUTOMIX_RANGE_START_TOLERANCE_MS = 500L
internal const val AUTOMIX_PRE_RESOLVE_MIN_POS_MS = 1_500L
private const val AUTOMIX_PRE_RESOLVE_TAIL_MS = 45_000L
private const val CROSSFADE_PRE_RESOLVE_MIN_POS_MS = 3_000L
private const val CROSSFADE_PRE_RESOLVE_TAIL_MS = 45_000L
private const val STANDARD_PRE_RESOLVE_MIN_POS_MS = 15_000L
private const val STANDARD_PRE_RESOLVE_TAIL_MS = 30_000L

internal fun shouldAutoSwitchVideoToAudio(
    song: SongItem,
    preferAudioOverVideo: Boolean,
    isVideoModeActive: Boolean,
    isVideoModeTarget: Boolean,
    guestLocked: Boolean,
    inListenTogether: Boolean,
    isRemoteFollowing: Boolean,
    startPositionMs: Long? = null,
): Boolean =
    preferAudioOverVideo &&
        !isVideoModeActive &&
        !isVideoModeTarget &&
        !guestLocked &&
        !inListenTogether &&
        !isRemoteFollowing &&
        (startPositionMs == null || startPositionMs <= 0L) &&
        song.canSwitchToAudioTrack &&
        !song.isLive &&
        !isLiveType(song.musicVideoType)

internal fun SongItem.withAudioSwitchContextFrom(source: SongItem): SongItem =
    copy(
        queueSourceTitle = source.queueSourceTitle ?: queueSourceTitle,
        playlistSetVideoId = source.playlistSetVideoId,
        playlistAddedOrder = source.playlistAddedOrder,
        playlistLocalMappingId = source.playlistLocalMappingId,
        playlistOccurrenceId = source.playlistOccurrenceId,
        originalQueueItemId = source.originalQueueItemId ?: source.id,
    )

internal fun shouldStartPreResolvingNextTrack(
    positionMs: Long,
    durationMs: Long,
    autoMixEnabled: Boolean,
    crossfadeEnabled: Boolean,
    isBuffering: Boolean = false,
): Boolean {
    if (isBuffering || durationMs <= 0L || positionMs < 0L) return false
    return when {
        autoMixEnabled -> positionMs >= AUTOMIX_PRE_RESOLVE_MIN_POS_MS || positionMs >= durationMs - AUTOMIX_PRE_RESOLVE_TAIL_MS
        crossfadeEnabled -> positionMs >= CROSSFADE_PRE_RESOLVE_MIN_POS_MS || positionMs >= durationMs - CROSSFADE_PRE_RESOLVE_TAIL_MS
        else -> positionMs >= STANDARD_PRE_RESOLVE_MIN_POS_MS || positionMs >= durationMs - STANDARD_PRE_RESOLVE_TAIL_MS
    }
}

internal fun shouldPromoteSuggestionImmediately(autoMixEnabled: Boolean): Boolean = autoMixEnabled

internal fun shouldRevokePromotedSuggestion(
    currentInstanceId: Long?,
    promotedInstanceId: Long,
    positionMs: Long,
    durationMs: Long,
    leadMs: Long,
    extraGraceMs: Long,
    autoMixEnabled: Boolean,
): Boolean {
    if (currentInstanceId == null) return false
    if (currentInstanceId != promotedInstanceId) return true
    if (autoMixEnabled) return false
    return durationMs > 0L && durationMs - positionMs > leadMs + extraGraceMs
}

internal fun preResolveRetryDelayMs(attempt: Int): Long? =
    when (attempt) {
        1 -> 1_500L
        2 -> 4_000L
        3 -> 8_000L
        else -> null
    }

internal fun isPendingSeekTimedOut(
    elapsedMs: Long,
    timeoutMs: Long = IOS_PENDING_SEEK_TIMEOUT_MS,
): Boolean = elapsedMs >= timeoutMs.coerceAtLeast(1L)

internal fun shouldPreCueIncomingAutoMix(
    positionMs: Long,
    triggerPositionMs: Long,
    incomingStartMs: Long,
    preCueLeadMs: Long = AUTOMIX_DEFAULT_PRE_CUE_LEAD_MS,
): Boolean {
    if (incomingStartMs <= 0L || positionMs <= 0L || triggerPositionMs <= 0L) return false
    val leadStartMs = (triggerPositionMs - preCueLeadMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    return positionMs in leadStartMs until triggerPositionMs
}

internal fun incomingBufferedAheadMs(
    cuePositionMs: Long,
    loadedRangesMs: List<Pair<Long, Long>>,
): Long {
    val safeCue = cuePositionMs.coerceAtLeast(0L)
    var bestAhead = 0L
    for ((startMs, endMs) in loadedRangesMs) {
        if (startMs <= safeCue + AUTOMIX_RANGE_START_TOLERANCE_MS && endMs >= safeCue) {
            val ahead = endMs - safeCue
            if (ahead > bestAhead) bestAhead = ahead
        }
    }
    return bestAhead
}

internal fun shouldStartIncomingCrossfade(
    positionMs: Long,
    triggerPositionMs: Long,
    durationMs: Long,
    fadeDurationMs: Long,
    bufferedAheadMs: Long,
    minBufferedAheadMs: Long = AUTOMIX_DEFAULT_MIN_START_BUFFER_MS,
    isLocalOrPreview: Boolean = false,
    forcedFallbackRemainingMs: Long = AUTOMIX_DEFAULT_FORCED_START_REMAINING_MS,
    waitElapsedMs: Long = 0L,
    maxBufferWaitMs: Long = AUTOMIX_DEFAULT_MAX_BUFFER_WAIT_MS,
): Boolean {
    if (fadeDurationMs <= 0L || positionMs <= 0L || positionMs < triggerPositionMs || positionMs >= durationMs) {
        return false
    }
    if (isLocalOrPreview || bufferedAheadMs >= minBufferedAheadMs || waitElapsedMs >= maxBufferWaitMs) {
        return true
    }
    val remainingMs = durationMs - positionMs
    return remainingMs <= minOf(fadeDurationMs, forcedFallbackRemainingMs)
}

internal fun shouldWaitForPreCueSeek(
    isPreCueInFlight: Boolean,
    preCueElapsedMs: Long,
    remainingOutgoingMs: Long,
    maxPreCueWaitMs: Long = AUTOMIX_DEFAULT_PRECUE_WAIT_CAP_MS,
): Boolean = isPreCueInFlight && remainingOutgoingMs > 1_500L && preCueElapsedMs < maxPreCueWaitMs

internal fun shouldAbortStalledCrossfade(
    stallElapsedMs: Long,
    remainingOutgoingMs: Long,
    maxStallGraceMs: Long = AUTOMIX_DEFAULT_STALL_GRACE_MS,
    minRemainingToAbortMs: Long = AUTOMIX_DEFAULT_FORCED_START_REMAINING_MS,
): Boolean = stallElapsedMs >= maxStallGraceMs && remainingOutgoingMs > minRemainingToAbortMs

internal const val AUTOMIX_RATE_CHANGE_THRESHOLD = 0.015f
internal const val AUTOMIX_RATE_UPDATE_INTERVAL_MS = 120L
internal const val AUTOMIX_TAP_READY_TIMEOUT_MS = 6_000L
internal const val AUTOMIX_SPONSORBLOCK_GUARD_LEAD_MS = 1_500L
internal const val AUTOMIX_SILENCE_GUARD_LEAD_MS = 1_000L

/**
 * Only exposes AutoMix transition hand-off UI (artwork glide, title/lyrics crossfade, slider badge)
 * during genuine queue transitions — never during interactive AutoMix sheet preview auditions.
 */
internal fun shouldExposeAutoMixTransitioning(
    hasActivePlan: Boolean,
    isPreviewActive: Boolean,
): Boolean = hasActivePlan && !isPreviewActive

/**
 * Suppresses trailing/overlapping silence skips whenever they would jump across or interrupt an
 * active AutoMix transition or preview audition.
 */
internal fun shouldSuppressSilenceSkipForAutoMix(
    silenceStartMs: Long,
    silenceEndMs: Long,
    autoMixWindowStartMs: Long?,
    isCrossfadeOrPreviewActive: Boolean,
    guardLeadMs: Long = AUTOMIX_SILENCE_GUARD_LEAD_MS,
): Boolean {
    if (isCrossfadeOrPreviewActive) return true
    val windowStart = autoMixWindowStartMs?.takeIf { it > 0L } ?: return false
    val protectedStart = (windowStart - guardLeadMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    return silenceEndMs >= protectedStart || silenceStartMs >= protectedStart
}

/**
 * Prevents SponsorBlock outro/non-music skips from interrupting a live AutoMix transition,
 * an interactive AutoMix preview audition, or a track about to enter its AutoMix window.
 */
internal fun shouldBlockSponsorBlockForAutoMix(
    isCrossfadeReportingActive: Boolean,
    isAutoMixTransitioning: Boolean,
    isAutoMixPreviewActive: Boolean,
    isAutoMixPreviewLoading: Boolean,
    autoMixEnabled: Boolean,
    positionMs: Long,
    autoMixWindowStartMs: Long?,
    guardLeadMs: Long = AUTOMIX_SPONSORBLOCK_GUARD_LEAD_MS,
): Boolean {
    if (isCrossfadeReportingActive || isAutoMixTransitioning || isAutoMixPreviewActive || isAutoMixPreviewLoading) {
        return true
    }
    if (!autoMixEnabled) return false
    val windowStart = autoMixWindowStartMs?.takeIf { it > 0L } ?: return false
    return positionMs >= (windowStart - guardLeadMs.coerceAtLeast(0L)).coerceAtLeast(0L)
}

/**
 * Throttles live `AVPlayer.rate` writes so iOS CoreAudio's time-pitch unit isn't re-scheduled on
 * every fade tick, eliminating audible micro-stutters during tempo sync & quick-cut ramps.
 */
internal fun shouldUpdateAutoMixPlayerRate(
    currentRate: Float,
    targetRate: Float,
    elapsedSinceLastUpdateMs: Long?,
    threshold: Float = AUTOMIX_RATE_CHANGE_THRESHOLD,
    minIntervalMs: Long = AUTOMIX_RATE_UPDATE_INTERVAL_MS,
): Boolean {
    if (!currentRate.isFinite() || !targetRate.isFinite() || targetRate <= 0f) return false
    if (kotlin.math.abs(currentRate - targetRate) <= threshold) return false
    return elapsedSinceLastUpdateMs == null || elapsedSinceLastUpdateMs >= minIntervalMs
}
