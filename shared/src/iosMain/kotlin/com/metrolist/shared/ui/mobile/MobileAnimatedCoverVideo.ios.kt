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
import com.metrolist.shared.ui.player.AnimatedCoverEdgeMask
import com.metrolist.shared.ui.player.AnimatedCoverMaskOrientation
import com.metrolist.shared.ui.player.LocalAnimatedCoverAlpha
import com.metrolist.shared.ui.player.LocalAnimatedCoverEdgeMask
import com.metrolist.shared.ui.player.interpolateAnimatedCoverMaskAlpha
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import platform.AVFoundation.AVPlayerLayer
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageView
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
    val currentOnError by rememberUpdatedState(onError)
    val currentOnReadyChanged by rememberUpdatedState(onReadyChanged)
    val edgeMask = LocalAnimatedCoverEdgeMask.current
    val nativeAlpha = LocalAnimatedCoverAlpha.current
    var isReady by remember(cover) { mutableStateOf(false) }
    var foreground by remember {
        mutableStateOf(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)
    }

    DisposableEffect(cover) {
        val center = NSNotificationCenter.defaultCenter
        val activeObserver =
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue) {
                foreground = true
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
            isReady = false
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
            if (cover.hasFailed(started.elapsedNow().inWholeMilliseconds)) {
                cover.close()
                isReady = false
                currentOnReadyChanged?.invoke(false)
                currentOnError?.invoke()
                break
            }
            val ready = cover.ready
            if (ready != wasReady) {
                wasReady = ready
                isReady = ready
                currentOnReadyChanged?.invoke(ready)
            }
            delay(50)
        }
    }
    key(cover) {
        UIKitView(
            factory = {
                AnimatedCoverHostView(cover.layer).apply {
                    applyEdgeMask(edgeMask)
                    alpha = (if (isReady) nativeAlpha else 0f).coerceIn(0f, 1f).toDouble()
                }
            },
            update = { view ->
                view.ensureAttached()
                view.applyEdgeMask(edgeMask)
                view.alpha = (if (isReady) nativeAlpha else 0f).coerceIn(0f, 1f).toDouble()
            },
            modifier = modifier,
            properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
private class AnimatedCoverHostView(
    private val coverLayer: AVPlayerLayer,
) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val maskImageView = UIImageView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0))
    private var appliedMask: AnimatedCoverEdgeMask? = null

    init {
        backgroundColor = UIColor.clearColor
        opaque = false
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
        if (maskView === maskImageView) {
            maskImageView.setFrame(bounds)
        }
        CATransaction.commit()
    }

    fun applyEdgeMask(mask: AnimatedCoverEdgeMask?) {
        if (mask == appliedMask) return
        appliedMask = mask
        if (mask == null || mask.stops.isEmpty()) {
            maskView = null
            maskImageView.image = null
            return
        }
        maskImageView.image = buildAnimatedCoverMaskImage(mask)
        maskImageView.setFrame(bounds)
        maskView = maskImageView
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        coverLayer.frame = bounds
        if (maskView === maskImageView) {
            maskImageView.setFrame(bounds)
        }
        CATransaction.commit()
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun buildAnimatedCoverMaskImage(mask: AnimatedCoverEdgeMask): UIImage {
    val steps = 256
    val horizontal = mask.orientation == AnimatedCoverMaskOrientation.HORIZONTAL
    val width = if (horizontal) steps.toDouble() else 1.0
    val height = if (horizontal) 1.0 else steps.toDouble()
    val format =
        UIGraphicsImageRendererFormat().apply {
            scale = 1.0
            opaque = false
        }
    val renderer = UIGraphicsImageRenderer(CGSizeMake(width, height), format)
    return renderer.imageWithActions { ctx ->
        for (i in 0 until steps) {
            val t = i.toFloat() / (steps - 1).toFloat()
            val alpha = interpolateAnimatedCoverMaskAlpha(mask.stops, t).toDouble()
            if (alpha > 0.001) {
                UIColor.blackColor.colorWithAlphaComponent(alpha).setFill()
                val rect =
                    if (horizontal) {
                        CGRectMake(i.toDouble(), 0.0, 1.0, 1.0)
                    } else {
                        CGRectMake(0.0, i.toDouble(), 1.0, 1.0)
                    }
                ctx?.fillRect(rect)
            }
        }
    }
}
