package com.metrolist.shared.playback

import com.metrolist.shared.api.artwork.CanvasPlaybackWatchdog
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVPlayerLooper
import platform.AVFoundation.AVPlayerLooperStatusFailed
import platform.AVFoundation.AVPlayerTimeControlStatusPlaying
import platform.AVFoundation.AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
import platform.AVFoundation.AVQueuePlayer
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.automaticallyWaitsToMinimizeStalling
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.preferredForwardBufferDuration
import platform.AVFoundation.rate
import platform.AVFoundation.status
import platform.AVFoundation.timeControlStatus
import platform.CoreMedia.CMTimeGetSeconds
import platform.Foundation.NSURL

@OptIn(ExperimentalForeignApi::class)
internal class IosAnimatedCoverPlayer(
    private val sourceUrl: String,
    headers: Map<String, String>,
) {
    internal val player = AVQueuePlayer()
    val layer = AVPlayerLayer.playerLayerWithPlayer(player)
    private var looper: AVPlayerLooper? = null
    private val watchdog = CanvasPlaybackWatchdog()
    private var expectingFrames = false
    private var closed = false
    private var isUsingLocalCache = false
    private var lastPosition: Double? = null
    private var frameProgress = 0L
    private var lastProgressMs = 0L
    private var lastKickMs = 0L

    init {
        player.muted = true
        // Wait for enough initial buffer instead of starving AVPlayerLooper on remote HLS and freezing on frame 0/1.
        player.automaticallyWaitsToMinimizeStalling = true
        layer.videoGravity = AVLayerVideoGravityResizeAspectFill

        val localPath = IosNowPlayingAnimatedArtworkCache.cachedLocalFilePathForUrl(sourceUrl)
        if (localPath != null) {
            isUsingLocalCache = true
            attachSource(NSURL.fileURLWithPath(localPath), headers = emptyMap(), isLocal = true)
        } else {
            isUsingLocalCache = false
            attachSource(NSURL.URLWithString(sourceUrl), headers = headers, isLocal = false)
            // Warm the local SSD cache in the background so fullscreen and subsequent views start instantly.
            IosNowPlayingAnimatedArtworkCache.prefetchForUrl(sourceUrl)
        }
    }

    private fun attachSource(
        nativeUrl: NSURL?,
        headers: Map<String, String>,
        isLocal: Boolean,
    ) {
        looper?.disableLooping()
        player.removeAllItems()
        looper =
            nativeUrl?.let { targetUrl ->
                val asset =
                    AVURLAsset(
                        uRL = targetUrl,
                        options =
                            if (!isLocal && headers.isNotEmpty()) {
                                mapOf("AVURLAssetHTTPHeaderFieldsKey" to headers)
                            } else {
                                null
                            },
                    )
                val templateItem =
                    AVPlayerItem(asset = asset).apply {
                        // Give remote HLS/MP4 animated covers enough buffer headroom to step up
                        // quickly to their top resolution variant instead of stalling on a low rung.
                        preferredForwardBufferDuration = if (isLocal) 0.5 else 2.5
                    }
                AVPlayerLooper.playerLooperWithPlayer(player, templateItem)
            }
    }

    fun setPlaying(playing: Boolean) {
        if (closed) return
        if (expectingFrames == playing) {
            if (playing) kickPlayback()
            return
        }
        expectingFrames = playing
        watchdog.reset()
        lastProgressMs = 0L
        lastKickMs = 0L
        if (playing) player.play() else player.pause()
    }

    fun kickPlayback() {
        if (closed || !expectingFrames) return
        val status = player.timeControlStatus
        if (status != AVPlayerTimeControlStatusPlaying &&
            status != AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
        ) {
            player.play()
        } else if (player.rate == 0f && status == AVPlayerTimeControlStatusPlaying) {
            player.play()
        }
    }

    fun ensurePlayingIfNeeded(nowMs: Long) {
        if (closed || !expectingFrames) return

        // If the Lock Screen / background cache finished downloading while remote HLS is still buffering,
        // hot-swap to the local SSD MP4 for immediate playback.
        if (!isUsingLocalCache && !ready && nowMs >= 750L) {
            val localPath = IosNowPlayingAnimatedArtworkCache.cachedLocalFilePathForUrl(sourceUrl)
            if (localPath != null) {
                isUsingLocalCache = true
                lastPosition = null
                lastProgressMs = nowMs
                lastKickMs = nowMs
                watchdog.reset()
                attachSource(NSURL.fileURLWithPath(localPath), headers = emptyMap(), isLocal = true)
                player.play()
                return
            }
        }

        val status = player.timeControlStatus
        val isPausedBySystem =
            status != AVPlayerTimeControlStatusPlaying &&
                status != AVPlayerTimeControlStatusWaitingToPlayAtSpecifiedRate
        if (isPausedBySystem && nowMs - lastKickMs >= 300L) {
            lastKickMs = nowMs
            player.play()
            return
        }

        // Recover from silent stalls where AVPlayerLooper stops advancing frames after a sheet/foreground transition.
        if (ready && lastProgressMs > 0L && nowMs - lastProgressMs >= 1_600L && nowMs - lastKickMs >= 1_200L) {
            lastKickMs = nowMs
            player.play()
        }
    }

    val ready: Boolean get() = !closed && layer.readyForDisplay

    fun hasFailed(nowMs: Long): Boolean {
        if (closed) return false
        if (looper == null || looper?.status == AVPlayerLooperStatusFailed ||
            player.currentItem?.status == AVPlayerItemStatusFailed
        ) {
            return true
        }
        val position = CMTimeGetSeconds(player.currentTime())
        // AVPlayerLayer supplies no frame callback; count playback progress only after its first displayed frame.
        if (ready && position.isFinite() && position != lastPosition) {
            frameProgress++
            lastPosition = position
            lastProgressMs = nowMs
        }
        return watchdog.isStalled(nowMs, frameProgress, expectingFrames)
    }

    fun close() {
        if (closed) return
        closed = true
        expectingFrames = false
        player.pause()
        looper?.disableLooping()
        looper = null
        layer.player = null
        player.removeAllItems()
    }
}
