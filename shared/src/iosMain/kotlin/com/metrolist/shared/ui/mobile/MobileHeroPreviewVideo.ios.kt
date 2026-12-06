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
    endMs: Long?,
    onEnded: () -> Unit,
) {
    // The surface player ships muted (the session owns audio there); this preview is standalone,
    // so it asks for its own audio track (plus companion audioUrl when only split adaptive exists).
    val video =
        remember(stream) {
            IosMusicVideoSurfacePlayer(
                url = stream.url,
                headers = stream.headers,
                withAudio = true,
                audioUrl = stream.audioUrl,
            )
        }
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }
    val latestStartMs by rememberUpdatedState(startMs)
    val latestEndMs by rememberUpdatedState(endMs)
    val latestPlaying by rememberUpdatedState(playing)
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
    LaunchedEffect(video, foreground) {
        var appliedStartMs: Long? = null
        var readyReported = false
        while (isActive) {
            if (video.hasFailed() || video.driftRecoveryFailed) {
                latestOnFailed()
                break
            }
            val targetStartMs = latestStartMs.coerceAtLeast(0L)
            if (video.ready && appliedStartMs != targetStartMs) {
                appliedStartMs = targetStartMs
                video.startStandaloneAt(targetStartMs, latestPlaying && foreground)
            } else if (appliedStartMs != null) {
                val clipEndMs = latestEndMs
                val currentMs = video.currentPositionMs()
                val reachedTrimEnd =
                    clipEndMs != null &&
                        latestPlaying &&
                        foreground &&
                        !video.isStandaloneSeeking &&
                        currentMs != null &&
                        currentMs >= clipEndMs
                if (video.ended || reachedTrimEnd) {
                    video.setStandalonePlaying(false)
                    latestOnEnded()
                    break
                }
                video.setStandalonePlaying(latestPlaying && foreground)
            }
            if (video.ready && appliedStartMs != null && !video.isStandaloneSeeking && foreground && !readyReported) {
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
