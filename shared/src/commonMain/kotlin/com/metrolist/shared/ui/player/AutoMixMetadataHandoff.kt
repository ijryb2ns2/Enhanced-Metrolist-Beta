package com.metrolist.shared.ui.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.metrolist.shared.playback.LocalPlayerSession
import com.metrolist.shared.ui.components.autoMixNextMetadata
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// AutoMix metadata hand-off. The artwork overlay already glides the next cover in over the current
// one; the title/artist pair cross-fades on the same 1.6s curve so both leave together. The
// incoming pair is latched while it fades, exactly like the artwork overlay latches its URL, so the
// moment the real swap lands the fading-out layer still shows the track that just became current
// instead of the one after it.
internal class AutoMixMetadataHandoff(
    val outgoingAlpha: Float,
    val incomingAlpha: Float,
    val incomingTitle: String?,
    val incomingArtists: String?,
    val incomingSongId: String? = null,
    val incomingThumbnail: String? = null,
) {
    val hasIncoming: Boolean get() = incomingTitle != null && incomingAlpha > 0.004f
}

@Composable
internal fun rememberAutoMixMetadataHandoff(uiState: PlayerViewModel.PlayerUiState): AutoMixMetadataHandoff {
    val session = LocalPlayerSession.current
    val previewActiveFlow =
        remember(session) {
            session?.autoMixPreviewProgress?.map { it != null }?.distinctUntilChanged()
        }
    val isPreviewing by previewActiveFlow?.collectAsState(initial = session?.autoMixPreviewProgress?.value != null)
        ?: remember { mutableStateOf(false) }
    val transitioning = !isPreviewing && session?.isAutoMixTransitioning?.collectAsState()?.value == true
    val next = uiState.autoMixNextMetadata()
    var target by remember { mutableStateOf<PlayerViewModel.QueueItemUiModel?>(null) }
    var shown by remember { mutableStateOf<PlayerViewModel.QueueItemUiModel?>(null) }
    LaunchedEffect(transitioning, next?.id) {
        if (transitioning && next != null) {
            target = next
        } else if (!transitioning) {
            target = null
        }
    }
    // The real swap landed: stop driving the fade, the outgoing layer now is the new track.
    LaunchedEffect(uiState.currentSong?.id) { target = null }
    LaunchedEffect(target) { if (target != null) shown = target }
    val fade by
        animateFloatAsState(
            targetValue = if (target != null) 1f else 0f,
            animationSpec = tween(durationMillis = 1_600),
            label = "autoMixMetadataHandoff",
        )
    // Auditioning must never leak the incoming song into the normal player, even for one frame.
    val visibleFade = if (isPreviewing) 0f else fade
    val item = if (visibleFade > 0.004f) shown else null
    return AutoMixMetadataHandoff(
        outgoingAlpha = 1f - visibleFade,
        incomingAlpha = visibleFade,
        incomingTitle = item?.title,
        incomingArtists = item?.artists,
        incomingSongId = item?.id,
        incomingThumbnail = item?.thumbnail?.takeIf(String::isNotBlank),
    )
}
