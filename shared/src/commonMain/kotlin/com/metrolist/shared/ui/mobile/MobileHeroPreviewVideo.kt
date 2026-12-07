package com.metrolist.shared.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.playback.PlaybackController

/**
 * Root-level edge-to-edge overlay host provided by [MobileApp]. Rendering video previews and the
 * clip trim editor here places them above the tablet top navigation pill strip and the mini
 * player so native video surfaces extend cleanly to the top physical edge of the screen.
 */
internal class FullscreenOverlayHost {
    private val orderedKeys = mutableStateListOf<String>()
    private val entries = mutableStateMapOf<String, @Composable () -> Unit>()

    val isNotEmpty: Boolean
        get() = orderedKeys.isNotEmpty()

    fun register(
        overlayKey: String,
        content: @Composable () -> Unit,
    ) {
        entries[overlayKey] = content
        if (overlayKey !in orderedKeys) orderedKeys += overlayKey
    }

    fun unregister(overlayKey: String) {
        orderedKeys.remove(overlayKey)
        entries.remove(overlayKey)
    }

    @Composable
    fun Render() {
        orderedKeys.toList().forEach { overlayKey ->
            key(overlayKey) {
                entries[overlayKey]?.invoke()
            }
        }
    }
}

internal val LocalFullscreenOverlayHost = staticCompositionLocalOf<FullscreenOverlayHost?> { null }

/**
 * Hosts [content] in the root [FullscreenOverlayHost] when available, keeping the composable tree
 * alive across recompositions without re-mounting native video views.
 */
@Composable
internal fun FullscreenOverlayPortal(
    overlayKey: String,
    content: @Composable () -> Unit,
) {
    val host = LocalFullscreenOverlayHost.current
    if (host == null) {
        content()
        return
    }
    val latestContent by rememberUpdatedState(content)
    DisposableEffect(host, overlayKey) {
        host.register(overlayKey) { latestContent() }
        onDispose { host.unregister(overlayKey) }
    }
}

/**
 * A resolved video stream for the artist page preview. The preview runs in its own player, so the
 * listening session (song, queue, lyrics and progress) never moves while it plays.
 */
internal data class HeroPreviewStream(
    val url: String,
    val headers: Map<String, String>,
    val audioUrl: String? = null,
    val fallbacks: List<HeroPreviewStream> = emptyList(),
    val label: String = "",
) {
    fun primaryCandidate(): HeroPreviewStream = copy(fallbacks = emptyList())

    fun allCandidates(): List<HeroPreviewStream> {
        val seen = mutableSetOf<Pair<String, String?>>()
        val ordered = mutableListOf<HeroPreviewStream>()

        fun append(candidate: HeroPreviewStream) {
            if (candidate.url.isBlank()) return
            val key = candidate.url to candidate.audioUrl
            if (seen.add(key)) ordered += candidate.primaryCandidate()
        }

        append(this)
        fallbacks.forEach(::append)
        return ordered
    }
}

/**
 * A resolved standalone audio stream paired with a silent looping Canvas preview so the viewer
 * hears the matching track without altering or overlapping the main listening queue.
 */
internal data class HeroPreviewAudioStream(
    val url: String,
    val headers: Map<String, String>,
)

/** Resolves the best available stream for [song], or null when the platform has no video player. */
internal expect suspend fun resolveHeroPreviewStream(
    controller: PlaybackController,
    song: SongItem,
    forceRefresh: Boolean = false,
): HeroPreviewStream?

/**
 * Resolves an independently playable audio stream for [song] (used to supply sound for silent
 * Canvas loops), or null when unavailable or unsupported on the current platform.
 */
internal expect suspend fun resolveHeroPreviewAudioStream(
    controller: PlaybackController,
    song: SongItem,
): HeroPreviewAudioStream?

/**
 * Starts asset preparation and initial seek to [startMs] immediately after stream resolution,
 * before the fullscreen overlay mounts a video surface.
 */
internal expect fun prewarmHeroPreview(
    stream: HeroPreviewStream,
    startMs: Long,
)

/** Disposes any unconsumed prewarmed hero preview player (e.g. on cancellation or timeout). */
internal expect fun releasePrewarmedHeroPreview()

/**
 * Plays [stream] from [startMs] (stopping at [endMs] when set) in a self-contained player with its
 * own audio. [playing] pauses the clip (the fade-out holds the last frame), [onReadyChanged]
 * reports when the first actual decoded video frame is ready to present, [onEnded] fires when the
 * trimmed range or media finishes naturally, and [audioEnabled] gates audio unmuting until reveal.
 */
@Composable
internal expect fun MobileHeroPreviewVideo(
    stream: HeroPreviewStream,
    startMs: Long,
    playing: Boolean,
    modifier: Modifier,
    onReadyChanged: (Boolean) -> Unit,
    onFailed: () -> Unit,
    endMs: Long? = null,
    onEnded: () -> Unit = {},
    audioEnabled: Boolean = true,
    allowSurfaceMount: Boolean = true,
)

/**
 * Plays a standalone companion audio stream (e.g. behind a silent looping Canvas) from [startMs],
 * looping automatically once it reaches [endMs] or natural EOF.
 */
@Composable
internal expect fun MobileHeroPreviewAudio(
    stream: HeroPreviewAudioStream,
    startMs: Long,
    playing: Boolean,
    audioEnabled: Boolean,
    endMs: Long? = null,
    loop: Boolean = true,
    onReadyChanged: (Boolean) -> Unit = {},
    onFailed: () -> Unit = {},
)

/**
 * Interactive video preview surface for the fullscreen clip trim editor: supports live frame-by-frame
 * chase-seek scrubbing while [scrubbing] is true, discrete seek commands via [seekRequestToken],
 * dynamic [fillContainer] aspect switching, and smooth range looping between [loopStartMs] and
 * [loopEndMs] when [loopWithinRange] is enabled.
 */
@Composable
internal expect fun MobileHeroTrimVideo(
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
)
