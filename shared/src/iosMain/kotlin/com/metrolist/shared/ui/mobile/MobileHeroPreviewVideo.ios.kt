package com.metrolist.shared.ui.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.IosMusicVideoSurfacePlayer
import com.metrolist.shared.playback.IosPlaybackController
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.utils.Logger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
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
import platform.AVFoundation.play
import platform.AVFoundation.preferredForwardBufferDuration
import platform.AVFoundation.rate
import platform.AVFoundation.replaceCurrentItemWithPlayerItem
import platform.AVFoundation.seekToTime
import platform.AVFoundation.status
import platform.AVFoundation.volume
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMakeWithSeconds
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIView
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val HERO_PREVIEW_TAG = "HeroPreviewVideo"
private const val HERO_PREVIEW_PREPARE_TIMEOUT_MS = 8_500L
private const val HERO_TRIM_FIRST_FRAME_TIMEOUT_MS = 10_000L

private data class PrewarmedHeroPreview(
    val stream: HeroPreviewStream,
    val startMs: Long,
    val player: IosMusicVideoSurfacePlayer,
)

private var prewarmedHeroPreview: PrewarmedHeroPreview? = null

internal actual suspend fun resolveHeroPreviewStream(
    controller: PlaybackController,
    song: SongItem,
    forceRefresh: Boolean,
): HeroPreviewStream? = (controller as? IosPlaybackController)?.resolveHeroPreviewStream(song, forceRefresh = forceRefresh)

internal actual suspend fun resolveHeroPreviewAudioStream(
    controller: PlaybackController,
    song: SongItem,
): HeroPreviewAudioStream? = (controller as? IosPlaybackController)?.resolveHeroPreviewAudioStream(song)

internal actual fun prewarmHeroPreview(
    stream: HeroPreviewStream,
    startMs: Long,
) {
    val primary = stream.primaryCandidate()
    val targetMs = startMs.coerceAtLeast(0L)
    val existing = prewarmedHeroPreview
    if (existing != null && existing.stream == primary) {
        existing.player.prepareStandaloneAt(targetMs)
        return
    }
    releasePrewarmedHeroPreview()
    val player =
        IosMusicVideoSurfacePlayer(
            url = primary.url,
            headers = primary.headers,
            withAudio = true,
            audioUrl = primary.audioUrl,
            startMuted = true,
        )
    player.setForeground(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    player.setFillContainer(true)
    player.prepareStandaloneAt(targetMs)
    prewarmedHeroPreview = PrewarmedHeroPreview(stream = primary, startMs = targetMs, player = player)
}

internal actual fun releasePrewarmedHeroPreview() {
    val existing = prewarmedHeroPreview ?: return
    prewarmedHeroPreview = null
    existing.player.close()
}

private fun acquireHeroPreviewPlayer(
    stream: HeroPreviewStream,
    audioEnabled: Boolean,
): IosMusicVideoSurfacePlayer {
    val primary = stream.primaryCandidate()
    val existing = prewarmedHeroPreview
    if (existing != null && existing.stream == primary) {
        prewarmedHeroPreview = null
        existing.player.setStandaloneAudioEnabled(audioEnabled)
        return existing.player
    }
    releasePrewarmedHeroPreview()
    return IosMusicVideoSurfacePlayer(
        url = primary.url,
        headers = primary.headers,
        withAudio = true,
        audioUrl = primary.audioUrl,
        startMuted = !audioEnabled,
    )
}

@OptIn(ExperimentalForeignApi::class)
private class HeroVideoHostView(
    private val videoLayer: AVPlayerLayer,
) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        // Keep the native host view 100% opaque black (per Compose iOS BlendMode.Clear rules)
        // so Light Mode UIWindow never bleeds behind Compose overlays.
        opaque = true
        alpha = 1.0
        backgroundColor = UIColor.blackColor
        clipsToBounds = true
        ensureAttached()
    }

    fun ensureAttached() {
        if (videoLayer.superlayer != layer) {
            videoLayer.removeFromSuperlayer()
            layer.addSublayer(videoLayer)
        }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        videoLayer.frame = bounds
        CATransaction.commit()
    }

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        if (window != null) ensureAttached()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        videoLayer.frame = bounds
        CATransaction.commit()
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun MobileHeroPreviewVideo(
    stream: HeroPreviewStream,
    startMs: Long,
    playing: Boolean,
    modifier: Modifier,
    onReadyChanged: (Boolean) -> Unit,
    onFailed: () -> Unit,
    endMs: Long?,
    onEnded: () -> Unit,
    audioEnabled: Boolean,
    allowSurfaceMount: Boolean,
) {
    val candidates = remember(stream) { stream.allCandidates() }
    var candidateIndex by remember(stream) { mutableIntStateOf(0) }
    val activeCandidate = candidates.getOrElse(candidateIndex) { candidates.last() }
    // Adopt any player already prewarmed right after resolveHeroPreviewStream hit, avoiding a
    // second asset fetch/seek cycle while staying muted until the caller reveals frame 1.
    val video =
        remember(activeCandidate) {
            acquireHeroPreviewPlayer(stream = activeCandidate, audioEnabled = audioEnabled)
        }
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }
    var surfaceReady by remember(video) { mutableStateOf(false) }
    var playbackStarted by remember(video) { mutableStateOf(false) }
    val latestEndMs by rememberUpdatedState(endMs)
    val latestPlaying by rememberUpdatedState(playing)
    val latestAllowSurfaceMount by rememberUpdatedState(allowSurfaceMount)
    val latestOnReady by rememberUpdatedState(onReadyChanged)
    val latestOnFailed by rememberUpdatedState(onFailed)
    val latestOnEnded by rememberUpdatedState(onEnded)
    DisposableEffect(video) {
        video.setForeground(foreground)
        val center = NSNotificationCenter.defaultCenter
        val activeObserver =
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
                video.setForeground(true)
                foreground = true
            }
        val inactiveObserver =
            center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
                video.setForeground(false)
                foreground = false
            }
        onDispose {
            center.removeObserver(activeObserver)
            center.removeObserver(inactiveObserver)
            video.close()
        }
    }
    LaunchedEffect(video) { video.setFillContainer(true) }
    LaunchedEffect(video, audioEnabled) { video.setStandaloneAudioEnabled(audioEnabled) }
    LaunchedEffect(video, startMs) {
        val targetStartMs = startMs.coerceAtLeast(0L)
        val startedAt = TimeSource.Monotonic.markNow()
        surfaceReady = false
        playbackStarted = false
        latestOnReady(false)
        video.prepareStandaloneAt(targetStartMs)
        var readyReported = false
        while (isActive) {
            val prepareTimedOut =
                !video.prepared && startedAt.elapsedNow().inWholeMilliseconds >= HERO_PREVIEW_PREPARE_TIMEOUT_MS
            if (video.hasFailed() || video.driftRecoveryFailed || prepareTimedOut) {
                val reason = if (prepareTimedOut) "prepareTimeout" else video.failureSummary()
                Logger.w(
                    HERO_PREVIEW_TAG,
                    "Hero preview candidate ${candidateIndex + 1}/${candidates.size} (${activeCandidate.label}) failed: $reason",
                )
                if (candidateIndex + 1 < candidates.size) {
                    candidateIndex++
                } else {
                    latestOnFailed()
                }
                break
            }
            video.pollStandalonePreparation()
            if (!surfaceReady && video.standaloneSurfaceReady) {
                surfaceReady = true
            }
            val surfaceMounted = surfaceReady && latestAllowSurfaceMount
            if (surfaceMounted) {
                val shouldPlay = latestPlaying && foreground
                if (!playbackStarted) {
                    playbackStarted = true
                    video.setStandalonePlaying(shouldPlay)
                } else {
                    val clipEndMs = latestEndMs
                    val currentMs = video.currentPositionMs()
                    val reachedTrimEnd =
                        clipEndMs != null &&
                            shouldPlay &&
                            !video.isStandaloneSeeking &&
                            currentMs != null &&
                            currentMs >= clipEndMs
                    if (video.ended || reachedTrimEnd) {
                        video.setStandalonePlaying(false)
                        latestOnEnded()
                        break
                    }
                    video.setStandalonePlaying(shouldPlay)
                }
                if (!readyReported && foreground && video.firstFrameReady) {
                    readyReported = true
                    latestOnReady(true)
                }
            }
            delay(50)
        }
    }
    Box(modifier) {
        // Hold off mounting UIKitView until prepare + seek buffer are ready AND the Compose cover
        // above it is fully opaque.
        if (surfaceReady && allowSurfaceMount) {
            key(video) {
                UIKitView(
                    factory = { HeroVideoHostView(video.layer) },
                    update = { view -> view.ensureAttached() },
                    modifier = Modifier.fillMaxSize(),
                    properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
                )
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class IosStandaloneAudioPlayer(
    url: String,
    headers: Map<String, String>,
    private val startMs: Long,
    private val loop: Boolean,
) {
    private val player = AVPlayer()
    private var failureObserver: Any? = null
    private var endObserver: Any? = null
    private var closed = false
    private var didFail = false
    private var didReachEnd = false
    private var seekInFlight = false
    private var initialSeekCompleted = false
    private var seekGeneration = 0L
    private var audioEnabled = false
    private var foreground = true
    private var expectingPlay = false

    init {
        player.automaticallyWaitsToMinimizeStalling = true
        player.muted = true
        player.volume = 0f
        val nativeUrl =
            if (url.startsWith("/")) {
                NSURL.fileURLWithPath(url)
            } else {
                NSURL.URLWithString(url)
            }
        val isLocal = url.startsWith("/") || url.startsWith("file://", ignoreCase = true)
        val headerOptions: Map<Any?, *>? =
            if (!isLocal && headers.isNotEmpty()) {
                mapOf<Any?, Any>("AVURLAssetHTTPHeaderFieldsKey" to headers)
            } else {
                null
            }
        if (nativeUrl != null) {
            val asset = AVURLAsset(uRL = nativeUrl, options = headerOptions)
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
            endObserver =
                NSNotificationCenter.defaultCenter.addObserverForName(
                    AVPlayerItemDidPlayToEndTimeNotification,
                    item,
                    NSOperationQueue.mainQueue,
                ) {
                    if (loop && !closed) {
                        seekTo(startMs, resumeAfter = expectingPlay)
                    } else {
                        didReachEnd = true
                    }
                }
        } else {
            didFail = true
        }
    }

    val failed: Boolean
        get() = closed || didFail || player.currentItem == null || player.currentItem?.status == AVPlayerItemStatusFailed

    val prepared: Boolean
        get() = !closed && player.currentItem?.status == AVPlayerItemStatusReadyToPlay

    val ready: Boolean
        get() = prepared && initialSeekCompleted && !seekInFlight

    fun setForeground(active: Boolean) {
        foreground = active
        syncPlayback()
    }

    fun setAudioEnabled(enabled: Boolean) {
        if (audioEnabled == enabled) return
        audioEnabled = enabled
        applyVolume()
        syncPlayback()
    }

    fun setPlaying(playing: Boolean) {
        expectingPlay = playing
        syncPlayback()
    }

    fun poll(endMs: Long?) {
        if (closed || failed) return
        if (!prepared) return
        if (!initialSeekCompleted && !seekInFlight) {
            seekTo(startMs, resumeAfter = expectingPlay)
            return
        }
        if (endMs != null && expectingPlay && !seekInFlight && initialSeekCompleted) {
            val seconds = CMTimeGetSeconds(player.currentTime())
            if (seconds.isFinite() && (seconds * 1000.0).toLong() >= endMs) {
                if (loop) {
                    seekTo(startMs, resumeAfter = true)
                } else {
                    didReachEnd = true
                    player.pause()
                }
                return
            }
        }
        syncPlayback()
    }

    private fun seekTo(
        positionMs: Long,
        resumeAfter: Boolean,
    ) {
        if (closed) return
        val targetMs = positionMs.coerceAtLeast(0L)
        val gen = ++seekGeneration
        didReachEnd = false
        expectingPlay = resumeAfter
        player.pause()
        player.currentItem?.cancelPendingSeeks()
        if (targetMs == 0L) {
            val currentSec = CMTimeGetSeconds(player.currentTime())
            if (currentSec.isFinite() && currentSec <= 0.05) {
                seekInFlight = false
                initialSeekCompleted = true
                syncPlayback()
                return
            }
        }
        seekInFlight = true
        val target = CMTimeMakeWithSeconds(targetMs / 1000.0, 600)
        val tolerance = CMTimeMakeWithSeconds(0.15, 600)
        player.seekToTime(target, toleranceBefore = tolerance, toleranceAfter = tolerance) { _ ->
            if (!closed && gen == seekGeneration) {
                seekInFlight = false
                initialSeekCompleted = true
                syncPlayback()
            }
        }
    }

    private fun applyVolume() {
        player.muted = !audioEnabled
        player.volume = if (audioEnabled) 1f else 0f
    }

    private fun ensureAudioSession() {
        if (!audioEnabled || closed) return
        runCatching {
            val session = AVAudioSession.sharedInstance()
            if (session.category != AVAudioSessionCategoryPlayback) {
                session.setCategory(AVAudioSessionCategoryPlayback, error = null)
            }
            session.setActive(true, error = null)
        }
    }

    private fun syncPlayback() {
        if (closed) return
        if (!expectingPlay || !foreground || !audioEnabled || didReachEnd || !initialSeekCompleted || seekInFlight) {
            if (player.rate != 0f) player.pause()
            return
        }
        ensureAudioSession()
        applyVolume()
        if (player.rate == 0f) player.play()
    }

    fun close() {
        if (closed) return
        closed = true
        seekGeneration++
        seekInFlight = false
        expectingPlay = false
        player.pause()
        player.currentItem?.cancelPendingSeeks()
        failureObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        failureObserver = null
        endObserver?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
        endObserver = null
        player.replaceCurrentItemWithPlayerItem(null)
    }
}

@Composable
internal actual fun MobileHeroPreviewAudio(
    stream: HeroPreviewAudioStream,
    startMs: Long,
    playing: Boolean,
    audioEnabled: Boolean,
    endMs: Long?,
    loop: Boolean,
    onReadyChanged: (Boolean) -> Unit,
    onFailed: () -> Unit,
) {
    val audio =
        remember(stream, startMs, loop) {
            IosStandaloneAudioPlayer(
                url = stream.url,
                headers = stream.headers,
                startMs = startMs.coerceAtLeast(0L),
                loop = loop,
            )
        }
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }
    val latestEndMs by rememberUpdatedState(endMs)
    val latestOnReady by rememberUpdatedState(onReadyChanged)
    val latestOnFailed by rememberUpdatedState(onFailed)

    DisposableEffect(audio) {
        audio.setForeground(foreground)
        val center = NSNotificationCenter.defaultCenter
        val activeObserver =
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
                foreground = true
                audio.setForeground(true)
            }
        val inactiveObserver =
            center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
                foreground = false
                audio.setForeground(false)
            }
        onDispose {
            center.removeObserver(activeObserver)
            center.removeObserver(inactiveObserver)
            audio.close()
        }
    }
    LaunchedEffect(audio, audioEnabled) { audio.setAudioEnabled(audioEnabled) }
    LaunchedEffect(audio, playing) { audio.setPlaying(playing) }
    LaunchedEffect(audio) {
        var wasReady = false
        while (isActive) {
            if (audio.failed) {
                latestOnReady(false)
                latestOnFailed()
                break
            }
            audio.poll(latestEndMs)
            val nowReady = audio.ready
            if (nowReady != wasReady) {
                wasReady = nowReady
                latestOnReady(nowReady)
            }
            delay(60)
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun MobileHeroTrimVideo(
    stream: HeroPreviewStream,
    scrubPositionMs: Long,
    scrubbing: Boolean,
    seekRequestToken: Long,
    seekRequestMs: Long,
    loopStartMs: Long,
    loopEndMs: Long,
    loopWithinRange: Boolean,
    playing: Boolean,
    audioEnabled: Boolean,
    fillContainer: Boolean,
    modifier: Modifier,
    onPositionChanged: (Long) -> Unit,
    onDurationResolved: (Long) -> Unit,
    onReadyChanged: (Boolean) -> Unit,
    onBufferingChanged: (Boolean) -> Unit,
    onFailed: () -> Unit,
) {
    val candidates = remember(stream) { stream.allCandidates() }
    var candidateIndex by remember(stream) { mutableIntStateOf(0) }
    val activeCandidate = candidates.getOrElse(candidateIndex) { candidates.last() }
    val video =
        remember(activeCandidate) {
            IosMusicVideoSurfacePlayer(
                url = activeCandidate.url,
                headers = activeCandidate.headers,
                withAudio = true,
                audioUrl = activeCandidate.audioUrl,
                startMuted = !audioEnabled,
            )
        }
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }
    var wasScrubbing by remember(video) { mutableStateOf(false) }
    var lastHandledSeekToken by remember(video) { mutableStateOf(0L) }
    var initialSeekIssued by remember(video) { mutableStateOf(false) }
    val latestScrubPos by rememberUpdatedState(scrubPositionMs)
    val latestScrubbing by rememberUpdatedState(scrubbing)
    val latestLoopStart by rememberUpdatedState(loopStartMs)
    val latestLoopEnd by rememberUpdatedState(loopEndMs)
    val latestLoopWithin by rememberUpdatedState(loopWithinRange)
    val latestPlaying by rememberUpdatedState(playing)
    val latestOnPosition by rememberUpdatedState(onPositionChanged)
    val latestOnDuration by rememberUpdatedState(onDurationResolved)
    val latestOnReady by rememberUpdatedState(onReadyChanged)
    val latestOnBuffering by rememberUpdatedState(onBufferingChanged)
    val latestOnFailed by rememberUpdatedState(onFailed)

    DisposableEffect(video) {
        video.setForeground(foreground)
        val center = NSNotificationCenter.defaultCenter
        val activeObserver =
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
                foreground = true
                video.setForeground(true)
            }
        val inactiveObserver =
            center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
                foreground = false
                video.setForeground(false)
            }
        onDispose {
            center.removeObserver(activeObserver)
            center.removeObserver(inactiveObserver)
            video.close()
        }
    }

    LaunchedEffect(video, fillContainer) { video.setFillContainer(fillContainer) }
    LaunchedEffect(video, audioEnabled) { video.setStandaloneAudioEnabled(audioEnabled) }

    // Continuous QA1820 chase-seek while the user drags start/end handles, the clip window, or the playhead.
    LaunchedEffect(video, scrubbing, scrubPositionMs) {
        if (scrubbing) {
            wasScrubbing = true
            video.scrubStandaloneTo(scrubPositionMs)
        } else if (wasScrubbing) {
            wasScrubbing = false
            video.finishStandaloneScrub(scrubPositionMs, playing = latestPlaying && foreground)
        }
    }

    // Discrete taps on the timeline ruler, replay button, or default-chorus reset.
    LaunchedEffect(video, seekRequestToken) {
        if (seekRequestToken == 0L || seekRequestToken == lastHandledSeekToken) return@LaunchedEffect
        lastHandledSeekToken = seekRequestToken
        if (!latestScrubbing) {
            if (video.prepared) {
                video.startStandaloneAt(seekRequestMs, playing = latestPlaying && foreground)
            } else {
                video.prepareStandaloneAt(seekRequestMs)
            }
        }
    }

    LaunchedEffect(video) {
        val startedAt = TimeSource.Monotonic.markNow()
        var preparedAt: TimeMark? = null
        var readyReported = false
        var reportedDurationMs: Long? = null
        var lastBuffering = true
        latestOnReady(false)
        latestOnBuffering(true)
        while (isActive) {
            val prepareTimedOut =
                !video.prepared && startedAt.elapsedNow().inWholeMilliseconds >= HERO_PREVIEW_PREPARE_TIMEOUT_MS
            val firstFrameTimedOut =
                !readyReported &&
                    foreground &&
                    preparedAt != null &&
                    !latestScrubbing &&
                    preparedAt.elapsedNow().inWholeMilliseconds >= HERO_TRIM_FIRST_FRAME_TIMEOUT_MS
            if (video.failed || video.driftRecoveryFailed || prepareTimedOut || firstFrameTimedOut) {
                val reason =
                    when {
                        prepareTimedOut -> "prepareTimeout"
                        firstFrameTimedOut -> "firstFrameTimeout"
                        else -> video.failureSummary()
                    }
                Logger.w(
                    HERO_PREVIEW_TAG,
                    "Trim preview candidate ${candidateIndex + 1}/${candidates.size} (${activeCandidate.label}) failed: $reason",
                )
                if (candidateIndex + 1 < candidates.size) {
                    candidateIndex++
                } else {
                    latestOnBuffering(false)
                    latestOnFailed()
                }
                break
            }
            if (video.prepared) {
                if (preparedAt == null) preparedAt = TimeSource.Monotonic.markNow()
                val resolvedDur = video.durationMs()
                if (resolvedDur != null && resolvedDur != reportedDurationMs) {
                    reportedDurationMs = resolvedDur
                    latestOnDuration(resolvedDur)
                }
                if (!initialSeekIssued) {
                    initialSeekIssued = true
                    video.startStandaloneAt(
                        positionMs = latestScrubPos,
                        playing = !latestScrubbing && latestPlaying && foreground,
                    )
                } else if (!latestScrubbing) {
                    val shouldPlay = latestPlaying && foreground
                    if (!video.isStandaloneSeeking) {
                        val posMs = video.currentPositionMs()
                        if (posMs != null) {
                            val clipStart = latestLoopStart.coerceAtLeast(0L)
                            val clipEnd = latestLoopEnd.coerceAtLeast(clipStart + 500L)
                            val hitLoopEnd = shouldPlay && latestLoopWithin && posMs >= clipEnd
                            val hitNaturalEnd = shouldPlay && video.ended
                            if (hitLoopEnd || hitNaturalEnd) {
                                val target = if (latestLoopWithin) clipStart else 0L
                                latestOnPosition(target)
                                video.startStandaloneAt(target, playing = true)
                            } else {
                                if (shouldPlay) latestOnPosition(posMs)
                                video.setStandalonePlaying(shouldPlay)
                            }
                        } else {
                            video.setStandalonePlaying(shouldPlay)
                        }
                    } else {
                        video.setStandalonePlaying(shouldPlay)
                    }
                }
            }
            if (!readyReported && foreground && initialSeekIssued && video.firstFrameReady) {
                readyReported = true
                latestOnReady(true)
            }
            val nowBuffering = !video.prepared || (!latestScrubbing && video.isBuffering)
            if (nowBuffering != lastBuffering) {
                lastBuffering = nowBuffering
                latestOnBuffering(nowBuffering)
            }
            delay(33)
        }
    }

    Box(modifier) {
        key(video) {
            UIKitView(
                factory = { HeroVideoHostView(video.layer) },
                update = { view -> view.ensureAttached() },
                modifier = Modifier.fillMaxSize(),
                properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
            )
        }
    }
}
