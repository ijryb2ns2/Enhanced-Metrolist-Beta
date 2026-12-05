package com.metrolist.shared.ui.mobile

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
import com.metrolist.shared.playback.IosAnimatedCoverPlayer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import platform.AVFoundation.AVPlayerLayer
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
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun MobileAnimatedCoverVideo(
    url: String,
    headers: Map<String, String>,
    playing: Boolean,
    onError: (() -> Unit)?,
    onReadyChanged: ((Boolean) -> Unit)?,
    modifier: Modifier,
) {
    val cover = remember(url, headers) { IosAnimatedCoverPlayer(url, headers) }
    val currentPlaying by rememberUpdatedState(playing)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnReadyChanged by rememberUpdatedState(onReadyChanged)
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }

    DisposableEffect(cover) {
        val center = NSNotificationCenter.defaultCenter
        val activeObserver =
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
                foreground = true
                if (currentPlaying) cover.kickPlayback()
            }
        val inactiveObserver =
            center.addObserverForName(UIApplicationWillResignActiveNotification, null, NSOperationQueue.mainQueue) {
                cover.setPlaying(false)
                foreground = false
            }
        onDispose {
            center.removeObserver(activeObserver)
            center.removeObserver(inactiveObserver)
            cover.close()
            currentOnReadyChanged?.invoke(false)
        }
    }
    LaunchedEffect(cover, playing, foreground) {
        cover.setPlaying(playing && foreground)
    }
    LaunchedEffect(cover) {
        val started = TimeSource.Monotonic.markNow()
        var wasReady = false
        while (isActive) {
            val elapsedMs = started.elapsedNow().inWholeMilliseconds
            cover.ensurePlayingIfNeeded(elapsedMs)
            if (cover.hasFailed(elapsedMs)) {
                cover.close()
                currentOnReadyChanged?.invoke(false)
                currentOnError?.invoke()
                break
            }
            val ready = cover.ready
            if (ready != wasReady) {
                wasReady = ready
                currentOnReadyChanged?.invoke(ready)
            }
            delay(50)
        }
    }
    key(cover) {
        // Compose Multiplatform iOS punches a BlendMode.Clear hole across UIKitView's entire rect down
        // to the raw UIWindow (white in Light Mode). Keep the native host view 100% opaque with NO
        // maskView and alpha == 1.0; Compose draws the static cover fade-out and edge-feather backdrop
        // AFTER UIKitView so UIWindow never bleeds through.
        UIKitView(
            factory = {
                AnimatedCoverHostView(
                    cover.layer,
                    onAttached = {
                        if (currentPlaying && foreground) {
                            cover.setPlaying(true)
                        }
                    },
                )
            },
            update = { view -> view.ensureAttached() },
            modifier = modifier,
            properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
private class AnimatedCoverHostView(
    private val coverLayer: AVPlayerLayer,
    private val onAttached: () -> Unit,
) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    init {
        backgroundColor = UIColor.blackColor
        opaque = true
        alpha = 1.0
        clipsToBounds = true
        coverLayer.removeFromSuperlayer()
        layer.addSublayer(coverLayer)
    }

    fun ensureAttached() {
        if (coverLayer.superlayer != layer) {
            coverLayer.removeFromSuperlayer()
            layer.addSublayer(coverLayer)
        }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        coverLayer.frame = bounds
        CATransaction.commit()
    }

    override fun didMoveToWindow() {
        super.didMoveToWindow()
        if (window != null) {
            ensureAttached()
            onAttached()
        }
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        coverLayer.frame = bounds
        CATransaction.commit()
    }
}
