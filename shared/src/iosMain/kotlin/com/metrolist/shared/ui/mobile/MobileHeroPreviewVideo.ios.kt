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
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal actual suspend fun resolveHeroPreviewStream(
    controller: PlaybackController,
    song: SongItem,
): HeroPreviewStream? = (controller as? IosPlaybackController)?.resolveHeroPreviewStream(song)

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun MobileHeroPreviewVideo(
    stream: HeroPreviewStream,
    startMs: Long,
    playing: Boolean,
    modifier: Modifier,
    onReadyChanged: (Boolean) -> Unit,
    onFailed: () -> Unit,
) {
    // The surface player ships muted (the session owns audio there); this preview is standalone,
    // so it asks for its own audio track.
    val video = remember(stream) { IosMusicVideoSurfacePlayer(stream.url, stream.headers, withAudio = true) }
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }
    val latestPlaying by rememberUpdatedState(playing)
    val latestOnReady by rememberUpdatedState(onReadyChanged)
    val latestOnFailed by rememberUpdatedState(onFailed)
    // No attach(): the surface player only allows prewarmAt() while no surface is attached, and
    // this preview pre-positions the clip at the chorus before the first frame.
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
    LaunchedEffect(video, foreground) {
        var targetMs = startMs
        var prewarmed = false
        var readyReported = false
        var lastTick: TimeMark? = null
        while (isActive) {
            if (video.hasFailed() || video.driftRecoveryFailed) {
                latestOnFailed()
                break
            }
            if (video.ready && !prewarmed) {
                prewarmed = true
                video.prewarmAt(startMs)
                targetMs = startMs
            }
            if (prewarmed) {
                val now = TimeSource.Monotonic.markNow()
                if (latestPlaying && foreground && video.ready) {
                    lastTick?.let { mark -> targetMs += mark.elapsedNow().inWholeMilliseconds }
                }
                lastTick = now
                video.synchronize(targetMs, latestPlaying && foreground, 1f, true)
            }
            if (video.ready && foreground && !readyReported) {
                readyReported = true
                latestOnReady(true)
            }
            delay(80)
        }
    }
    Box(modifier) {
        key(video) {
            UIKitView(
                factory = {
                    object : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
                        init {
                            backgroundColor = UIColor.blackColor
                            clipsToBounds = true
                            video.layer.removeFromSuperlayer()
                            layer.addSublayer(video.layer)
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
