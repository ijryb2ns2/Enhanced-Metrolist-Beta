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
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.settings.HeroPick
import com.metrolist.shared.settings.HeroPickKind
import com.metrolist.shared.ui.playback.PlaybackController
import com.metrolist.shared.youtube.playback.PlaybackResource
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Short-TTL UI-thread cache for resolved artist hero Canvas matches and MV streams. */
internal object HeroPreviewSessionCache {
    private const val CAPACITY = 32
    private val canvasTtl = 10.minutes
    private val streamTtl = 5.minutes

    internal data class CanvasHit(
        val url: String,
        val song: SongItem,
    )

    private class Entry<T>(
        val value: T,
        val storedAt: TimeMark = TimeSource.Monotonic.markNow(),
    )

    private val canvases = LinkedHashMap<String, Entry<CanvasHit?>>()
    private val mvStreams = LinkedHashMap<String, Entry<HeroPreviewStream>>()

    fun canvasKey(
        artistId: String,
        pickSongId: String?,
    ): String = if (pickSongId.isNullOrBlank()) artistId else "$artistId:$pickSongId"

    /** Returns `null` on cache miss, or a wrapped `Pair(true, hit)` (where `hit == null` caches a miss). */
    fun getCanvas(key: String): Pair<Boolean, CanvasHit?>? {
        val entry = canvases.remove(key) ?: return null
        if (entry.storedAt.elapsedNow() >= canvasTtl) return null
        canvases[key] = entry
        return true to entry.value
    }

    fun putCanvas(
        key: String,
        hit: CanvasHit?,
    ) {
        canvases.remove(key)
        canvases[key] = Entry(hit)
        if (canvases.size > CAPACITY) canvases.remove(canvases.keys.first())
    }

    fun getMvStream(songId: String): HeroPreviewStream? {
        val entry = mvStreams.remove(songId) ?: return null
        if (entry.storedAt.elapsedNow() >= streamTtl) return null
        mvStreams[songId] = entry
        return entry.value
    }

    fun putMvStream(
        songId: String,
        stream: HeroPreviewStream,
    ) {
        mvStreams.remove(songId)
        mvStreams[songId] = Entry(stream)
        if (mvStreams.size > CAPACITY) mvStreams.remove(mvStreams.keys.first())
    }

    fun invalidateMvStream(songId: String) {
        mvStreams.remove(songId)
    }

    fun clearForTests() {
        canvases.clear()
        mvStreams.clear()
    }
}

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
    val audioResource: PlaybackResource? = null,
) {
    fun primaryCandidate(): HeroPreviewStream = copy(fallbacks = emptyList())

    fun candidateKey(): Pair<String, String?> = url to (audioUrl ?: audioResource?.url)

    fun allCandidates(): List<HeroPreviewStream> {
        val seen = mutableSetOf<Pair<String, String?>>()
        val ordered = mutableListOf<HeroPreviewStream>()

        fun append(candidate: HeroPreviewStream) {
            if (candidate.url.isBlank()) return
            if (seen.add(candidate.candidateKey())) ordered += candidate.primaryCandidate()
        }

        append(this)
        fallbacks.forEach(::append)
        return ordered
    }

    fun withoutFailedCandidates(failedKeys: Set<Pair<String, String?>>): HeroPreviewStream? {
        val fresh = allCandidates().filterNot { it.candidateKey() in failedKeys }
        return fresh.firstOrNull()?.copy(fallbacks = fresh.drop(1))
    }
}

/**
 * A resolved standalone audio stream paired with a silent looping Canvas preview so the viewer
 * hears the matching track without altering or overlapping the main listening queue. Supports an
 * ordered fallback ladder and an optional [PlaybackResource] for capture-backed iOS streams
 * (bounded-range AAC, SABR, or Opus-to-MP4 remux).
 */
internal data class HeroPreviewAudioStream(
    val url: String,
    val headers: Map<String, String>,
    val fallbacks: List<HeroPreviewAudioStream> = emptyList(),
    val label: String = "",
    val resource: PlaybackResource? = null,
) {
    fun primaryCandidate(): HeroPreviewAudioStream = copy(fallbacks = emptyList())

    fun candidateKey(): String {
        val res = resource
        if (res != null && res.isSabr) {
            return "sabr:${res.videoId}:${res.profileId}:${res.itag}:${res.url}"
        }
        return url.ifBlank { res?.url.orEmpty() }
    }

    fun allCandidates(): List<HeroPreviewAudioStream> {
        val seen = mutableSetOf<String>()
        val ordered = mutableListOf<HeroPreviewAudioStream>()

        fun append(candidate: HeroPreviewAudioStream) {
            val key = candidate.candidateKey()
            if (key.isBlank()) return
            if (seen.add(key)) ordered += candidate.primaryCandidate()
        }

        append(this)
        fallbacks.forEach(::append)
        return ordered
    }

    fun withoutFailedCandidates(failedKeys: Set<String>): HeroPreviewAudioStream? {
        val fresh = allCandidates().filterNot { it.candidateKey() in failedKeys }
        return fresh.firstOrNull()?.copy(fallbacks = fresh.drop(1))
    }
}

/**
 * Clamps a standalone hero preview seek offset safely inside [durationMs] so Shorts, trailers, or
 * tracks missing YouTube metadata duration never seek past EOF and stall or end immediately.
 */
internal fun clampHeroPreviewSeekMs(
    targetMs: Long,
    durationMs: Long?,
    tailHeadroomMs: Long = 1_500L,
): Long {
    val safeTarget = targetMs.coerceAtLeast(0L)
    if (durationMs == null || durationMs <= 0L) return safeTarget
    val maxSeek = (durationMs - tailHeadroomMs.coerceAtLeast(0L)).coerceAtLeast(0L)
    if (safeTarget <= maxSeek) return safeTarget
    return (durationMs * 35L / 100L).coerceIn(0L, maxSeek)
}

/**
 * Selects which songs to probe for Canvas artwork when opening an artist page: explicit MV picks
 * skip Canvas probing completely, explicit track picks only probe that chosen track, and automatic
 * mode probes up to 6 tracks (studio tracks before music videos).
 */
internal fun heroPreviewCanvasProbeSongs(
    songs: List<SongItem>,
    pick: HeroPick?,
    maxAutoProbes: Int = 6,
): List<SongItem> {
    if (pick?.kind == HeroPickKind.MV) return emptyList()
    if (pick != null) {
        return listOfNotNull(songs.firstOrNull { it.id == pick.songId })
    }
    return songs.sortedBy { it.isVideoSong }.take(maxAutoProbes.coerceAtLeast(0))
}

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
    forceRefresh: Boolean = false,
): HeroPreviewAudioStream?

/**
 * Starts asset preparation and initial seek to [startMs] immediately after stream resolution,
 * before the fullscreen overlay mounts a video surface.
 */
internal expect fun prewarmHeroPreview(
    stream: HeroPreviewStream,
    startMs: Long,
)

/**
 * Suspends briefly while the prewarmed hero preview finishes header load and initial seek so the
 * fullscreen video overlay can appear right as frames are ready. Returns true if surface-ready.
 */
internal expect suspend fun awaitPrewarmedHeroPreviewReady(timeoutMs: Long): Boolean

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
