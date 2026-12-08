package com.metrolist.shared.playback

import com.metrolist.shared.api.artwork.CanvasPlaybackWatchdog
import com.metrolist.shared.ui.mobile.clampHeroPreviewSeekMs
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.CMTimeRangeValue
import platform.AVFoundation.automaticallyWaitsToMinimizeStalling
import platform.AVFoundation.cancelPendingSeeks
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.duration
import platform.AVFoundation.error
import platform.AVFoundation.loadedTimeRanges
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.preferredForwardBufferDuration
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.status
import platform.AVFoundation.timeControlStatus
import platform.AVFoundation.volume
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.CoreMedia.CMTimeRangeGetEnd
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSValue
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.math.abs
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
internal class IosMusicVideoSurfacePlayer(
    url: String,
    headers: Map<String, String>,
    private val withAudio: Boolean = false,
    audioUrl: String? = null,
    startMuted: Boolean = false,
    companionAudioAsset: AVURLAsset? = null,
    private val companionAudioUnavailable: Boolean = false,
    private val onClose: (() -> Unit)? = null,
) {
    private val player = AVPlayer()
    private val audioPlayer: AVPlayer? =
        if (withAudio && !companionAudioUnavailable && (companionAudioAsset != null || (!audioUrl.isNullOrBlank() && audioUrl != url))) {
            AVPlayer()
        } else {
            null
        }
    val layer = AVPlayerLayer.playerLayerWithPlayer(player)
    private var closed = false
    private var surfaceGeneration = 0L
    private var attachedSurfaceGeneration: Long? = null
    private val seekLifecycle = MusicVideoSeekLifecycle()
    private val driftRetryPolicy = MusicVideoDriftRetryPolicy(SEEK_POST_SEEK_DRIFT_TOLERANCE_MS, MAX_SLOW_SEEK_CORRECTIONS)
    var driftRecoveryFailed = false
        private set
    private var latestTargetPositionMs = 0L
    private var latestTargetUpdatedAt: TimeMark? = null
    private var latestPlaybackSpeed = 1f
    private var userSeekPending = false
    val positionSynchronized: Boolean
        get() = seekLifecycle.positionSynchronized
    private val foreground: Boolean
        get() = seekLifecycle.isForeground
    private var expectingProgress = false
    private var lastPositionMs: Long? = null
    private var renderedProgress = 0L
    private var completedSeekGeneration = 0L
    private var lastProgressSeekGeneration = 0L
    private var seekCooldownStartedAt: TimeMark? = null
    private var standaloneSeekGeneration = 0L
    private var standaloneSeekInFlight = false
    private var standaloneSeekCompleted = false
    private var standaloneSeekCompletedAt: TimeMark? = null
    private var pendingStandalonePrepareMs: Long? = null
    private var pendingStandaloneSeekToleranceSec: Double = 0.1
    private var requestedStandaloneTargetMs: Long = -1L
    var standaloneTargetMs: Long = 0L
        private set
    private var standaloneAudioEnabled = withAudio && !startMuted
    private var audioSyncCooldownStartedAt: TimeMark? = null
    private var scrubChaseInFlight = false
    private var scrubPendingTargetMs: Long? = null
    private val watchdog = CanvasPlaybackWatchdog()
    private val watchdogClock = TimeSource.Monotonic.markNow()
    private var failureObserver: Any? = null
    private var endObserver: Any? = null
    private var audioFailureObserver: Any? = null
    private var didFail = false
    private var didReachEnd = false

    init {
        // The artist page preview is a standalone audition: it owns its audio track and session
        // once unmuted for visible playback (kept muted during silent pre-buffering).
        if (standaloneAudioEnabled) ensurePlaybackAudioSession()
        applyAudioRouting()
        player.automaticallyWaitsToMinimizeStalling = withAudio
        setFillContainer(false)
        val headerOptions: Map<Any?, *>? =
            headers.takeIf { it.isNotEmpty() }?.let { mapOf<Any?, Any>("AVURLAssetHTTPHeaderFieldsKey" to it) }
        val forwardBufferSec = if (withAudio) 1.5 else 3.0
        val nativeUrl = NSURL.URLWithString(url)
        if (nativeUrl != null) {
            val asset = AVURLAsset(uRL = nativeUrl, options = headerOptions)
            val item = AVPlayerItem(asset = asset)
            item.preferredForwardBufferDuration = forwardBufferSec
            player.replaceCurrentItemWithPlayerItem(item)
            failureObserver =
                NSNotificationCenter.defaultCenter.addObserverForName(
                    AVPlayerItemFailedToPlayToEndTimeNotification,
                    item,
                    NSOperationQueue.mainQueue,
                ) {
                    didFail = true
                }
            endObserver =
                NSNotificationCenter.defaultCenter.addObserverForName(
                    AVPlayerItemDidPlayToEndTimeNotification,
                    item,
                    NSOperationQueue.mainQueue,
                ) {
                    didReachEnd = true
                }
        }
        val companion = audioPlayer
        val resolvedAudioAsset =
            if (companion != null) {
                companionAudioAsset
                    ?: audioUrl?.let(NSURL::URLWithString)?.let { AVURLAsset(uRL = it, options = headerOptions) }
            } else {
                null
            }
        if (companionAudioUnavailable) {
            didFail = true
        } else if (companion != null && resolvedAudioAsset != null) {
            companion.automaticallyWaitsToMinimizeStalling = true
            val audioItem = AVPlayerItem(asset = resolvedAudioAsset)
            audioItem.preferredForwardBufferDuration = forwardBufferSec
            companion.replaceCurrentItemWithPlayerItem(audioItem)
            applyAudioRouting()
            audioFailureObserver =
                NSNotificationCenter.defaultCenter.addObserverForName(
                    AVPlayerItemFailedToPlayToEndTimeNotification,
                    audioItem,
                    NSOperationQueue.mainQueue,
                ) {
                    didFail = true
                }
        }
    }

    val failed: Boolean
        get() =
            closed ||
                didFail ||
                player.currentItem == null ||
                player.currentItem?.status == AVPlayerItemStatusFailed ||
                (
                    audioPlayer != null &&
                        (audioPlayer.currentItem == null || audioPlayer.currentItem?.status == AVPlayerItemStatusFailed)
                )

    fun failureSummary(): String {
        val videoErr = player.currentItem?.error
        val audioErr = audioPlayer?.currentItem?.error
        return when {
            companionAudioUnavailable -> "companionAudioUnavailable"
            videoErr != null -> "video:${videoErr.domain}#${videoErr.code}"
            audioErr != null -> "audio:${audioErr.domain}#${audioErr.code}"
            didFail -> "failedToPlayToEnd"
            driftRecoveryFailed -> "driftRecoveryFailed"
            player.currentItem == null -> "noVideoItem"
            audioPlayer != null && audioPlayer.currentItem == null -> "noAudioItem"
            else -> "unknown"
        }
    }

    val ready: Boolean
        get() =
            !closed &&
                (layer.readyForDisplay || player.currentItem?.status == AVPlayerItemStatusReadyToPlay) &&
                (audioPlayer == null || audioPlayer.currentItem?.status == AVPlayerItemStatusReadyToPlay)

    /** True once the AVPlayerItem(s) finished header parsing and can accept an accurate seek. */
    val prepared: Boolean
        get() =
            !closed &&
                player.currentItem?.status == AVPlayerItemStatusReadyToPlay &&
                (audioPlayer == null || audioPlayer.currentItem?.status == AVPlayerItemStatusReadyToPlay)

    /** True while media headers, target seek, or playback buffers are still filling. */
    val isBuffering: Boolean
        get() =
            !closed &&
                !didReachEnd &&
                (
                    !prepared ||
                        standaloneSeekInFlight ||
                        player.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate ||
                        audioPlayer?.timeControlStatus == AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
                )

    /**
     * True once prepare + seek to [standaloneTargetMs] have completed and data is buffered near the
     * target offset (or after a short grace window for paused HLS playlists that only fill on play).
     */
    val standaloneSurfaceReady: Boolean
        get() {
            if (closed || !prepared || !standaloneSeekCompleted || standaloneSeekInFlight) return false
            if (hasBufferedNearTarget()) return true
            val completedAt = standaloneSeekCompletedAt ?: return false
            return completedAt.elapsedNow().inWholeMilliseconds >= STANDALONE_BUFFER_GRACE_MS
        }

    /**
     * True only after the seeked video frame is actually ready to present on [layer], preventing
     * premature reveal of an unrendered black host surface on [AVPlayerItemStatusReadyToPlay] alone.
     */
    val firstFrameReady: Boolean
        get() =
            !closed &&
                prepared &&
                standaloneSeekCompleted &&
                !standaloneSeekInFlight &&
                layer.readyForDisplay &&
                (
                    player.timeControlStatus == AVPlayerTimeControlStatusPlaying ||
                        !expectingProgress ||
                        hasBufferedNearTarget()
                )

    val ended: Boolean
        get() = !closed && didReachEnd

    val isStandaloneSeeking: Boolean
        get() = !closed && (standaloneSeekInFlight || scrubChaseInFlight)

    /** True once the layer has painted at least one frame and the item remains ready, even while scrubbing. */
    val hasVisibleFrame: Boolean
        get() = !closed && prepared && layer.readyForDisplay

    fun durationMs(): Long? {
        if (closed) return null
        val item = player.currentItem ?: return null
        val seconds = CMTimeGetSeconds(item.duration)
        if (!seconds.isFinite() || seconds <= 0.0) return null
        return (seconds * 1000.0).toLong()
    }

    fun setStandaloneAudioEnabled(enabled: Boolean) {
        val next = withAudio && enabled
        if (standaloneAudioEnabled == next) return
        standaloneAudioEnabled = next
        if (next && foreground && !closed) ensurePlaybackAudioSession()
        applyAudioRouting()
    }

    private fun applyAudioRouting() {
        val audioActive = withAudio && standaloneAudioEnabled
        val videoOwnsAudio = audioActive && audioPlayer == null
        player.muted = !videoOwnsAudio
        player.volume = if (videoOwnsAudio) 1f else 0f
        audioPlayer?.let { companion ->
            companion.muted = !audioActive
            companion.volume = if (audioActive) 1f else 0f
        }
    }

    private fun ensurePlaybackAudioSession() {
        if (!withAudio || !standaloneAudioEnabled || closed) return
        runCatching {
            val session = AVAudioSession.sharedInstance()
            if (session.category != AVAudioSessionCategoryPlayback) {
                session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            }
            session.setActive(true, error = null)
        }
    }

    private fun hasBufferedNearTarget(): Boolean {
        val item = player.currentItem ?: return false
        val currentSec = CMTimeGetSeconds(player.currentTime())
        val anchorSec = if (currentSec.isFinite()) currentSec else (standaloneTargetMs / 1000.0)
        for (value in item.loadedTimeRanges) {
            val range = (value as? NSValue)?.CMTimeRangeValue ?: continue
            val start = range.useContents { CMTimeGetSeconds(start.readValue()) }
            val end = CMTimeGetSeconds(CMTimeRangeGetEnd(range))
            if (start.isFinite() && end.isFinite() && start <= anchorSec + 0.5 && end >= anchorSec + 0.2) {
                return true
            }
        }
        return false
    }

    fun currentPositionMs(): Long? {
        if (closed) return null
        val seconds = CMTimeGetSeconds((audioPlayer ?: player).currentTime())
        if (!seconds.isFinite()) return null
        return (seconds * 1000.0).toLong().coerceAtLeast(0L)
    }

    /**
     * Begins preparing and seeking a standalone preview to [positionMs] while paused, before any
     * native video view is mounted on screen. Call [pollStandalonePreparation] until prepared.
     */
    fun prepareStandaloneAt(
        positionMs: Long,
        seekToleranceSec: Double = 0.1,
    ) {
        if (closed) return
        val targetMs = positionMs.coerceAtLeast(0L)
        val safeTolerance = seekToleranceSec.coerceAtLeast(0.05)
        val matchesExisting = requestedStandaloneTargetMs == targetMs || standaloneTargetMs == targetMs
        if (matchesExisting &&
            (standaloneSeekCompleted || standaloneSeekInFlight || pendingStandalonePrepareMs == targetMs)
        ) {
            pendingStandaloneSeekToleranceSec = safeTolerance
            pollStandalonePreparation()
            return
        }
        requestedStandaloneTargetMs = targetMs
        standaloneTargetMs = targetMs
        standaloneSeekCompleted = false
        standaloneSeekCompletedAt = null
        pendingStandalonePrepareMs = targetMs
        pendingStandaloneSeekToleranceSec = safeTolerance
        didReachEnd = false
        if (prepared) {
            pendingStandalonePrepareMs = null
            startStandaloneAt(targetMs, playing = false, seekToleranceSec = safeTolerance)
        }
    }

    /** Triggers the deferred [prepareStandaloneAt] seek as soon as header parsing completes. */
    fun pollStandalonePreparation() {
        if (closed) return
        val pending = pendingStandalonePrepareMs ?: return
        if (!prepared) return
        pendingStandalonePrepareMs = null
        startStandaloneAt(pending, playing = false, seekToleranceSec = pendingStandaloneSeekToleranceSec)
    }

    /**
     * Seeks a standalone preview once to [positionMs] and starts native AVPlayer clock playback
     * once the seek completes, preventing the frame-0 audio blip and drift-seek stutters.
     */
    fun startStandaloneAt(
        positionMs: Long,
        playing: Boolean,
        seekToleranceSec: Double = 0.1,
    ) {
        if (closed) return
        val safeRequestedMs = positionMs.coerceAtLeast(0L)
        val targetMs = clampHeroPreviewSeekMs(safeRequestedMs, durationMs())
        requestedStandaloneTargetMs = safeRequestedMs
        standaloneTargetMs = targetMs
        pendingStandalonePrepareMs = null
        val gen = ++standaloneSeekGeneration
        scrubChaseInFlight = false
        scrubPendingTargetMs = null
        didReachEnd = false
        expectingProgress = playing
        standaloneSeekCompleted = false
        standaloneSeekCompletedAt = null
        watchdog.reset()
        audioSyncCooldownStartedAt = null
        player.pause()
        audioPlayer?.pause()
        player.currentItem?.cancelPendingSeeks()
        audioPlayer?.currentItem?.cancelPendingSeeks()
        val currentMs = currentPositionMs() ?: 0L
        if (targetMs == 0L && currentMs <= 50L) {
            standaloneSeekInFlight = false
            standaloneSeekCompleted = true
            standaloneSeekCompletedAt = TimeSource.Monotonic.markNow()
            setStandalonePlaying(playing)
            return
        }
        standaloneSeekInFlight = true
        val safeTolerance = seekToleranceSec.coerceAtLeast(0.05)
        val fastKeyframeSnap = safeTolerance > 0.5
        val target = CMTimeMakeWithSeconds(targetMs / 1000.0, 600)
        val toleranceBefore = CMTimeMakeWithSeconds(safeTolerance, 600)
        // Prefer snapping to the preceding IDR keyframe so untrimmed previews keep tail headroom.
        val toleranceAfter = CMTimeMakeWithSeconds(if (fastKeyframeSnap) minOf(safeTolerance, 1.0) else safeTolerance, 600)
        val companion = audioPlayer
        var videoDone = false
        var audioDone = companion == null
        var audioAligned = companion == null || !fastKeyframeSnap
        var audioSeekToken = 0L
        val initialAudioToken = if (companion != null) ++audioSeekToken else 0L

        fun finishIfReady() {
            if (videoDone && audioDone && audioAligned) {
                standaloneSeekInFlight = false
                standaloneSeekCompleted = true
                standaloneSeekCompletedAt = TimeSource.Monotonic.markNow()
                completedSeekGeneration++
                setStandalonePlaying(expectingProgress)
            }
        }

        // AVPlayer.seekToTime completion handlers may run on arbitrary AVFoundation queues; hop
        // to the main queue so dual-player countdown and playback state updates never race.
        player.seekToTime(target, toleranceBefore = toleranceBefore, toleranceAfter = toleranceAfter) { _ ->
            dispatch_async(dispatch_get_main_queue()) {
                if (closed || gen != standaloneSeekGeneration) return@dispatch_async
                videoDone = true
                val landedSec = CMTimeGetSeconds(player.currentTime())
                if (fastKeyframeSnap && landedSec.isFinite()) {
                    standaloneTargetMs = (landedSec * 1000.0).toLong().coerceAtLeast(0L)
                }
                if (!audioAligned && companion != null) {
                    audioAligned = true
                    if (landedSec.isFinite() && abs(landedSec - targetMs / 1000.0) > 0.25) {
                        audioDone = false
                        val alignedToken = ++audioSeekToken
                        companion.currentItem?.cancelPendingSeeks()
                        val alignedTarget = CMTimeMakeWithSeconds(landedSec.coerceAtLeast(0.0), 600)
                        val tightTol = CMTimeMakeWithSeconds(0.05, 600)
                        companion.seekToTime(alignedTarget, toleranceBefore = tightTol, toleranceAfter = tightTol) { _ ->
                            dispatch_async(dispatch_get_main_queue()) {
                                if (!closed && gen == standaloneSeekGeneration && alignedToken == audioSeekToken) {
                                    audioDone = true
                                    finishIfReady()
                                }
                            }
                        }
                        return@dispatch_async
                    }
                }
                finishIfReady()
            }
        }
        if (companion != null) {
            val audioTol = CMTimeMakeWithSeconds(if (fastKeyframeSnap) 0.1 else safeTolerance, 600)
            companion.seekToTime(target, toleranceBefore = audioTol, toleranceAfter = audioTol) { _ ->
                dispatch_async(dispatch_get_main_queue()) {
                    if (!closed && gen == standaloneSeekGeneration && initialAudioToken == audioSeekToken) {
                        audioDone = true
                        finishIfReady()
                    }
                }
            }
        }
    }

    /**
     * Smooth live-scrubbing seek following Apple QA1820: pauses playback and lets any in-flight
     * video frame decode finish and present before chasing the latest finger position so frames
     * update continuously while dragging handles or the timeline playhead.
     */
    fun scrubStandaloneTo(positionMs: Long) {
        if (closed) return
        val targetMs = positionMs.coerceAtLeast(0L)
        standaloneTargetMs = targetMs
        didReachEnd = false
        expectingProgress = false
        if (player.rate != 0f) player.pause()
        audioPlayer?.let { if (it.rate != 0f) it.pause() }
        if (!prepared) {
            pendingStandalonePrepareMs = targetMs
            return
        }
        pendingStandalonePrepareMs = null
        scrubPendingTargetMs = targetMs
        if (!scrubChaseInFlight) {
            dispatchNextScrubSeek()
        }
    }

    private fun dispatchNextScrubSeek() {
        if (closed) {
            scrubChaseInFlight = false
            scrubPendingTargetMs = null
            return
        }
        val nextMs = scrubPendingTargetMs
        if (nextMs == null) {
            scrubChaseInFlight = false
            return
        }
        scrubPendingTargetMs = null
        scrubChaseInFlight = true
        val gen = ++standaloneSeekGeneration
        val target = CMTimeMakeWithSeconds(nextMs / 1000.0, 600)
        val tolerance = CMTimeMakeWithSeconds(0.05, 600)
        player.seekToTime(target, toleranceBefore = tolerance, toleranceAfter = tolerance) { _ ->
            dispatch_async(dispatch_get_main_queue()) {
                if (closed || gen != standaloneSeekGeneration) return@dispatch_async
                standaloneSeekCompleted = true
                standaloneSeekCompletedAt = TimeSource.Monotonic.markNow()
                completedSeekGeneration++
                if (scrubPendingTargetMs != null) {
                    dispatchNextScrubSeek()
                } else {
                    scrubChaseInFlight = false
                }
            }
        }
    }

    /** Ends an active scrub gesture, re-aligning video and any companion audio track at [positionMs]. */
    fun finishStandaloneScrub(
        positionMs: Long,
        playing: Boolean,
    ) {
        if (closed) return
        scrubPendingTargetMs = null
        scrubChaseInFlight = false
        startStandaloneAt(positionMs, playing = playing)
    }

    /** Drives standalone preview play/pause while keeping AVAudioSession active and unmuted. */
    fun setStandalonePlaying(playing: Boolean) {
        if (closed) return
        if (expectingProgress != playing) {
            expectingProgress = playing
            watchdog.reset()
        }
        if (!playing || !foreground || didReachEnd) {
            if (player.rate != 0f) player.pause()
            audioPlayer?.let { if (it.rate != 0f) it.pause() }
            return
        }
        if (standaloneSeekInFlight) return
        ensurePlaybackAudioSession()
        applyAudioRouting()
        if (player.rate == 0f) player.play()
        val companion = audioPlayer ?: return
        if (companion.rate == 0f) companion.play()
        val lastSyncMs = audioSyncCooldownStartedAt?.elapsedNow()?.inWholeMilliseconds
        if (lastSyncMs != null && lastSyncMs < SEEK_RETRY_COOLDOWN_MS) return
        val videoSec = CMTimeGetSeconds(player.currentTime())
        val audioSec = CMTimeGetSeconds(companion.currentTime())
        if (videoSec.isFinite() && audioSec.isFinite() && abs((videoSec - audioSec) * 1000.0) > STANDALONE_AV_DRIFT_MS) {
            audioSyncCooldownStartedAt = TimeSource.Monotonic.markNow()
            val target = CMTimeMakeWithSeconds(audioSec.coerceAtLeast(0.0), 600)
            val tolerance = CMTimeMakeWithSeconds(0.1, 600)
            player.seekToTime(target, toleranceBefore = tolerance, toleranceAfter = tolerance) { _ ->
                dispatch_async(dispatch_get_main_queue()) {
                    if (!closed && expectingProgress && foreground && player.rate == 0f) {
                        player.play()
                    }
                }
            }
        }
    }

    fun setFillContainer(fillContainer: Boolean) {
        if (!closed) {
            layer.videoGravity = if (fillContainer) AVLayerVideoGravityResizeAspectFill else AVLayerVideoGravityResizeAspect
        }
    }

    fun attach(): Long = (++surfaceGeneration).also { attachedSurfaceGeneration = it }

    /**
     * Pre-positions the muted, paused AVPlayerItem close to [positionMs] in the background
     * before the user taps the Video button so switching into MV mode renders Frame 1 immediately.
     */
    fun prewarmAt(positionMs: Long) {
        if (closed || attachedSurfaceGeneration != null) return
        val targetMs = positionMs.coerceAtLeast(0L)
        latestTargetPositionMs = targetMs
        latestTargetUpdatedAt = TimeSource.Monotonic.markNow()
        val target = CMTimeMakeWithSeconds(targetMs / 1000.0, 600)
        val tolerance = CMTimeMakeWithSeconds(0.25, 600)
        player.pause()
        player.seekToTime(target, toleranceBefore = tolerance, toleranceAfter = tolerance) { _ -> }
    }

    private fun projectedTargetPositionMs(): Long {
        val base = latestTargetPositionMs
        val updatedAt = latestTargetUpdatedAt ?: return base
        if (!expectingProgress) return base
        val elapsedMs = updatedAt.elapsedNow().inWholeMilliseconds.coerceIn(0L, 1_500L)
        return base + (elapsedMs * latestPlaybackSpeed).toLong()
    }

    fun synchronize(
        positionMs: Long,
        playing: Boolean,
        playbackSpeed: Float,
        surfaceVisible: Boolean = true,
    ) {
        if (closed) return
        if (!surfaceVisible) {
            expectingProgress = false
            watchdog.reset()
            cancelPendingSeek()
            seekLifecycle.markUnsynchronized()
            player.pause()
            return
        }
        if (expectingProgress != playing) {
            expectingProgress = playing
            watchdog.reset()
        }
        val targetPositionMs = positionMs.coerceAtLeast(0L)
        val targetDeltaMs = targetPositionMs - latestTargetPositionMs
        val targetUpdateElapsedMs = latestTargetUpdatedAt?.elapsedNow()?.inWholeMilliseconds ?: 0L
        val expectedPlaybackAdvanceMs = if (expectingProgress) (targetUpdateElapsedMs * playbackSpeed).toLong() else 0L
        if (isMaterialMusicVideoTargetChange(targetDeltaMs, expectedPlaybackAdvanceMs, SEEK_USER_TARGET_CHANGE_TOLERANCE_MS)) {
            driftRetryPolicy.reset()
            driftRecoveryFailed = false
            userSeekPending = true
            seekLifecycle.markUnsynchronized()
        }
        latestTargetPositionMs = targetPositionMs
        latestTargetUpdatedAt = TimeSource.Monotonic.markNow()
        latestPlaybackSpeed = playbackSpeed
        applyPendingSeek()
        if (!playing) {
            if (player.rate != 0f) player.pause()
        } else {
            syncPlaybackRate()
        }
    }

    /**
     * Smoothly locks video lip-sync to the live audio clock via gentle micro-rate adjustment
     * for small drifts (55ms..240ms) without triggering jarring keyframe seeks.
     */
    private fun syncPlaybackRate() {
        if (closed || !expectingProgress || !foreground) return
        if (withAudio) {
            ensurePlaybackAudioSession()
            applyAudioRouting()
        }
        val itemReady = player.currentItem?.status == AVPlayerItemStatusReadyToPlay
        val baseRate = latestPlaybackSpeed.coerceAtLeast(0.25f)
        if (withAudio || !itemReady || seekLifecycle.seekInFlight) {
            if (player.rate != baseRate) player.rate = baseRate
            return
        }
        val currentSeconds = CMTimeGetSeconds(player.currentTime())
        if (!currentSeconds.isFinite()) {
            if (player.rate != baseRate) player.rate = baseRate
            return
        }
        val currentMs = (currentSeconds * 1000.0).toLong()
        val driftMs = projectedTargetPositionMs() - currentMs
        val desiredRate =
            when {
                driftMs > MICRO_DRIFT_START_MS && driftMs <= SEEK_DRIFT_TOLERANCE_MS -> baseRate * 1.05f
                driftMs < -MICRO_DRIFT_START_MS && driftMs >= -SEEK_DRIFT_TOLERANCE_MS -> baseRate * 0.95f
                abs(driftMs) <= MICRO_DRIFT_LOCK_MS -> baseRate
                else -> baseRate
            }
        if (abs(player.rate - desiredRate) > 0.005f) {
            player.rate = desiredRate
        }
    }

    fun setForeground(isForeground: Boolean) {
        if (closed || foreground == isForeground) return
        val wasForeground = foreground
        seekLifecycle.setForeground(isForeground)
        if (!isForeground) {
            expectingProgress = false
            watchdog.reset()
            cancelPendingSeek()
            userSeekPending = false
            seekCooldownStartedAt = null
            driftRetryPolicy.reset()
            driftRecoveryFailed = false
            player.pause()
            audioPlayer?.pause()
        } else if (!wasForeground && isForeground) {
            userSeekPending = false
            seekCooldownStartedAt = null
            driftRetryPolicy.reset()
            driftRecoveryFailed = false
            if (withAudio) {
                ensurePlaybackAudioSession()
                applyAudioRouting()
            }
        }
    }

    fun applyPendingSeek() {
        val itemReady = player.currentItem?.status == AVPlayerItemStatusReadyToPlay
        if (closed || !itemReady || !foreground) return
        if (expectingProgress && player.rate == 0f) {
            player.rate = latestPlaybackSpeed
        }
        if (seekLifecycle.seekInFlight) return
        val sinceLastSeekMs = seekCooldownStartedAt?.elapsedNow()?.inWholeMilliseconds
        if (sinceLastSeekMs != null && sinceLastSeekMs < SEEK_RETRY_COOLDOWN_MS && !userSeekPending) return
        val currentMs = (CMTimeGetSeconds(player.currentTime()) * 1000.0).toLong()
        val targetPositionMs = projectedTargetPositionMs()
        val driftToleranceMs = if (sinceLastSeekMs == null) SEEK_DRIFT_TOLERANCE_MS else SEEK_POST_SEEK_DRIFT_TOLERANCE_MS
        if (abs(currentMs - targetPositionMs) <= driftToleranceMs) {
            userSeekPending = false
            seekLifecycle.markSynchronized()
            syncPlaybackRate()
            return
        }
        if (!driftRetryPolicy.shouldRetry(userSeekPending)) {
            // HLS segments are keyframe-aligned; keep playing smoothly instead of tearing down video mode.
            userSeekPending = false
            seekLifecycle.markSynchronized()
            seekCooldownStartedAt = TimeSource.Monotonic.markNow()
            return
        }
        userSeekPending = false
        val currentSeekGeneration = seekLifecycle.beginSeek() ?: return
        // Add small seek-decode lead when playing so video lands flush with the moving audio playhead.
        val seekTargetMs =
            if (expectingProgress) {
                targetPositionMs + (SEEK_DECODE_LEAD_MS * latestPlaybackSpeed).toLong()
            } else {
                targetPositionMs
            }
        val target = CMTimeMakeWithSeconds(seekTargetMs / 1000.0, 600)
        val zero = CMTimeMakeWithSeconds(0.0, 600)
        val seekStartedAt = TimeSource.Monotonic.markNow()
        player.seekToTime(target, toleranceBefore = zero, toleranceAfter = zero) { finished ->
            if (!seekLifecycle.isCurrentSeek(currentSeekGeneration)) return@seekToTime
            val seekDurationMs = seekStartedAt.elapsedNow().inWholeMilliseconds
            val currentPositionMs = (CMTimeGetSeconds(player.currentTime()) * 1000.0).toLong()
            val stillAligned = abs(currentPositionMs - projectedTargetPositionMs()) <= SEEK_POST_SEEK_DRIFT_TOLERANCE_MS
            if (expectingProgress && player.rate == 0f) {
                player.rate = latestPlaybackSpeed
            }
            if (!seekLifecycle.completeSeek(currentSeekGeneration, finished, synchronized = true)) {
                driftRetryPolicy.recordSeek(seekDurationMs, succeeded = false)
                seekLifecycle.markSynchronized()
                if (foreground) {
                    if (userSeekPending) {
                        seekCooldownStartedAt = null
                        applyPendingSeek()
                    } else {
                        seekCooldownStartedAt = TimeSource.Monotonic.markNow()
                    }
                }
                return@seekToTime
            }
            driftRetryPolicy.recordSeek(seekDurationMs, succeeded = stillAligned)
            completedSeekGeneration++
            seekCooldownStartedAt = TimeSource.Monotonic.markNow()
            syncPlaybackRate()
            if (userSeekPending) {
                seekCooldownStartedAt = null
                applyPendingSeek()
            }
        }
    }

    fun hasFailed(): Boolean {
        if (failed) return true
        if (didReachEnd) return false
        val seconds = CMTimeGetSeconds(player.currentTime())
        if (seconds.isFinite()) {
            val positionMs = (seconds * 1000.0).toLong()
            val previousPositionMs = lastPositionMs
            if (ready && previousPositionMs != null &&
                positionMs - previousPositionMs in 1..MAX_NATURAL_PROGRESS_STEP_MS &&
                completedSeekGeneration == lastProgressSeekGeneration
            ) {
                renderedProgress++
            }
            lastPositionMs = positionMs
            lastProgressSeekGeneration = completedSeekGeneration
        }
        return watchdog.isStalled(
            watchdogClock.elapsedNow().inWholeMilliseconds,
            renderedProgress,
            expectingProgress && foreground && !standaloneSeekInFlight,
        )
    }

    fun detach(surfaceGeneration: Long) {
        if (closed || attachedSurfaceGeneration != surfaceGeneration) return
        attachedSurfaceGeneration = null
        seekLifecycle.setForeground(false)
        expectingProgress = false
        cancelPendingSeek()
        userSeekPending = false
        seekCooldownStartedAt = null
        watchdog.reset()
        player.pause()
        audioPlayer?.pause()
    }

    fun close() {
        if (closed) return
        attachedSurfaceGeneration = null
        seekLifecycle.setForeground(false)
        expectingProgress = false
        standaloneSeekGeneration++
        standaloneSeekInFlight = false
        scrubChaseInFlight = false
        scrubPendingTargetMs = null
        cancelPendingSeek()
        userSeekPending = false
        watchdog.reset()
        player.pause()
        audioPlayer?.pause()
        closed = true
        failureObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        failureObserver = null
        endObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        endObserver = null
        audioFailureObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        audioFailureObserver = null
        layer.player = null
        player.replaceCurrentItemWithPlayerItem(null)
        audioPlayer?.replaceCurrentItemWithPlayerItem(null)
        onClose?.invoke()
    }

    private companion object {
        const val MAX_NATURAL_PROGRESS_STEP_MS = 2_000L
        const val SEEK_DRIFT_TOLERANCE_MS = 240L
        const val SEEK_POST_SEEK_DRIFT_TOLERANCE_MS = 320L
        const val SEEK_USER_TARGET_CHANGE_TOLERANCE_MS = 600L
        const val SEEK_RETRY_COOLDOWN_MS = 1_200L
        const val SEEK_DECODE_LEAD_MS = 120L
        const val STANDALONE_AV_DRIFT_MS = 350.0
        const val STANDALONE_BUFFER_GRACE_MS = 80L
        const val MICRO_DRIFT_START_MS = 35L
        const val MICRO_DRIFT_LOCK_MS = 18L
        const val MAX_SLOW_SEEK_CORRECTIONS = 3
    }

    private fun cancelPendingSeek() {
        seekLifecycle.cancelSeek()
        player.currentItem?.cancelPendingSeeks()
        audioPlayer?.currentItem?.cancelPendingSeeks()
    }
}
