package com.metrolist.shared.ui.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.ui.playback.PlaybackController

// Desktop and Android have no standalone music-video player: the artist preview simply skips the
// MV highlight there (the Spotify Canvas branch still works wherever animated covers render).
internal actual suspend fun resolveHeroPreviewStream(
    controller: PlaybackController,
    song: SongItem,
    forceRefresh: Boolean,
): HeroPreviewStream? = null

internal actual suspend fun resolveHeroPreviewAudioStream(
    controller: PlaybackController,
    song: SongItem,
    forceRefresh: Boolean,
): HeroPreviewAudioStream? = null

internal actual suspend fun prewarmRaceHeroPreview(
    controller: PlaybackController,
    candidates: List<HeroPreviewStream>,
    startMs: Long,
    timeoutMs: Long,
    accurateSeek: Boolean,
    maxConcurrent: Int,
    failedKeys: MutableSet<Pair<String, String?>>,
): HeroPreviewStream? = null

internal actual fun prewarmHeroPreview(
    stream: HeroPreviewStream,
    startMs: Long,
) = Unit

internal actual suspend fun awaitPrewarmedHeroPreviewReady(timeoutMs: Long): Boolean = false

internal actual fun releasePrewarmedHeroPreview() = Unit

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
    Box(modifier)
}

@Composable
internal actual fun MobileHeroPreviewAudio(
    stream: HeroPreviewAudioStream,
    startMs: Long,
    playing: Boolean,
    audioEnabled: Boolean,
    endMs: Long?,
    loop: Boolean,
    onReadyChanged: (Boolean) -> Unit,
    onFailed: () -> Unit,
) = Unit

@Composable
internal actual fun MobileHeroTrimVideo(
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
) {
    Box(modifier)
}
