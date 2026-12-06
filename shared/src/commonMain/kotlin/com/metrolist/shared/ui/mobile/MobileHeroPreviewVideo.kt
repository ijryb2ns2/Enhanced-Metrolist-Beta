package com.metrolist.shared.ui.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.playback.PlaybackController

/**
 * A resolved video stream for the artist page preview. The preview runs in its own player, so the
 * listening session (song, queue, lyrics and progress) never moves while it plays.
 */
internal data class HeroPreviewStream(
    val url: String,
    val headers: Map<String, String>,
    val audioUrl: String? = null,
)

/** Resolves the best available stream for [song], or null when the platform has no video player. */
internal expect suspend fun resolveHeroPreviewStream(
    controller: PlaybackController,
    song: SongItem,
): HeroPreviewStream?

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
