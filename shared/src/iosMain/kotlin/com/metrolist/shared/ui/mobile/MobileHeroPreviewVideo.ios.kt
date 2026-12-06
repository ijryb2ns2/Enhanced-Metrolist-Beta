package com.metrolist.shared.ui.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIView

private data class PrewarmedHeroPreview(
    val stream: HeroPreviewStream,
    val startMs: Long,
    val player: IosMusicVideoSurfacePlayer,
)

private var prewarmedHeroPreview: PrewarmedHeroPreview? = null

internal actual suspend fun resolveHeroPreviewStream(
    controller: PlaybackController,
    song: SongItem,
): HeroPreviewStream? = (controller as? IosPlaybackController)?.resolveHeroPreviewStream(song)

internal actual fun prewarmHeroPreview(
    stream: HeroPreviewStream,
    startMs: Long,
) {
    val targetMs = startMs.coerceAtLeast(0L)
    val existing = prewarmedHeroPreview
    if (existing != null && existing.stream == stream) {
        existing.player.prepareStandaloneAt(targetMs)
        return
    }
    releasePrewarmedHeroPreview()
    val player =
        IosMusicVideoSurfacePlayer(
            url = stream.url,
            headers = stream.headers,
            withAudio = true,
            audioUrl = stream.audioUrl,
            startMuted = true,
        )
    player.setForeground(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    player.setFillContainer(true)
    player.prepareStandaloneAt(targetMs)
    prewarmedHeroPreview = PrewarmedHeroPreview(stream = stream, startMs = targetMs, player = player)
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
    val existing = prewarmedHeroPreview
    if (existing != null && existing.stream == stream) {
        prewarmedHeroPreview = null
        existing.player.setStandaloneAudioEnabled(audioEnabled)
        return existing.player
    }
    releasePrewarmedHeroPreview()
    return IosMusicVideoSurfacePlayer(
        url = stream.url,
        headers = stream.headers,
        withAudio = true,
        audioUrl = stream.audioUrl,
        startMuted = !audioEnabled,
    )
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
    // Adopt any player already prewarmed right after resolveHeroPreviewStream hit, avoiding a
    // second asset fetch/seek cycle while staying muted until the caller reveals frame 1.
    val video =
        remember(stream) {
            acquireHeroPreviewPlayer(stream = stream, audioEnabled = audioEnabled)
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
        surfaceReady = false
        playbackStarted = false
        latestOnReady(false)
        video.prepareStandaloneAt(targetStartMs)
        var readyReported = false
        while (isActive) {
            if (video.hasFailed() || video.driftRecoveryFailed) {
                latestOnFailed()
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
        // above it is fully opaque. Once mounted, keep the host view opaque black (per Compose iOS
        // BlendMode.Clear rules) so Light Mode UIWindow never bleeds behind the cover layer.
        if (surfaceReady && allowSurfaceMount) {
            key(video) {
                UIKitView(
                    factory = {
                        object : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
                            init {
                                opaque = true
                                alpha = 1.0
                                backgroundColor = UIColor.blackColor
                                clipsToBounds = true
                                video.layer.removeFromSuperlayer()
                                layer.addSublayer(video.layer)
                            }

                            override fun didMoveToWindow() {
                                super.didMoveToWindow()
                                if (window != null) {
                                    if (video.layer.superlayer != layer) {
                                        video.layer.removeFromSuperlayer()
                                        layer.addSublayer(video.layer)
                                    }
                                    CATransaction.begin()
                                    CATransaction.setDisableActions(true)
                                    video.layer.frame = bounds
                                    CATransaction.commit()
                                }
                            }

                            override fun layoutSubviews() {
                                super.layoutSubviews()
                                CATransaction.begin()
                                CATransaction.setDisableActions(true)
                                video.layer.frame = bounds
                                CATransaction.commit()
                            }
                        }
                    },
                    update = { view ->
                        if (video.layer.superlayer != view.layer) {
                            video.layer.removeFromSuperlayer()
                            view.layer.addSublayer(video.layer)
                        }
                        CATransaction.begin()
                        CATransaction.setDisableActions(true)
                        video.layer.frame = view.bounds
                        CATransaction.commit()
                    },
                    modifier = Modifier.fillMaxSize(),
                    properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
                )
            }
        }
    }
}
