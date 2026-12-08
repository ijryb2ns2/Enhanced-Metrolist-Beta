package com.metrolist.shared.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.metrolist.shared.playback.LocalPlayerSession
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.viewmodels.PlayerViewModel.PlayerUiState
import com.metrolist.shared.viewmodels.PlayerViewModel.QueueItemUiModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal val LocalPlayerArtworkPrefetchUrls = compositionLocalOf { emptyList<String>() }

internal fun PlayerUiState.adjacentArtworkUrls(): List<String> = listOfNotNull(nextArtworkUrl(), previousArtworkUrl()).distinct()

private fun PlayerUiState.nextQueueIndex(): Int? {
    if (currentQueueIndex !in 0 until playbackQueueSize) return null
    // A continuation loads before repeat-all wrapping.
    if (currentQueueIndex == playbackQueueSize - 1 && hasQueueContinuation) return null
    val nextIndex = if (currentQueueIndex == playbackQueueSize - 1 && repeatMode == 2) 0 else currentQueueIndex + 1
    return nextIndex.takeIf { it != currentQueueIndex && it in queueItems.indices }
}

private fun PlayerUiState.previousQueueIndex(): Int? {
    if (currentQueueIndex !in 0 until playbackQueueSize) return null
    val previousIndex = if (currentQueueIndex == 0 && repeatMode == 2) playbackQueueSize - 1 else currentQueueIndex - 1
    return previousIndex.takeIf { it != currentQueueIndex && it in queueItems.indices }
}

// The first track stays swipeable without repeat because previous() restarts it once playback passes the restart point.
internal fun PlayerUiState.hasPreviousTrack(): Boolean = currentQueueIndex in 0 until playbackQueueSize

// Preview URLs are best-effort; URL deduplication for prefetching lives in artworkPrefetchRequests.
internal fun PlayerUiState.nextArtworkUrl(): String? = nextQueueIndex()?.let { queueItems[it].thumbnail?.takeIf(String::isNotBlank) }

// The metadata hand-off needs the very same "next track" the artwork overlay glides in.
internal fun PlayerUiState.autoMixNextMetadata(): QueueItemUiModel? = nextQueueIndex()?.let { queueItems.getOrNull(it) }

internal fun PlayerUiState.previousArtworkUrl(): String? =
    previousQueueIndex()?.let { queueItems[it].thumbnail?.takeIf(String::isNotBlank) }

// AutoMix: as the crossfade window opens, glide the next album cover over the current one so the
// artwork hands off before the audio does. The overlay is prefetched by PrefetchPlayerArtwork already.
@Composable
internal fun AutoMixNextArtworkOverlay(
    uiState: PlayerUiState,
    modifier: Modifier = Modifier,
) {
    val session = LocalPlayerSession.current
    val previewActiveFlow =
        remember(session) {
            session?.autoMixPreviewProgress?.map { it != null }?.distinctUntilChanged()
        }
    val isPreviewing by previewActiveFlow?.collectAsState(initial = session?.autoMixPreviewProgress?.value != null)
        ?: remember { mutableStateOf(false) }
    val transitioning = !isPreviewing && session?.isAutoMixTransitioning?.collectAsState()?.value == true
    val nextUrl = uiState.nextArtworkUrl()
    var target by remember { mutableStateOf<String?>(null) }
    var painted by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(transitioning, nextUrl) {
        if (transitioning && !nextUrl.isNullOrBlank()) {
            target = nextUrl
        } else if (!transitioning) {
            target = null
        }
    }
    // The real swap lands the same image the overlay was showing: drop the overlay seamlessly.
    LaunchedEffect(uiState.currentSong?.id) { target = null }
    LaunchedEffect(target) { if (target != null) painted = target }
    val overlayAlpha by
        animateFloatAsState(
            targetValue = if (target != null) 1f else 0f,
            animationSpec = tween(durationMillis = 1_600),
            label = "autoMixNextArtwork",
        )
    val url = painted
    if (url != null && overlayAlpha > 0.004f) {
        AsyncImage(
            url = url,
            contentDescription = null,
            modifier = modifier.graphicsLayer { alpha = overlayAlpha },
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
        )
    }
}

internal fun artworkPrefetchRequests(
    request: ImageRequest,
    size: IntSize,
    urls: List<String>,
): List<ImageRequest> {
    if (size.width <= 0 || size.height <= 0) return emptyList()
    return urls.filter { it.isNotBlank() && it != request.data }.distinct().map { url ->
        request
            .newBuilder()
            .data(url)
            .size(size.width, size.height)
            .build()
    }
}

@Composable
internal fun PrefetchPlayerArtwork(
    request: ImageRequest,
    size: IntSize,
    urls: List<String> = LocalPlayerArtworkPrefetchUrls.current,
) {
    if (urls.isEmpty()) return
    val context = LocalPlatformContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(request, size, urls, context, active) {
        if (active) {
            val loader = SingletonImageLoader.get(context)
            artworkPrefetchRequests(request, size, urls).forEach { prefetch ->
                launch { loader.execute(prefetch) }
            }
        }
    }
}
