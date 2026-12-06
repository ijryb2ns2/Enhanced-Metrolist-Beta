package com.metrolist.shared.playback

import com.metrolist.shared.api.artwork.CanvasPlaybackWatchdog
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemFailedToPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerItemStatusReadyToPlay
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.automaticallyWaitsToMinimizeStalling
import platform.AVFoundation.cancelPendingSeeks
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.preferredForwardBufferDuration
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.status
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import kotlin.math.abs
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
internal class IosMusicVideoSurfacePlayer(
    url: String,
    headers: Map<String, String>,
    withAudio: Boolean = false,
) {
    private val player = AVPlayer()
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
    private val watchdog = CanvasPlaybackWatchdog()
    private val watchdogClock = TimeSource.Monotonic.markNow()
    private var failureObserver: Any? = null
    private var didFail = false

    init {
        // The artist page preview is a standalone audition: it owns its audio track.
        player.muted = !withAudio
        player.automaticallyWaitsToMinimizeStalling = false
        setFillContainer(false)
        val nativeUrl = NSURL.URLWithString(url)
        if (nativeUrl != null) {
            val asset =
                AVURLAsset(
                    uRL = nativeUrl,
                    options = headers.takeIf { it.isNotEmpty() }?.let { mapOf("AVURLAssetHTTPHeaderFieldsKey" to it) },
                )
            val item = AVPlayerItem(asset = asset)
            item.preferredForwardBufferDuration = 3.0
            player.replaceCurrentItemWithPlayerItem(item)
            failureObserver =
                NSNotificationCenter.defaultCenter.addObserverForName(
                    AVPlayerItemFailedToPlayToEndTimeNotification,
                    item,
                    NSOperationQueue.mainQueue,
                ) {
                    didFail = true
                }
        }
    }

    val failed: Boolean
        get() = closed || didFail || player.currentItem == null || player.currentItem?.status == AVPlayerItemStatusFailed

    val ready: Boolean
        get() = !closed && (layer.readyForDisplay || player.currentItem?.status == AVPlayerItemStatusReadyToPlay)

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
        val itemReady = player.currentItem?.status == AVPlayerItemStatusReadyToPlay
        val baseRate = latestPlaybackSpeed.coerceAtLeast(0.25f)
        if (!itemReady || seekLifecycle.seekInFlight) {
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
        } else if (!wasForeground && isForeground) {
            userSeekPending = false
            seekCooldownStartedAt = null
            driftRetryPolicy.reset()
            driftRecoveryFailed = false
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
        return watchdog.isStalled(watchdogClock.elapsedNow().inWholeMilliseconds, renderedProgress, expectingProgress && foreground)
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
    }

    fun close() {
        if (closed) return
        attachedSurfaceGeneration = null
        seekLifecycle.setForeground(false)
        expectingProgress = false
        cancelPendingSeek()
        userSeekPending = false
        watchdog.reset()
        player.pause()
        closed = true
        failureObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        failureObserver = null
        layer.player = null
        player.replaceCurrentItemWithPlayerItem(null)
    }

    private companion object {
        const val MAX_NATURAL_PROGRESS_STEP_MS = 2_000L
        const val SEEK_DRIFT_TOLERANCE_MS = 240L
        const val SEEK_POST_SEEK_DRIFT_TOLERANCE_MS = 320L
        const val SEEK_USER_TARGET_CHANGE_TOLERANCE_MS = 600L
        const val SEEK_RETRY_COOLDOWN_MS = 1_200L
        const val SEEK_DECODE_LEAD_MS = 120L
        const val MICRO_DRIFT_START_MS = 35L
        const val MICRO_DRIFT_LOCK_MS = 18L
        const val MAX_SLOW_SEEK_CORRECTIONS = 3
    }

    private fun cancelPendingSeek() {
        seekLifecycle.cancelSeek()
        player.currentItem?.cancelPendingSeeks()
    }
}
