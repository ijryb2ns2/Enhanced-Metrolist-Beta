/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_like
import com.metrolist.shared.generated.resources.album_art
import com.metrolist.shared.generated.resources.ambient_glow
import com.metrolist.shared.generated.resources.auto_load_more
import com.metrolist.shared.generated.resources.automix
import com.metrolist.shared.generated.resources.automix_enable_in_settings_message
import com.metrolist.shared.generated.resources.cast
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.lyrics
import com.metrolist.shared.generated.resources.lyrics_not_found
import com.metrolist.shared.generated.resources.lyrics_show_translations
import com.metrolist.shared.generated.resources.lyrics_stage_style
import com.metrolist.shared.generated.resources.mixing
import com.metrolist.shared.generated.resources.more
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.ok
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.player_quality_lossless
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.repeat_mode_all
import com.metrolist.shared.generated.resources.repeat_mode_off
import com.metrolist.shared.generated.resources.repeat_mode_one
import com.metrolist.shared.generated.resources.retry
import com.metrolist.shared.generated.resources.settings
import com.metrolist.shared.generated.resources.shuffle
import com.metrolist.shared.generated.resources.skip_back_15
import com.metrolist.shared.generated.resources.skip_forward_15
import com.metrolist.shared.generated.resources.switch_to_audio
import com.metrolist.shared.generated.resources.switch_to_video
import com.metrolist.shared.generated.resources.unlike
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.playback.LocalPlayerSession
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.AlertDialog
import com.metrolist.shared.ui.components.AutoMixNextArtworkOverlay
import com.metrolist.shared.ui.components.BlurredArtworkBackground
import com.metrolist.shared.ui.components.CrossfadeArtwork
import com.metrolist.shared.ui.components.FloatingVocalControlPill
import com.metrolist.shared.ui.components.PlayerPrimaryControls
import com.metrolist.shared.ui.components.artworkBackdropRequest
import com.metrolist.shared.ui.components.autoMixNextMetadata
import com.metrolist.shared.ui.components.lyrics.LYRICS_FORCED_SCROLL_MS
import com.metrolist.shared.ui.components.lyrics.LyPlusScrollEasing
import com.metrolist.shared.ui.components.lyrics.LyricsItemFlip
import com.metrolist.shared.ui.components.lyrics.LyricsScrollShifter
import com.metrolist.shared.ui.components.lyrics.LyricsScrollStagger
import com.metrolist.shared.ui.components.lyrics.LyricsThreeDotsIndicator
import com.metrolist.shared.ui.components.lyrics.SPRING_ZETA_DEFAULT
import com.metrolist.shared.ui.components.lyrics.SPRING_ZETA_TIGHT_GAP
import com.metrolist.shared.ui.components.lyrics.mergeBackgroundLyricsEntries
import com.metrolist.shared.ui.components.lyrics.rememberCaptionLyricsPositionState
import com.metrolist.shared.ui.components.lyrics.resolveDynamicSpringZeta
import com.metrolist.shared.ui.components.lyrics.words.LyricsAnimationStyle
import com.metrolist.shared.ui.components.lyrics.words.WordLevelLyrics
import com.metrolist.shared.ui.components.lyrics.words.isJoiningScript
import com.metrolist.shared.ui.components.lyrics.words.isRtlText
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.utils.LocalAppDeviceType
import com.metrolist.shared.ui.utils.fadingEdge
import com.metrolist.shared.ui.utils.isAppleMobile
import com.metrolist.shared.ui.utils.supportsNativeBlur
import com.metrolist.shared.utils.formatDuration
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

private const val STAGE_PAUSED_POSITION_POLL_MS = 250L
private const val STAGE_POSITION_PUBLISH_INTERVAL_MS = 16L
private const val STAGE_BACKWARD_JUMP_THRESHOLD_MS = 80L
private const val STAGE_SEEK_BACKWARD_SNAP_MS = 500L
private const val STAGE_SEEK_FORWARD_SNAP_MS = 2_000L
private const val STAGE_INTRO_DOTS_MIN_MS = 1_500L
private const val STAGE_INTERLUDE_DOTS_MIN_MS = 4_000L
private const val STAGE_MANUAL_SCROLL_RESUME_MS = 3_500L
private const val STAGE_SCROLL_LOOK_AHEAD_MS = 260L
private const val STAGE_HIGHLIGHT_LOOK_AHEAD_MS = 100L
private const val STAGE_STAGGER_DELAY_RATIO = 0.075f
private const val STAGE_GAP_SPRING_WINDOW_MS = 2_500L
private const val STAGE_UNLIT_WORD_ALPHA = 0.36f
private const val STAGE_BLUR_QUANTIZE_STEP_PX = 0.75f
private const val STAGE_BLUR_MIN_VISIBLE_PX = 0.35f

internal fun quantizeLyricsBlurPx(
    rawPx: Float,
    stepPx: Float = STAGE_BLUR_QUANTIZE_STEP_PX,
    minVisiblePx: Float = STAGE_BLUR_MIN_VISIBLE_PX,
): Float {
    if (!rawPx.isFinite() || rawPx < minVisiblePx) return 0f
    val safeStep = stepPx.coerceAtLeast(0.1f)
    return (rawPx / safeStep).roundToInt() * safeStep
}

private class LyricsBlurEffectCache {
    private var lastRadiusPx = 0f
    private var cached: RenderEffect? = null

    fun resolve(rawPx: Float): RenderEffect? {
        val quantized = quantizeLyricsBlurPx(rawPx)
        if (quantized <= 0f) {
            lastRadiusPx = 0f
            cached = null
            return null
        }
        if (quantized != lastRadiusPx || cached == null) {
            lastRadiusPx = quantized
            cached = BlurEffect(quantized, quantized, TileMode.Decal)
        }
        return cached
    }
}

private class StageScrollCaptureFlag {
    var active: Boolean = false
}

internal fun shouldPublishStagePosition(
    publishedMs: Long,
    liveMs: Long,
): Boolean {
    if (liveMs == 0L && publishedMs > 0L) return true
    if (liveMs < publishedMs - STAGE_BACKWARD_JUMP_THRESHOLD_MS) return true
    return liveMs - publishedMs >= STAGE_POSITION_PUBLISH_INTERVAL_MS
}

internal fun isStagePositionSeekJump(
    previousMs: Long,
    currentMs: Long,
): Boolean {
    if (currentMs == 0L && previousMs > 0L) return true
    return previousMs - currentMs > STAGE_SEEK_BACKWARD_SNAP_MS ||
        currentMs - previousMs > STAGE_SEEK_FORWARD_SNAP_MS
}

internal fun shouldShowStageLyricsLoading(
    isLoading: Boolean,
    isPlaybackLoading: Boolean,
    isReconnecting: Boolean,
    isBuffering: Boolean,
    hasLyrics: Boolean,
): Boolean = isLoading || (!hasLyrics && (isPlaybackLoading || isReconnecting || isBuffering))

/**
 * Full-screen lyric stage: the current line fills the screen as a stack of large words that
 * light up one by one, with a small cover and auto-hiding controls.
 */
@Composable
internal fun LyricsStageScreen(
    viewModel: PlayerViewModel,
    lyrics: List<LyricsEntry>,
    timingOffsetMs: Int,
    isLoading: Boolean,
    isPlaying: Boolean,
    duration: Long,
    songId: String?,
    isLive: Boolean,
    isCasting: Boolean,
    isBuffering: Boolean,
    canControlPlayback: Boolean,
    accentColor: Color,
    playPauseFocusRequester: FocusRequester,
    onClose: () -> Unit,
    onHideLyrics: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    isReconnecting: Boolean = false,
    onToggleVideo: (() -> Unit)? = null,
    videoModeActive: Boolean = false,
    onOpenQueue: () -> Unit = {},
    onNavigateToArtist: (String) -> Unit,
    motionBackground: (@Composable (Modifier) -> Unit)? = null,
    motionBackgroundReady: Boolean = false,
    artworkLuminance: Float = 0.08f,
    washColors: List<Color> = emptyList(),
    backdropUrl: String? = null,
    displaySong: PlayerViewModel.SongUiModel? = null,
    crossfadeNextArtworkUrl: String? = null,
    artworkCrossfadeProgress: () -> Float = { 0f },
    onOpenCast: (() -> Unit)? = null,
    onShowAutoMixEditor: (() -> Unit)? = null,
    queueContent: (@Composable (Modifier) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalIsTv.current
    val stageUiState by viewModel.uiState.collectWhilePlayerActive()
    val playerSession = LocalPlayerSession.current
    val previewActiveFlow =
        remember(playerSession) {
            playerSession?.autoMixPreviewProgress?.map { it != null }?.distinctUntilChanged()
        }
    val isAutoMixPreviewing by
        previewActiveFlow?.collectAsState(initial = playerSession?.autoMixPreviewProgress?.value != null)
            ?: remember { mutableStateOf(false) }
    val rawAutoMixing by
        playerSession?.isAutoMixTransitioning?.collectWhilePlayerActive() ?: remember { mutableStateOf(false) }
    val isAutoMixing = !isAutoMixPreviewing && rawAutoMixing
    val autoMixHandoff = rememberAutoMixMetadataHandoff(stageUiState)
    val handoffEase = FastOutSlowInEasing.transform(autoMixHandoff.incomingAlpha.coerceIn(0f, 1f))
    val incomingClockFlow = remember(playerSession) {
        playerSession?.autoMixIncomingClock
            ?.map { clock -> clock?.copy(positionMs = clock.positionMs / 200L * 200L) }
            ?.distinctUntilChanged()
    }
    val incomingClock by incomingClockFlow?.collectAsState(initial = playerSession?.autoMixIncomingClock?.value)
        ?: remember { mutableStateOf(null) }
    val matchedIncomingClock = incomingClock?.takeIf {
        !isAutoMixPreviewing && it.songId == autoMixHandoff.incomingSongId && it.songId != stageUiState.currentSong?.id
    }
    val visibleIncomingClock = matchedIncomingClock?.takeIf { handoffEase >= 0.5f && it.durationMs > 0L }
    val prefetchedLyrics by viewModel.prefetchedLyrics.collectWhilePlayerActive()
    val nextStageSong = stageUiState.autoMixNextMetadata()
    val stagePlatformContext = LocalPlatformContext.current
    LaunchedEffect(nextStageSong?.thumbnail, stagePlatformContext) {
        val nextUrl = nextStageSong?.thumbnail?.takeIf(String::isNotBlank) ?: return@LaunchedEffect
        runCatching {
            SingletonImageLoader
                .get(stagePlatformContext)
                .execute(artworkBackdropRequest(stagePlatformContext, nextUrl))
        }
    }
    var latchedIncomingSongId by remember { mutableStateOf<String?>(null) }
    var latchedIncomingLyrics by remember { mutableStateOf<List<LyricsEntry>>(emptyList()) }
    LaunchedEffect(autoMixHandoff.incomingSongId, prefetchedLyrics, stageUiState.currentSong?.id) {
        val incomingId = autoMixHandoff.incomingSongId
        if (incomingId == null || incomingId == stageUiState.currentSong?.id) {
            if (autoMixHandoff.incomingAlpha <= 0.004f) {
                latchedIncomingSongId = null
                latchedIncomingLyrics = emptyList()
            }
        } else {
            if (latchedIncomingSongId != incomingId) {
                latchedIncomingSongId = incomingId
                latchedIncomingLyrics = emptyList()
            }
            val matched = prefetchedLyrics?.takeIf { it.songId == incomingId }?.entries
            if (!matched.isNullOrEmpty()) {
                latchedIncomingLyrics = matched
            }
        }
    }
    val showIncomingLyricsPreview =
        autoMixHandoff.incomingSongId != null &&
            autoMixHandoff.incomingSongId != stageUiState.currentSong?.id &&
            handoffEase > 0.004f
    val trackKey =
        remember(songId, stageUiState.currentQueueIndex) {
            viewModel.currentTrackKey() ?: songId
        }
    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive()
    // Live-reader clock: the shared caption clock can settle into a passive branch after a
    // pause/resume race (stale isPlaying) and the words freeze until the next track. Reading
    // the player every frame while it plays - and syncing with currentPosition + polling while
    // paused - keeps track switches and seeks to 0:00 immediate without settling.
    val positionActive = LocalPlayerPositionActive.current
    val stagePositionMs = remember(trackKey) { mutableLongStateOf(viewModel.currentPositionMs().coerceAtLeast(0L)) }
    LaunchedEffect(trackKey, songId, isPlaying, isBuffering, isCasting, positionActive, isAutoMixPreviewing, lyrics.isNotEmpty()) {
        // Keep lyrics and stage progress frozen while auditioning inside the AutoMix panel.
        if (isAutoMixPreviewing) return@LaunchedEffect
        val initial = viewModel.currentPositionMs().coerceAtLeast(0L)
        stagePositionMs.longValue = initial
        if (!positionActive) {
            // Stay synchronized with low-frequency player emissions even if sheet settle flags flicker
            // (e.g. mid-drag near the floating vocal slider or after a resize).
            viewModel.currentPosition.collect {
                stagePositionMs.longValue = viewModel.currentPositionMs().coerceAtLeast(0L)
            }
            return@LaunchedEffect
        }
        if (isPlaying && !isBuffering && !isCasting) {
            // 60Hz keeps Apple Music word-wipe sweeps and elastic dot progress smooth while
            // derivedStateOf isolates line-level recompositions to actual line changes.
            var published = initial
            while (true) {
                withFrameNanos { }
                val live = viewModel.currentPositionMs().coerceAtLeast(0L)
                if (shouldPublishStagePosition(published, live)) {
                    published = live
                    stagePositionMs.longValue = live
                }
            }
        } else {
            coroutineScope {
                launch {
                    viewModel.currentPosition.collect {
                        stagePositionMs.longValue = viewModel.currentPositionMs().coerceAtLeast(0L)
                    }
                }
                var lastPolled = initial
                while (true) {
                    delay(STAGE_PAUSED_POSITION_POLL_MS)
                    val live = viewModel.currentPositionMs().coerceAtLeast(0L)
                    stagePositionMs.longValue = live
                    // Self-heal if native playback is actively advancing while isPlaying/isBuffering
                    // briefly lags behind (e.g. post-AutoMix recovery or Karaoke audio reconfiguration).
                    if (!isCasting && live - lastPolled in 1L..STAGE_SEEK_FORWARD_SNAP_MS) {
                        var published = live
                        repeat(6) {
                            withFrameNanos { }
                            val framePos = viewModel.currentPositionMs().coerceAtLeast(0L)
                            if (shouldPublishStagePosition(published, framePos)) {
                                published = framePos
                                stagePositionMs.longValue = framePos
                            }
                        }
                        lastPolled = published
                    } else {
                        lastPolled = live
                    }
                }
            }
        }
    }
    val positionState =
        remember(stagePositionMs, timingOffsetMs) {
            derivedStateOf { LyricsUtils.lyricsPositionForOffset(stagePositionMs.longValue, timingOffsetMs) }
        }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(controlsVisible, interactionTick) {
        if (controlsVisible && !isTv) {
            delay(5000)
            controlsVisible = false
        }
    }
    LaunchedEffect(isTv) {
        if (isTv) {
            withFrameNanos { }
            runCatching { playPauseFocusRequester.requestFocus() }
        }
    }
    // A bright artwork flips the stage to dark-ink chrome instead of muddy black scrims.
    // Judge light/dark from the backdrop that is actually on screen, not from the theme:
    // a light theme over a dark cover used to pick ink text plus white readability shadows
    // on a dark stage.
    val backdropLuminanceTarget =
        when {
            motionBackground == null -> 0.12f
            motionBackgroundReady -> artworkLuminance
            else -> 0.08f
        }
    val lightFactor by
        animateFloatAsState(
            targetValue = ((backdropLuminanceTarget - 0.34f) / 0.26f).coerceIn(0f, 1f),
            animationSpec = tween(durationMillis = 700),
            label = "StageLightFactor",
        )
    val onLight = lightFactor > 0.5f
    val vignetteStrength = 1f - 0.85f * lightFactor
    val accent =
        remember(accentColor, lightFactor) {
            val base = stageAccentColor(accentColor)
            lerp(base, lerp(base, Color.Black, 0.35f), lightFactor)
        }
    // Lyrics are strictly pure white on every stage layout; never darken lyric text into ink/black.
    val stageTextColor = Color.White
    val onAccentColor = if (accent.luminance() > 0.55f) Color.Black else Color.White
    val stageStyle = StageStyle.fromId(Settings.shared.lyricsStageStyle)
    val backdropPalette =
        remember(washColors, artworkLuminance, motionBackgroundReady) {
            resolveStageBackdropPalette(
                washColors = washColors,
                artworkLuminance = artworkLuminance,
                motionBackgroundReady = motionBackgroundReady,
            )
        }
    val scrimAlpha by animateFloatAsState(
        targetValue = backdropPalette.veilAlpha,
        animationSpec = tween(durationMillis = 700),
        label = "StageScrim",
    )
    // Soft ambient shadow keeps pure-white lyrics effortlessly legible over warm luminous washes.
    val driftTransition = rememberInfiniteTransition(label = "StageParallax")
    val drift by driftTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 16000, easing = LinearEasing), RepeatMode.Reverse),
        label = "StageParallaxDrift",
    )
    val textShadow =
        remember {
            Shadow(color = Color(0xFF1A1410).copy(alpha = 0.24f), blurRadius = 10f)
        }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            interactionTick++
                        }
                    }
                }.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { controlsVisible = !controlsVisible },
                ),
    ) {
        val density = LocalDensity.current
        // Hoisted: the split room below sits in nested scope lambdas where the
        // BoxWithConstraints implicit receiver is not callable.
        val stagePaneWidth = maxWidth
        val stagePaneHeight = maxHeight
        val appDeviceType = LocalAppDeviceType.current
        // iPad in landscape becomes the split lyric room: artwork plus full transport on the
        // left, one huge synced line with the following lines dimmed on the right.
        val stageSplitLayout =
            !isTv &&
                appDeviceType == com.metrolist.shared.ui.utils.AppDeviceType.IPAD &&
                maxWidth > maxHeight &&
                maxWidth >= 600.dp &&
                maxHeight >= 320.dp
        // iPhone and iPad in portrait use the Apple Music vertical lyric room: compact header at
        // the top, full-width blurred multi-line synced lyrics in the middle, full dock below.
        val applePortraitLayout =
            shouldUseApplePortraitLyricsLayout(
                isTv = isTv,
                isAppleMobile = appDeviceType.isAppleMobile,
                stageSplitLayout = stageSplitLayout,
                maxHeight = maxHeight,
            )
        val legacySingleLineLayout = !stageSplitLayout && !applePortraitLayout
        val showTranslations = Settings.shared.lyricsShowTranslations
        val hasTranslations =
            remember(lyrics) {
                lyrics.any { !it.translatedText.isNullOrBlank() || !it.backgroundTranslatedText.isNullOrBlank() }
            }
        val isTranslating =
            stageUiState.lyricsTranslationProgress.lines.isNotEmpty() ||
                stageUiState.lyricsTranslationProgress.backgroundLines.isNotEmpty()
        val translateButtonActive =
            if (Settings.shared.lyricsAiTranslationEnabled) {
                (showTranslations && hasTranslations) || isTranslating
            } else {
                showTranslations
            }
        val translationSettingsKey =
            listOf(
                Settings.shared.lyricsAiTranslationEnabled,
                Settings.shared.lyricsAiProvider,
                Settings.shared.lyricsAiTargetLanguage,
                Settings.shared.lyricsAiTranslationMode,
                Settings.shared.lyricsAiActivationMode,
                Settings.shared.lyricsAiModel,
            )
        LaunchedEffect(songId, lyrics.isNotEmpty(), translationSettingsKey) {
            if (lyrics.isNotEmpty()) {
                viewModel.refreshLyricsTranslationIfSettingsChanged()
            }
        }
        val onToggleTranslations: () -> Unit = {
            if (!isTranslating) {
                if (Settings.shared.lyricsShowTranslations && hasTranslations) {
                    Settings.shared.lyricsShowTranslations = false
                } else if (Settings.shared.lyricsAiTranslationEnabled && !hasTranslations && lyrics.isNotEmpty()) {
                    Settings.shared.lyricsShowTranslations = true
                    viewModel.setManualLyricsTranslation(true)
                } else {
                    Settings.shared.lyricsShowTranslations = !Settings.shared.lyricsShowTranslations
                }
            }
        }
        CompositionLocalProvider(LocalStageOnLight provides false) {
            val stageBlurPx = with(density) { 96.dp.toPx() }
            val incomingBackdropUrl =
                autoMixHandoff.incomingThumbnail?.takeIf {
                    it != backdropUrl && handoffEase > 0.004f
                }
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(backdropPalette.baseTop, backdropPalette.baseBottom),
                            ),
                        ),
            )
            if (backdropUrl.isNullOrBlank()) {
                AlbumColorWashBackground(colors = washColors, modifier = Modifier.fillMaxSize())
            } else {
                BlurredArtworkBackground(
                    url = backdropUrl,
                    modifier = Modifier.fillMaxSize(),
                    blurRadiusPx = stageBlurPx,
                    scrimAlpha = 0f,
                    verticalBias = -0.08f,
                    crossfade = true,
                )
            }
            if (incomingBackdropUrl != null) {
                BlurredArtworkBackground(
                    url = incomingBackdropUrl,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = handoffEase },
                    blurRadiusPx = stageBlurPx,
                    scrimAlpha = 0f,
                    verticalBias = -0.08f,
                    crossfade = false,
                )
            }
            if (motionBackground != null) {
                if (appDeviceType == com.metrolist.shared.ui.utils.AppDeviceType.IPAD) {
                    // iPad fills the whole stage edge-to-edge without cropping Canvas into a square
                    // or wrapping a native iOS UIKitView inside an offscreen radial mask.
                    motionBackground(Modifier.fillMaxSize())
                } else {
                    val driftXPx = with(density) { 10.dp.toPx() }
                    val driftYPx = with(density) { 6.dp.toPx() }
                    // Poster-fit: a centred, mildly over-scanned square of the artwork instead of an
                    // aspect-fill close-up that zooms a square cover several times on wide screens.
                    // The edges feather into the stage backdrop so the cover reads as a whole.
                    val posterSide = minOf(maxWidth, maxHeight) * 1.18f
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = drift * driftXPx
                                    translationY = -drift * driftYPx
                                },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(posterSide)
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            brush =
                                                Brush.radialGradient(
                                                    colorStops =
                                                        arrayOf(
                                                            0.7f to Color.Black,
                                                            1f to Color.Transparent,
                                                        ),
                                                    center = Offset(size.width / 2f, size.height / 2f),
                                                    radius = min(size.width, size.height) / 2f,
                                                ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    },
                        ) {
                            motionBackground(Modifier.fillMaxSize())
                        }
                    }
                }
            }
            // Warm luminous album-derived wash replacing heavy stacked black scrims so the room
            // stays cozy and airy (Apple Music style) while preserving crisp white-lyric contrast.
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                0f to backdropPalette.warmGlow.copy(alpha = backdropPalette.warmGlowAlpha),
                                0.55f to backdropPalette.baseTop.copy(alpha = scrimAlpha),
                                1f to backdropPalette.baseBottom.copy(alpha = (scrimAlpha + 0.12f).coerceAtMost(0.64f)),
                            ),
                        ),
            )
            val vignetteCenter = Offset(with(density) { maxWidth.toPx() } * 0.42f, with(density) { maxHeight.toPx() } * 0.46f)
            val vignetteRadius = hypot(with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() }) * 0.62f
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colorStops =
                                    arrayOf(
                                        0f to backdropPalette.warmGlow.copy(alpha = 0.08f),
                                        0.62f to Color.Transparent,
                                        1f to backdropPalette.edgeTint.copy(alpha = backdropPalette.edgeAlpha * vignetteStrength),
                                    ),
                                center = vignetteCenter,
                                radius = vignetteRadius,
                            ),
                        ),
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val random = Random(1741)
                            val count = (size.width * size.height / 2400f).toInt().coerceIn(160, 900)
                            val grains =
                                List(count) {
                                    StageGrainDot(
                                        position = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height),
                                        jitter = random.nextFloat(),
                                        light = random.nextBoolean(),
                                    )
                                }
                            onDrawBehind {
                                grains.forEach { grain ->
                                    drawCircle(
                                        color = if (grain.light) Color.White.copy(alpha = 0.028f) else Color.Black.copy(alpha = 0.05f),
                                        radius = 0.3f + 0.7f * grain.jitter,
                                        center = grain.position,
                                    )
                                }
                            }
                        },
            )
            // Perimeter lighting is rendered by AmbientRimGlow along the physical outer screen edges
            // inside PlayerScreen so no inset rounded-rectangle frame ever wraps the lyrics stage.
            val safeTop = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }
            val safeBottom = with(density) { WindowInsets.safeDrawing.getBottom(density).toDp() }
            val compactControls = maxHeight < 480.dp
            val horizontalPadding = if (maxWidth < 600.dp) 20.dp else 48.dp
            val topReserve = 64.dp
            val bottomReserve = if (compactControls) 84.dp else 204.dp
            val stageWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(120.dp)
            val stageHeight = (maxHeight - safeTop - safeBottom - topReserve - bottomReserve).coerceAtLeast(96.dp)

            AnimatedVisibility(
                visible = legacySingleLineLayout,
                enter = fadeIn(tween(durationMillis = 320)),
                exit = fadeOut(tween(durationMillis = 220)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val portraitLyricsDriftPx = with(density) { 14.dp.toPx() }
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(horizontal = horizontalPadding)
                            .padding(top = topReserve, bottom = bottomReserve),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = -drift * with(density) { 4.dp.toPx() }
                                    translationY =
                                        drift * with(density) { 2.5.dp.toPx() } -
                                            if (showIncomingLyricsPreview) portraitLyricsDriftPx * handoffEase else 0f
                                    alpha = if (showIncomingLyricsPreview) 1f - handoffEase else 1f
                                },
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val showPortraitLoading =
                            shouldShowStageLyricsLoading(
                                isLoading = isLoading,
                                isPlaybackLoading = isPlaybackLoading,
                                isReconnecting = isReconnecting,
                                isBuffering = isBuffering,
                                hasLyrics = lyrics.isNotEmpty(),
                            )
                        when {
                            showPortraitLoading -> {
                                LoadingIndicator(color = stageTextColor)
                            }

                            lyrics.isEmpty() -> {
                                val retrySong = displaySong ?: stageUiState.currentSong
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.lyrics_not_found),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = stageTextColor.copy(alpha = 0.7f),
                                    )
                                    if (retrySong != null) {
                                        StagePillButton(
                                            label = stringResource(Res.string.retry),
                                            onClick = { viewModel.loadLyrics(retrySong, skipCache = true) },
                                            height = 38.dp,
                                        )
                                    }
                                }
                            }

                            else -> {
                                val firstSingableTime =
                                    remember(lyrics) {
                                        lyrics.asSequence().filter(::stageIsSingable).minOfOrNull { it.time } ?: 0L
                                    }
                                val inIntro =
                                    firstSingableTime >= STAGE_INTRO_DOTS_MIN_MS &&
                                        positionState.value < firstSingableTime
                                if (inIntro) {
                                    LyricsThreeDotsIndicator(
                                        progress = {
                                            (positionState.value.toFloat() / firstSingableTime.coerceAtLeast(1L).toFloat())
                                                .coerceIn(0f, 1f)
                                        },
                                        isPlaying = isPlaying,
                                        color = Color.White,
                                        dotSize = 13.dp,
                                        dotSpacing = 11.dp,
                                        modifier = Modifier.padding(bottom = 18.dp),
                                    )
                                }
                                StageStyleContent(
                                    style = stageStyle,
                                    lyrics = lyrics,
                                    positionState = positionState,
                                    textColor = Color.White,
                                    accentColor = Color.White,
                                    onAccentColor = Color.White,
                                    maxWidth = stageWidth,
                                    maxHeight = (stageHeight - if (inIntro) 60.dp else 24.dp).coerceAtLeast(96.dp),
                                    textShadow = textShadow,
                                    showTranslations = showTranslations,
                                )
                            }
                        }
                    }
                    if (showIncomingLyricsPreview) {
                        StageIncomingLyricsPreview(
                            entries = latchedIncomingLyrics,
                            incomingPositionMs = matchedIncomingClock?.positionMs ?: 0L,
                            incomingTitle = autoMixHandoff.incomingTitle,
                            incomingArtists = autoMixHandoff.incomingArtists,
                            showTranslations = showTranslations,
                            textShadow = textShadow,
                            isPlaying = isPlaying,
                            centered = true,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = handoffEase
                                        translationY = portraitLyricsDriftPx * (1f - handoffEase)
                                    },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = controlsVisible && legacySingleLineLayout && !stageUiState.isQueueVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(bottom = 20.dp),
            ) {
                StageControlCluster(
                    viewModel = viewModel,
                    isPlaying = isPlaying,
                    isPlaybackLoading = isPlaybackLoading,
                    isLive = isLive,
                    canControlPlayback = canControlPlayback,
                    canSeek = canControlPlayback && !isLive,
                    accentColor = accent,
                    compact = compactControls,
                    playPauseFocusRequester = playPauseFocusRequester,
                    videoModeActive = videoModeActive,
                    translateActive = translateButtonActive,
                    isTranslating = isTranslating,
                    onToggleTranslations = onToggleTranslations,
                    onToggleVideo = onToggleVideo,
                    onOpenQueue = onOpenQueue,
                    onShowPlayerMenu = onShowPlayerMenu,
                    onShowAutoMixEditor = onShowAutoMixEditor,
                    isAutoMixing = isAutoMixing,
                    onExitStage = onHideLyrics,
                )
            }

            if (legacySingleLineLayout && queueContent != null) {
                AnimatedVisibility(
                    visible = stageUiState.isQueueVisible,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(240)) { it / 8 },
                    exit = fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 8 },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.72f))
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        StageQueueOverlayPane(
                            viewModel = viewModel,
                            uiState = stageUiState,
                            accentColor = accent,
                            onAccentColor = onAccentColor,
                            queueContent = queueContent,
                            onClose = { viewModel.setQueueVisible(false, keepLyricsVisible = true) },
                            showCloseButton = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            if (legacySingleLineLayout) {
                val hairlinePosition by viewModel.currentPosition.collectWhilePlayerActive()
                val hairlineFraction = if (duration > 0) (hairlinePosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                val hairlineTrack = Color.White.copy(alpha = 0.16f)
                val hairlineFill = Color.White.copy(alpha = 0.85f)
                Canvas(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)) {
                    val y = size.height / 2f
                    drawLine(hairlineTrack, Offset(0f, y), Offset(size.width, y), strokeWidth = size.height)
                    drawLine(hairlineFill, Offset(0f, y), Offset(size.width * hairlineFraction, y), strokeWidth = size.height)
                }
            }

            // ==== iPhone / iPad portrait: Apple Music full-bleed multi-line lyric room ====
            AnimatedVisibility(
                visible = applePortraitLayout,
                enter = fadeIn(tween(durationMillis = 280)),
                exit = fadeOut(tween(durationMillis = 200)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val portraitSong = displaySong ?: stageUiState.currentSong
                val portraitLiked = stageUiState.isLiked
                val portraitPlayerSession = LocalPlayerSession.current
                val portraitVolume by
                    portraitPlayerSession?.volume?.collectWhilePlayerActive() ?: remember { mutableFloatStateOf(1f) }
                val portraitShowTranslations = Settings.shared.lyricsShowTranslations
                val portraitText = Color.White
                val portraitShadow = Shadow(color = Color(0xFF1A1410).copy(alpha = 0.22f), blurRadius = 10f)
                val isWidePortrait = stagePaneWidth >= 600.dp
                val isCompactPortrait = stagePaneHeight < 700.dp
                val portraitHorizontalPad = appleMusicPortraitHorizontalPadding(stagePaneWidth)
                val headerArtSize =
                    when {
                        isWidePortrait -> 58.dp
                        isCompactPortrait -> 44.dp
                        else -> 50.dp
                    }
                val queueShowing = stageUiState.isQueueVisible && queueContent != null
                val lyricsPaneAlpha by animateFloatAsState(
                    targetValue = if (queueShowing) 0f else 1f,
                    animationSpec = tween(durationMillis = 180),
                    label = "ApplePortraitLyricsPaneAlpha",
                )
                val showPortraitHandoff =
                    autoMixHandoff.hasIncoming && autoMixHandoff.incomingSongId != portraitSong?.id
                if (backdropPalette.splitExtraVeilAlpha > 0.004f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(backdropPalette.baseBottom.copy(alpha = backdropPalette.splitExtraVeilAlpha)),
                    )
                }
                CompositionLocalProvider(
                    LocalStageOnLight provides false,
                    LocalContentColor provides portraitText,
                ) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(top = 6.dp, bottom = if (isCompactPortrait) 10.dp else 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppleMusicGrabberPill(
                            ink = portraitText,
                            onClose = onClose,
                        )
                        Spacer(modifier = Modifier.height(if (isCompactPortrait) 6.dp else 12.dp))
                        // Top compact mini-header: small cover, title + artist, circular like + more.
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = portraitHorizontalPad),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val coverShape = RoundedCornerShape(10.dp)
                            Box(
                                modifier =
                                    Modifier
                                        .size(headerArtSize)
                                        .shadow(
                                            elevation = 10.dp,
                                            shape = coverShape,
                                            clip = false,
                                            ambientColor = Color(0xFF1F1914),
                                            spotColor = Color(0xFF1A1410),
                                        ).clip(coverShape)
                                        .clickable(onClick = onHideLyrics),
                            ) {
                                if (portraitSong?.displayThumbnail != null) {
                                    CrossfadeArtwork(
                                        animate = LocalPlayerContentActive.current,
                                        currentUrl = portraitSong.displayThumbnail,
                                        nextUrl = crossfadeNextArtworkUrl,
                                        progress = artworkCrossfadeProgress,
                                        contentDescription = stringResource(Res.string.album_art),
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val s = if (showPortraitHandoff) 1f - 0.025f * handoffEase else 1f
                                                    scaleX = s
                                                    scaleY = s
                                                },
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .background(Color.White.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = MetrolistIcons.Outlined.MusicNote,
                                            contentDescription = null,
                                            tint = portraitText.copy(alpha = 0.65f),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                AutoMixNextArtworkOverlay(
                                    uiState = stageUiState,
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val s = 0.96f + 0.04f * handoffEase
                                                scaleX = s
                                                scaleY = s
                                            },
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            val metaSlidePx = with(density) { 8.dp.toPx() }
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                Column(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                alpha = if (showPortraitHandoff) autoMixHandoff.outgoingAlpha else 1f
                                                translationY = if (showPortraitHandoff) -metaSlidePx * handoffEase else 0f
                                            },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = portraitSong?.title.orEmpty(),
                                            style =
                                                if (isWidePortrait) {
                                                    MaterialTheme.typography.titleMedium
                                                } else {
                                                    MaterialTheme.typography.titleSmall
                                                },
                                            fontWeight = FontWeight.Bold,
                                            color = portraitText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (portraitSong?.isExplicit == true) {
                                            AppleMusicExplicitBadge(ink = portraitText, isDarkBackdrop = true)
                                        }
                                    }
                                    PlayerArtistLine(
                                        artists = portraitSong?.artists,
                                        onNavigateToArtist = onNavigateToArtist,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = portraitText.copy(alpha = 0.72f),
                                        iterations = 0,
                                    )
                                }
                                if (showPortraitHandoff) {
                                    Column(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .graphicsLayer {
                                                    alpha = autoMixHandoff.incomingAlpha
                                                    translationY = metaSlidePx * (1f - handoffEase)
                                                },
                                    ) {
                                        Text(
                                            text = autoMixHandoff.incomingTitle.orEmpty(),
                                            style =
                                                if (isWidePortrait) {
                                                    MaterialTheme.typography.titleMedium
                                                } else {
                                                    MaterialTheme.typography.titleSmall
                                                },
                                            fontWeight = FontWeight.Bold,
                                            color = portraitText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!autoMixHandoff.incomingArtists.isNullOrBlank()) {
                                            Text(
                                                text = autoMixHandoff.incomingArtists,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = portraitText.copy(alpha = 0.72f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            AppleMusicLikeAndMoreActions(
                                isLiked = portraitLiked,
                                ink = portraitText,
                                isDarkBackdrop = true,
                                likeActiveColor = appleMusicLikeTint(accent, isDarkBackdrop = true),
                                onToggleLike = { viewModel.toggleLike() },
                                onShowMenu = onShowPlayerMenu,
                                buttonSize = if (isWidePortrait) 38.dp else 34.dp,
                            )
                        }
                        Spacer(modifier = Modifier.height(if (isCompactPortrait) 4.dp else 8.dp))
                        // Middle full-bleed scrolling multi-line Apple Music lyrics (or in-place queue).
                        val portraitLyricsDriftPx = with(density) { 14.dp.toPx() }
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = lyricsPaneAlpha },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                alpha = if (showIncomingLyricsPreview) 1f - handoffEase else 1f
                                                translationY =
                                                    if (showIncomingLyricsPreview) {
                                                        -portraitLyricsDriftPx * handoffEase
                                                    } else {
                                                        0f
                                                    }
                                            },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    val showPortraitLoading =
                                        shouldShowStageLyricsLoading(
                                            isLoading = isLoading,
                                            isPlaybackLoading = isPlaybackLoading,
                                            isReconnecting = isReconnecting,
                                            isBuffering = isBuffering,
                                            hasLyrics = lyrics.isNotEmpty(),
                                        )
                                    when {
                                        showPortraitLoading -> {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                LoadingIndicator(color = Color.White)
                                            }
                                        }

                                        lyrics.isEmpty() -> {
                                            val retrySong = displaySong ?: stageUiState.currentSong
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                                ) {
                                                    Text(
                                                        text = stringResource(Res.string.lyrics_not_found),
                                                        style = MaterialTheme.typography.titleLarge,
                                                        color = Color.White.copy(alpha = 0.7f),
                                                    )
                                                    if (retrySong != null) {
                                                        StagePillButton(
                                                            label = stringResource(Res.string.retry),
                                                            onClick = { viewModel.loadLyrics(retrySong, skipCache = true) },
                                                            height = 38.dp,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        else -> {
                                            StageSplitLyrics(
                                                lyrics = lyrics,
                                                positionState = positionState,
                                                isPlaying = isPlaying,
                                                isPlaybackLoading = isPlaybackLoading,
                                                songId = trackKey,
                                                textShadow = portraitShadow,
                                                showTranslations = portraitShowTranslations,
                                                canSeek = canControlPlayback && !isLive,
                                                onSeek = { targetMs -> viewModel.seekToPosition(targetMs) },
                                                fontSizeSp = if (isWidePortrait) 34f else 27f,
                                                lineHeightSp = if (isWidePortrait) 42f else 34f,
                                                backgroundFontSizeSp = if (isWidePortrait) 20f else 17f,
                                                backgroundLineHeightSp = if (isWidePortrait) 26f else 22f,
                                                translationFontSizeSp = if (isWidePortrait) 18f else 15.5f,
                                                translationLineHeightSp = if (isWidePortrait) 24f else 21f,
                                                lineSpacing = if (isWidePortrait) 24.dp else 20.dp,
                                                horizontalStartPadding = portraitHorizontalPad,
                                                horizontalEndPadding =
                                                    if (isWidePortrait) portraitHorizontalPad + 56.dp else portraitHorizontalPad + 8.dp,
                                                topAnchorFraction = 0.28f,
                                                topPadFraction = 0.26f,
                                                bottomPadFraction = 0.56f,
                                            )
                                        }
                                    }
                                }
                                if (showIncomingLyricsPreview) {
                                    StageIncomingLyricsPreview(
                                        entries = latchedIncomingLyrics,
                                        incomingPositionMs = matchedIncomingClock?.positionMs ?: 0L,
                                        incomingTitle = autoMixHandoff.incomingTitle,
                                        incomingArtists = autoMixHandoff.incomingArtists,
                                        showTranslations = portraitShowTranslations,
                                        textShadow = portraitShadow,
                                        isPlaying = isPlaying,
                                        centered = false,
                                        fontSizeSp = if (isWidePortrait) 34f else 27f,
                                        lineHeightSp = if (isWidePortrait) 42f else 34f,
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = portraitHorizontalPad)
                                                .graphicsLayer {
                                                    alpha = handoffEase
                                                    translationY = portraitLyricsDriftPx * (1f - handoffEase)
                                                },
                                    )
                                }
                            }
                            // Bottom-right floating translate + karaoke mic stack (Apple Music portrait layout).
                            Column(
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(
                                            end = if (isWidePortrait) portraitHorizontalPad else 16.dp,
                                            bottom = 12.dp,
                                        ).zIndex(6f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !queueShowing,
                                    enter = fadeIn(tween(200)),
                                    exit = fadeOut(tween(150)),
                                ) {
                                    AppleMusicTranslateFloatingButton(
                                        active = translateButtonActive,
                                        isLoading = isTranslating,
                                        onClick = onToggleTranslations,
                                    )
                                }
                                FloatingVocalControlPill(
                                    textColor = Color.White,
                                    visible = !queueShowing,
                                    collapsedSize = 40.dp,
                                    keepVisibleWhenActive = false,
                                )
                            }
                            if (queueContent != null) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = stageUiState.isQueueVisible,
                                    enter = fadeIn(tween(180)),
                                    exit = fadeOut(tween(150)),
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = (portraitHorizontalPad - 8.dp).coerceAtLeast(8.dp)),
                                ) {
                                    StageQueueOverlayPane(
                                        viewModel = viewModel,
                                        uiState = stageUiState,
                                        accentColor = accent,
                                        onAccentColor = onAccentColor,
                                        queueContent = queueContent,
                                        onClose = { viewModel.setQueueVisible(false, keepLyricsVisible = true) },
                                        showCloseButton = false,
                                        showGrabber = false,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(if (isCompactPortrait) 6.dp else 10.dp))
                        // Bottom Apple Music transport & action dock (matches portrait Now Playing pixel-for-pixel).
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = portraitHorizontalPad),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (isCompactPortrait) 10.dp else 14.dp),
                        ) {
                            AppleMusicProgressDock(
                                viewModel = viewModel,
                                duration = visibleIncomingClock?.durationMs ?: duration,
                                positionMs = visibleIncomingClock?.positionMs ?: stagePositionMs.longValue,
                                overridePositionMs = visibleIncomingClock?.positionMs,
                                isPlaying = isPlaying,
                                isLive = isLive,
                                isCasting = isCasting,
                                canSeek = canControlPlayback && !isLive && visibleIncomingClock == null,
                                songId = visibleIncomingClock?.songId ?: songId,
                                ink = portraitText,
                                isAutoMixing = isAutoMixing,
                                onAutoMixClick = onShowAutoMixEditor?.takeIf { Settings.shared.autoMixEnabled },
                            )
                            if (canControlPlayback) {
                                PlayerPrimaryControls(
                                    isPlaying = isPlaying,
                                    isLoading = isPlaybackLoading,
                                    playText = stringResource(Res.string.play),
                                    pauseText = stringResource(Res.string.pause),
                                    plainGlyphs = true,
                                    onSkipPrevious = viewModel::previous,
                                    onTogglePlay = viewModel::togglePlayPause,
                                    onSkipNext = viewModel::next,
                                    modifier = Modifier.fillMaxWidth(),
                                    buttonHeight = if (isCompactPortrait) 48.dp else 58.dp,
                                    showLabels = false,
                                    playPauseFocusRequester = null,
                                )
                            }
                            AppleMusicVolumeRow(
                                volume = portraitVolume,
                                onVolumeChange = { portraitPlayerSession?.setVolume(it) },
                                ink = portraitText,
                            )
                            AppleMusicBottomActionRow(
                                lyricsActive = !queueShowing,
                                queueActive = queueShowing,
                                repeatMode = stageUiState.repeatMode,
                                isAutoMixing = isAutoMixing,
                                ink = portraitText,
                                isDarkBackdrop = true,
                                accent = accent,
                                onLyricsClick = {
                                    if (queueShowing) {
                                        viewModel.setQueueVisible(false, keepLyricsVisible = true)
                                    } else {
                                        onHideLyrics()
                                    }
                                },
                                onQueueClick = {
                                    viewModel.setQueueVisible(!stageUiState.isQueueVisible, keepLyricsVisible = true)
                                },
                                onCastClick = onOpenCast,
                                isCasting = isCasting,
                                onAutoMixClick = onShowAutoMixEditor,
                                isWidePortrait = isWidePortrait,
                                buttonSize = if (isCompactPortrait) 42.dp else 46.dp,
                            )
                        }
                    }
                }
            }

            // ==== iPad landscape: the split lyric room (artwork + transport left, big synced line right) ====
            AnimatedVisibility(
                visible = stageSplitLayout,
                enter = fadeIn(tween(durationMillis = 320)),
                exit = fadeOut(tween(durationMillis = 220)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val splitSong = displaySong ?: stageUiState.currentSong
                val splitLiked = stageUiState.isLiked
                val splitPlayerSession = LocalPlayerSession.current
                val splitVolume by
                    splitPlayerSession?.volume?.collectWhilePlayerActive() ?: remember { mutableFloatStateOf(1f) }
                val splitShowTranslations = Settings.shared.lyricsShowTranslations
                // The split room always reads as white ink on the artwork (Apple's landscape player),
                // so the backdrop is dimmed to keep the contrast: harder over a light wash.
                val splitText = Color.White
                val splitShadow = Shadow(color = Color(0xFF1A1410).copy(alpha = 0.22f), blurRadius = 10f)
                val queueShowing = stageUiState.isQueueVisible && queueContent != null
                val lyricsPaneAlpha by animateFloatAsState(
                    targetValue = if (queueShowing) 0f else 1f,
                    animationSpec = tween(durationMillis = 180),
                    label = "SplitLyricsPaneAlpha",
                )
                if (backdropPalette.splitExtraVeilAlpha > 0.004f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(backdropPalette.baseBottom.copy(alpha = backdropPalette.splitExtraVeilAlpha)),
                    )
                }
                CompositionLocalProvider(
                    LocalStageOnLight provides false,
                    LocalContentColor provides splitText,
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                                .padding(horizontal = 28.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        // Left pane: cover, title/artist, like + more, slim progress, plain transport, volume, accents.
                        Column(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        ) {
                            // Fixed pane: the cover absorbs whatever is left after the chrome below it,
                            // so the bottom accent circles always stay on screen (nothing scrolls).
                            val artworkSize =
                                minOf(
                                    (stagePaneWidth - 56.dp) / 2f - 40.dp,
                                    stagePaneHeight - 396.dp,
                                ).coerceAtLeast(120.dp)
                            val coverShape = RoundedCornerShape(12.dp)
                            val showSplitHandoff =
                                autoMixHandoff.hasIncoming && autoMixHandoff.incomingSongId != splitSong?.id
                            Box(
                                modifier =
                                    Modifier
                                        .size(artworkSize)
                                        .shadow(
                                            elevation = 22.dp,
                                            shape = coverShape,
                                            clip = false,
                                            ambientColor = Color(0xFF1F1914),
                                            spotColor = Color(0xFF1A1410),
                                        ).clip(coverShape),
                            ) {
                                if (splitSong?.displayThumbnail != null) {
                                    CrossfadeArtwork(
                                        animate = LocalPlayerContentActive.current,
                                        currentUrl = splitSong.displayThumbnail,
                                        nextUrl = crossfadeNextArtworkUrl,
                                        progress = artworkCrossfadeProgress,
                                        contentDescription = stringResource(Res.string.album_art),
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val s = 1f - 0.025f * handoffEase
                                                    scaleX = s
                                                    scaleY = s
                                                },
                                        contentScale = ContentScale.Crop,
                                    )
                                } else {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .background(Color.White.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = MetrolistIcons.Outlined.MusicNote,
                                            contentDescription = null,
                                            tint = splitText.copy(alpha = 0.6f),
                                            modifier = Modifier.size(36.dp),
                                        )
                                    }
                                }
                                AutoMixNextArtworkOverlay(
                                    uiState = stageUiState,
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val s = 0.96f + 0.04f * handoffEase
                                                scaleX = s
                                                scaleY = s
                                            },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val metaSlidePx = with(density) { 8.dp.toPx() }
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    Column(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .graphicsLayer {
                                                    alpha = if (showSplitHandoff) autoMixHandoff.outgoingAlpha else 1f
                                                    translationY = if (showSplitHandoff) -metaSlidePx * handoffEase else 0f
                                                },
                                    ) {
                                        Text(
                                            text = splitSong?.title.orEmpty(),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = splitText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        PlayerArtistLine(
                                            artists = splitSong?.artists,
                                            onNavigateToArtist = onNavigateToArtist,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = splitText.copy(alpha = 0.78f),
                                            iterations = 0,
                                        )
                                    }
                                    if (showSplitHandoff) {
                                        Column(
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .graphicsLayer {
                                                        alpha = autoMixHandoff.incomingAlpha
                                                        translationY = metaSlidePx * (1f - handoffEase)
                                                    },
                                        ) {
                                            Text(
                                                text = autoMixHandoff.incomingTitle.orEmpty(),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = splitText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (!autoMixHandoff.incomingArtists.isNullOrBlank()) {
                                                Text(
                                                    text = autoMixHandoff.incomingArtists,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = splitText.copy(alpha = 0.78f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                                StageCircleButton(
                                    icon =
                                        if (splitLiked) {
                                            MetrolistIcons.Default.Favorite
                                        } else {
                                            MetrolistIcons.Outlined.FavoriteBorder
                                        },
                                    contentDescription = stringResource(if (splitLiked) Res.string.unlike else Res.string.action_like),
                                    size = 38.dp,
                                    iconSize = 19.dp,
                                    active = splitLiked,
                                    onClick = { viewModel.toggleLike() },
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StageCircleButton(
                                    icon = MetrolistIcons.Default.MoreHoriz,
                                    contentDescription = stringResource(Res.string.more),
                                    size = 38.dp,
                                    iconSize = 19.dp,
                                    onClick = onShowPlayerMenu,
                                )
                            }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                PlayerProgressSlider(
                                    viewModel = viewModel,
                                    duration = visibleIncomingClock?.durationMs ?: duration,
                                    positionMs = visibleIncomingClock?.positionMs,
                                    isPlaying = isPlaying,
                                    textBackgroundColor = splitText,
                                    canSeek = canControlPlayback && !isLive && visibleIncomingClock == null,
                                    isCasting = isCasting,
                                    songId = visibleIncomingClock?.songId ?: songId,
                                    isLive = isLive,
                                    progressColor = Color.White,
                                    showTimers = false,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = formatDuration(visibleIncomingClock?.positionMs ?: stagePositionMs.longValue),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = splitText.copy(alpha = 0.8f),
                                    )
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        AnimatedContent(
                                            targetState = isAutoMixing,
                                            transitionSpec = {
                                                (fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.90f)) togetherWith
                                                    (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.92f))
                                            },
                                            contentAlignment = Alignment.Center,
                                            label = "splitMixBadge",
                                        ) { mixing ->
                                            if (mixing) {
                                                AutoMixMixingCapsule(
                                                    ink = splitText,
                                                    onClick = onShowAutoMixEditor?.takeIf { Settings.shared.autoMixEnabled },
                                                )
                                            } else if (Settings.shared.audioQuality == "HIGH") {
                                                Box(
                                                    modifier =
                                                        Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(splitText.copy(alpha = 0.16f))
                                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                                ) {
                                                    Text(
                                                        text = stringResource(Res.string.player_quality_lossless),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        letterSpacing = 0.4.sp,
                                                        color = splitText.copy(alpha = 0.8f),
                                                    )
                                                }
                                            } else {
                                                Spacer(modifier = Modifier.height(1.dp))
                                            }
                                        }
                                    }
                                    Text(
                                        text = "-" + formatDuration(
                                            ((visibleIncomingClock?.durationMs ?: duration) -
                                                (visibleIncomingClock?.positionMs ?: stagePositionMs.longValue)).coerceAtLeast(0L),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = splitText.copy(alpha = 0.8f),
                                    )
                                }
                            }
                            PlayerPrimaryControls(
                                isPlaying = isPlaying,
                                isLoading = isPlaybackLoading,
                                playText = stringResource(Res.string.play),
                                pauseText = stringResource(Res.string.pause),
                                plainGlyphs = true,
                                onSkipPrevious = if (canControlPlayback) viewModel::previous else null,
                                onTogglePlay = { if (canControlPlayback) viewModel.togglePlayPause() },
                                onSkipNext = if (canControlPlayback) viewModel::next else null,
                                modifier = Modifier.fillMaxWidth(),
                                buttonHeight = 56.dp,
                                showLabels = false,
                                playPauseFocusRequester = if (isTv) playPauseFocusRequester else null,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.AutoMirrored.Filled.VolumeDown,
                                    contentDescription = null,
                                    tint = splitText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp),
                                )
                                StageVolumeBar(
                                    volume = splitVolume,
                                    onVolumeChange = { splitPlayerSession?.setVolume(it) },
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = MetrolistIcons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = splitText.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                StageAccentCircle(
                                    icon = MetrolistIcons.Default.Lyrics,
                                    contentDescription = stringResource(Res.string.lyrics),
                                    containerColor = if (!queueShowing) accent else Color.White.copy(alpha = 0.16f),
                                    contentColor = if (!queueShowing) onAccentColor else Color.White,
                                    onClick = {
                                        if (queueShowing) {
                                            viewModel.setQueueVisible(false, keepLyricsVisible = true)
                                        } else {
                                            onHideLyrics()
                                        }
                                    },
                                )
                                if (onOpenCast != null) {
                                    StageAccentCircle(
                                        icon = MetrolistIcons.Filled.Cast,
                                        contentDescription = stringResource(Res.string.cast),
                                        containerColor = Color.White.copy(alpha = 0.16f),
                                        contentColor = Color.White,
                                        onClick = onOpenCast,
                                    )
                                }
                                StageAccentCircle(
                                    icon = MetrolistIcons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = stringResource(Res.string.queue),
                                    containerColor = if (queueShowing) accent else Color.White.copy(alpha = 0.16f),
                                    contentColor = if (queueShowing) onAccentColor else Color.White,
                                    onClick = {
                                        viewModel.setQueueVisible(!stageUiState.isQueueVisible, keepLyricsVisible = true)
                                    },
                                )
                                if (onShowAutoMixEditor != null && Settings.shared.autoMixEnabled) {
                                    StageAccentCircle(
                                        icon = MetrolistIcons.Outlined.AutoAwesome,
                                        contentDescription = stringResource(Res.string.automix),
                                        containerColor = Color.White.copy(alpha = if (isAutoMixing) 0.30f else 0.16f),
                                        contentColor = Color.White,
                                        onClick = onShowAutoMixEditor,
                                    )
                                }
                            }
                        }
                        // Right pane: Apple Music lyrics underneath; Queue + Autoplay overlay covers directly in place.
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { alpha = lyricsPaneAlpha },
                            ) {
                                Box(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .align(Alignment.Center)
                                                .size(width = 36.dp, height = 4.dp)
                                                .clip(CircleShape)
                                                .background(splitText.copy(alpha = 0.38f)),
                                    )
                                    Row(modifier = Modifier.align(Alignment.CenterEnd)) {
                                        StageCircleButton(
                                            icon = MetrolistIcons.Outlined.Translate,
                                            contentDescription = stringResource(Res.string.lyrics_show_translations),
                                            size = 38.dp,
                                            iconSize = 18.dp,
                                            active = translateButtonActive,
                                            isLoading = isTranslating,
                                            onClick = onToggleTranslations,
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        StageCircleButton(
                                            icon = MetrolistIcons.Default.Close,
                                            contentDescription = stringResource(Res.string.close),
                                            size = 38.dp,
                                            iconSize = 18.dp,
                                            onClick = onHideLyrics,
                                        )
                                    }
                                }
                                val splitLyricsDriftPx = with(density) { 14.dp.toPx() }
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    alpha = if (showIncomingLyricsPreview) 1f - handoffEase else 1f
                                                    translationY =
                                                        if (showIncomingLyricsPreview) {
                                                            -splitLyricsDriftPx * handoffEase
                                                        } else {
                                                            0f
                                                        }
                                                },
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        val showSplitLoading =
                                            shouldShowStageLyricsLoading(
                                                isLoading = isLoading,
                                                isPlaybackLoading = isPlaybackLoading,
                                                isReconnecting = isReconnecting,
                                                isBuffering = isBuffering,
                                                hasLyrics = lyrics.isNotEmpty(),
                                            )
                                        when {
                                            showSplitLoading -> {
                                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                    LoadingIndicator(color = Color.White)
                                                }
                                            }

                                            lyrics.isEmpty() -> {
                                                val retrySong = displaySong ?: stageUiState.currentSong
                                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                                    ) {
                                                        Text(
                                                            text = stringResource(Res.string.lyrics_not_found),
                                                            style = MaterialTheme.typography.titleLarge,
                                                            color = Color.White.copy(alpha = 0.7f),
                                                        )
                                                        if (retrySong != null) {
                                                            StagePillButton(
                                                                label = stringResource(Res.string.retry),
                                                                onClick = { viewModel.loadLyrics(retrySong, skipCache = true) },
                                                                height = 38.dp,
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            else -> {
                                                StageSplitLyrics(
                                                    lyrics = lyrics,
                                                    positionState = positionState,
                                                    isPlaying = isPlaying,
                                                    isPlaybackLoading = isPlaybackLoading,
                                                    songId = trackKey,
                                                    textShadow = splitShadow,
                                                    showTranslations = splitShowTranslations,
                                                    canSeek = canControlPlayback && !isLive,
                                                    onSeek = { targetMs -> viewModel.seekToPosition(targetMs) },
                                                )
                                            }
                                        }
                                    }
                                    if (showIncomingLyricsPreview) {
                                        StageIncomingLyricsPreview(
                                            entries = latchedIncomingLyrics,
                                            incomingPositionMs = matchedIncomingClock?.positionMs ?: 0L,
                                            incomingTitle = autoMixHandoff.incomingTitle,
                                            incomingArtists = autoMixHandoff.incomingArtists,
                                            showTranslations = splitShowTranslations,
                                            textShadow = splitShadow,
                                            isPlaying = isPlaying,
                                            centered = false,
                                            modifier =
                                                Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer {
                                                        alpha = handoffEase
                                                        translationY = splitLyricsDriftPx * (1f - handoffEase)
                                                    },
                                        )
                                    }
                                }
                            }
                            if (queueContent != null) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = stageUiState.isQueueVisible,
                                    enter = fadeIn(tween(180)),
                                    exit = fadeOut(tween(150)),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    StageQueueOverlayPane(
                                        viewModel = viewModel,
                                        uiState = stageUiState,
                                        accentColor = accent,
                                        onAccentColor = onAccentColor,
                                        queueContent = queueContent,
                                        onClose = { viewModel.setQueueVisible(false, keepLyricsVisible = true) },
                                        showCloseButton = false,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Drawn last with elevated zIndex so legacy portrait and iPad landscape split lyrics
            // never sit above or intercept taps/vertical drags on the floating karaoke slider.
            // applePortraitLayout mounts its own pill stacked below the translate button at BottomEnd.
            if (!applePortraitLayout) {
                FloatingVocalControlPill(
                    textColor = Color.White,
                    visible = !stageUiState.isQueueVisible,
                    keepVisibleWhenActive = false,
                    modifier =
                        Modifier
                            .align(Alignment.CenterEnd)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(end = if (stageSplitLayout) 14.dp else 12.dp)
                            .zIndex(6f),
                )
            }
        }
    }
}

/** Apple-style filled accent circle for the split room's bottom actions. */
@Composable
private fun StageAccentCircle(
    icon: ImageVector,
    contentDescription: String?,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = contentColor,
        )
    }
}

/** Thin Apple-style volume bar: drag or tap anywhere on the track to set the level. */
@Composable
internal fun StageVolumeBar(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    trackColor: Color = Color.White.copy(alpha = 0.26f),
    fillColor: Color = Color.White,
) {
    Box(
        modifier =
            modifier
                .height(22.dp)
                .pointerInput(onVolumeChange) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat()
                        if (width <= 0f) return@awaitEachGesture
                        onVolumeChange((down.position.x / width).coerceIn(0f, 1f))
                        down.consume()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            onVolumeChange((change.position.x / width).coerceIn(0f, 1f))
                            change.consume()
                        }
                    }
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.5.dp)
                .clip(CircleShape)
                .background(trackColor),
        )
        Box(
            Modifier
                .fillMaxWidth(volume.coerceIn(0.03f, 1f))
                .height(5.5.dp)
                .clip(CircleShape)
                .background(fillColor),
        )
    }
}

internal fun shouldUseApplePortraitLyricsLayout(
    isTv: Boolean,
    isAppleMobile: Boolean,
    stageSplitLayout: Boolean,
    maxHeight: Dp,
): Boolean = !isTv && isAppleMobile && !stageSplitLayout && maxHeight >= 460.dp

internal fun appleMusicPortraitHorizontalPadding(maxWidth: Dp): Dp = if (maxWidth >= 600.dp) 40.dp else 24.dp

internal fun appleMusicPortraitActionTint(
    accent: Color,
    isDarkBackdrop: Boolean,
): Pair<Color, Color> =
    if (isDarkBackdrop) {
        val vivid = stageAccentColor(accent)
        if (vivid.luminance() < 0.08f) {
            Color.White.copy(alpha = 0.28f) to Color.White
        } else {
            lerp(vivid, Color(0xFF281C24), 0.24f).copy(alpha = 0.56f) to Color.White
        }
    } else {
        accent.copy(alpha = 0.16f) to accent
    }

internal fun appleMusicLikeTint(
    accent: Color,
    isDarkBackdrop: Boolean,
): Color =
    if (isDarkBackdrop) {
        val vivid = stageAccentColor(accent)
        if (vivid.luminance() < 0.14f) Color(0xFF64B5F6) else lerp(vivid, Color.White, 0.22f)
    } else {
        accent
    }

@Composable
internal fun AppleMusicGrabberPill(
    ink: Color,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(22.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(ink.copy(alpha = 0.36f)),
        )
    }
}

@Composable
internal fun AppleMusicExplicitBadge(
    ink: Color,
    isDarkBackdrop: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(16.dp)
                .clip(RoundedCornerShape(3.5.dp))
                .background(ink.copy(alpha = if (isDarkBackdrop) 0.88f else 0.78f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "E",
            style =
                TextStyle(
                    fontSize = 10.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Black,
                ),
            color = if (isDarkBackdrop) Color(0xFF141416) else Color.White,
        )
    }
}

@Composable
internal fun AppleMusicLikeAndMoreActions(
    isLiked: Boolean,
    ink: Color,
    isDarkBackdrop: Boolean,
    likeActiveColor: Color,
    onToggleLike: () -> Unit,
    onShowMenu: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 36.dp,
    favoriteModifier: Modifier = Modifier,
) {
    val surfaceColor = ink.copy(alpha = if (isDarkBackdrop) 0.16f else 0.09f)
    val iconSize = (buttonSize * 0.50f).coerceIn(16.dp, 22.dp)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier =
                favoriteModifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(surfaceColor)
                    .clickable(onClick = onToggleLike),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isLiked) MetrolistIcons.Default.Favorite else MetrolistIcons.Outlined.FavoriteBorder,
                contentDescription = stringResource(if (isLiked) Res.string.unlike else Res.string.action_like),
                tint = if (isLiked) likeActiveColor else ink.copy(alpha = 0.86f),
                modifier = Modifier.size(iconSize),
            )
        }
        Box(
            modifier =
                Modifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(surfaceColor)
                    .clickable(onClick = onShowMenu),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MetrolistIcons.Default.MoreHoriz,
                contentDescription = stringResource(Res.string.more),
                tint = ink.copy(alpha = 0.92f),
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun AppleMusicTranslateFloatingButton(
    active: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
) {
    val container = if (active) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.22f)
    val tint = if (active) Color(0xFF1A1C21) else Color.White
    Box(
        modifier =
            modifier
                .size(size)
                .shadow(
                    elevation = if (active) 6.dp else 2.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = 0.35f),
                ).clip(CircleShape)
                .background(container)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            LoadingIndicator(color = tint, modifier = Modifier.size(18.dp))
        } else {
            Icon(
                imageVector = MetrolistIcons.Outlined.Translate,
                contentDescription = stringResource(Res.string.lyrics_show_translations),
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun AutoMixMixingCapsule(
    ink: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val pulseTransition = rememberInfiniteTransition(label = "autoMixCapsulePulse")
    val pulse by
        pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 1_150, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
            label = "autoMixCapsuleGlow",
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier =
            modifier
                .clip(CircleShape)
                .background(ink.copy(alpha = 0.20f + 0.10f * pulse))
                .border(0.75.dp, ink.copy(alpha = 0.34f + 0.18f * pulse), CircleShape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 11.dp, vertical = 3.dp),
    ) {
        Icon(
            imageVector = MetrolistIcons.Outlined.AutoAwesome,
            contentDescription = null,
            tint = ink.copy(alpha = 0.86f + 0.14f * pulse),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = stringResource(Res.string.mixing),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.35.sp,
            color = ink.copy(alpha = 0.94f),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun AppleMusicProgressDock(
    viewModel: PlayerViewModel,
    duration: Long,
    positionMs: Long,
    isPlaying: Boolean,
    isLive: Boolean,
    isCasting: Boolean,
    canSeek: Boolean,
    songId: String?,
    ink: Color,
    isAutoMixing: Boolean,
    modifier: Modifier = Modifier,
    overridePositionMs: Long? = null,
    onAutoMixClick: (() -> Unit)? = null,
) {
    val clampedPos = positionMs.coerceAtLeast(0L)
    Column(modifier = modifier.fillMaxWidth()) {
        PlayerProgressSlider(
            viewModel = viewModel,
            duration = duration,
            positionMs = overridePositionMs,
            isPlaying = isPlaying,
            textBackgroundColor = ink,
            canSeek = canSeek,
            isCasting = isCasting,
            songId = songId,
            isLive = isLive,
            progressColor = ink,
            showTimers = false,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatDuration(clampedPos),
                style = MaterialTheme.typography.labelMedium,
                color = ink.copy(alpha = 0.78f),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = isAutoMixing,
                    transitionSpec = {
                        (fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.90f)) togetherWith
                            (fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.92f))
                    },
                    contentAlignment = Alignment.Center,
                    label = "appleMixBadge",
                ) { mixing ->
                    if (mixing) {
                        AutoMixMixingCapsule(
                            ink = ink,
                            onClick = onAutoMixClick,
                        )
                    } else if (Settings.shared.audioQuality == "HIGH") {
                        Box(
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ink.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(Res.string.player_quality_lossless),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.3.sp,
                                color = ink.copy(alpha = 0.80f),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(1.dp))
                    }
                }
            }
            Text(
                text = "-" + formatDuration((duration - clampedPos).coerceAtLeast(0L)),
                style = MaterialTheme.typography.labelMedium,
                color = ink.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
internal fun AppleMusicVolumeRow(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = MetrolistIcons.AutoMirrored.Filled.VolumeDown,
            contentDescription = null,
            tint = ink.copy(alpha = 0.68f),
            modifier = Modifier.size(16.dp),
        )
        StageVolumeBar(
            volume = volume,
            onVolumeChange = onVolumeChange,
            trackColor = ink.copy(alpha = 0.24f),
            fillColor = ink,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = MetrolistIcons.AutoMirrored.Filled.VolumeUp,
            contentDescription = null,
            tint = ink.copy(alpha = 0.68f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun AppleMusicBottomActionRow(
    lyricsActive: Boolean,
    queueActive: Boolean,
    repeatMode: Int,
    isAutoMixing: Boolean,
    ink: Color,
    isDarkBackdrop: Boolean,
    accent: Color,
    onLyricsClick: () -> Unit,
    onQueueClick: () -> Unit,
    onCastClick: (() -> Unit)?,
    isCasting: Boolean,
    onAutoMixClick: (() -> Unit)?,
    isWidePortrait: Boolean,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 46.dp,
) {
    val (activeBg, activeFg) = appleMusicPortraitActionTint(accent, isDarkBackdrop)
    val inactiveBg = ink.copy(alpha = if (isDarkBackdrop) 0.14f else 0.08f)
    val showAutoMix = onAutoMixClick != null && Settings.shared.autoMixEnabled
    val spacing =
        when {
            isWidePortrait && !showAutoMix -> 48.dp
            isWidePortrait -> 34.dp
            showAutoMix && onCastClick != null -> 20.dp
            else -> 32.dp
        }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageAccentCircle(
            icon = MetrolistIcons.Default.Lyrics,
            contentDescription = stringResource(Res.string.lyrics),
            containerColor = if (lyricsActive) activeBg else inactiveBg,
            contentColor = if (lyricsActive) activeFg else ink.copy(alpha = 0.86f),
            onClick = onLyricsClick,
            size = buttonSize,
            iconSize = 21.dp,
        )
        if (onCastClick != null) {
            StageAccentCircle(
                icon = if (isCasting) MetrolistIcons.Filled.Cast else MetrolistIcons.Outlined.Cast,
                contentDescription = stringResource(Res.string.cast),
                containerColor = if (isCasting) activeBg else Color.Transparent,
                contentColor = if (isCasting) activeFg else ink.copy(alpha = 0.82f),
                onClick = onCastClick,
                size = buttonSize,
                iconSize = 21.dp,
            )
        }
        Box(contentAlignment = Alignment.Center) {
            StageAccentCircle(
                icon = MetrolistIcons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = stringResource(Res.string.queue),
                containerColor = if (queueActive) activeBg else inactiveBg,
                contentColor = if (queueActive) activeFg else ink.copy(alpha = 0.86f),
                onClick = onQueueClick,
                size = buttonSize,
                iconSize = 21.dp,
            )
            if (repeatMode == 1 || repeatMode == 2) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-2).dp, y = 2.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (isDarkBackdrop) Color.Black.copy(alpha = 0.42f) else ink.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector =
                            if (repeatMode == 1) MetrolistIcons.Rounded.RepeatOne else MetrolistIcons.Rounded.Repeat,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
        if (showAutoMix && onAutoMixClick != null) {
            StageAccentCircle(
                icon = MetrolistIcons.Outlined.AutoAwesome,
                contentDescription = stringResource(Res.string.automix),
                containerColor = if (isAutoMixing) activeBg else inactiveBg,
                contentColor = if (isAutoMixing) activeFg else ink.copy(alpha = 0.86f),
                onClick = onAutoMixClick,
                size = buttonSize,
                iconSize = 20.dp,
            )
        }
    }
}

internal sealed interface SplitLyricsRow {
    val key: String

    data class Dots(
        override val key: String,
        val gapStartMs: Long,
        val gapEndMs: Long,
        val isIntro: Boolean,
        val beforeLineIndex: Int,
    ) : SplitLyricsRow

    data class Line(
        override val key: String,
        val entry: LyricsEntry,
        val lineIndex: Int,
        val endMs: Long,
        val hasRealWordTiming: Boolean,
        val backgroundLine: String?,
    ) : SplitLyricsRow
}

internal fun splitLyricsStructureKey(rows: List<SplitLyricsRow>): List<Any?> {
    var firstLine: SplitLyricsRow.Line? = null
    var lastLine: SplitLyricsRow.Line? = null
    for (row in rows) {
        if (row is SplitLyricsRow.Line) {
            if (firstLine == null) firstLine = row
            lastLine = row
        }
    }
    return listOf(
        rows.size,
        firstLine?.entry?.time,
        firstLine?.entry?.text,
        lastLine?.entry?.time,
        lastLine?.entry?.text,
    )
}

internal fun buildSplitLyricsRows(
    lyrics: List<LyricsEntry>,
    hasTiming: Boolean,
): List<SplitLyricsRow> {
    val merged = mergeBackgroundLyricsEntries(lyrics)
    val singable =
        merged
            .filter { entry -> !entry.isBackground && entry.text.isNotBlank() }
            .let { list -> if (hasTiming) list.sortedBy(LyricsEntry::time) else list }
    if (singable.isEmpty()) return emptyList()
    return buildList {
        val first = singable.first()
        if (hasTiming && first.time >= STAGE_INTRO_DOTS_MIN_MS) {
            add(
                SplitLyricsRow.Dots(
                    key = "intro_dots",
                    gapStartMs = 0L,
                    gapEndMs = first.time,
                    isIntro = true,
                    beforeLineIndex = 0,
                ),
            )
        }
        var lastEndMs: Long? = null
        singable.forEachIndexed { idx, entry ->
            val next = singable.getOrNull(idx + 1)
            val computedEndMs = LyricsUtils.getLineEndTime(entry, next, LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS)
            val endMs =
                maxOf(
                    entry.endTime?.takeIf { it > entry.time } ?: 0L,
                    computedEndMs,
                ).coerceAtLeast(entry.time + 1L)
            val prevEnd = lastEndMs
            if (hasTiming && prevEnd != null && entry.time - prevEnd >= STAGE_INTERLUDE_DOTS_MIN_MS) {
                val gapStartMs = prevEnd + 250L
                val gapEndMs = (entry.time - 200L).coerceAtLeast(prevEnd + 300L)
                if (gapEndMs - gapStartMs >= 500L) {
                    add(
                        SplitLyricsRow.Dots(
                            key = "gap_dots_$idx",
                            gapStartMs = gapStartMs,
                            gapEndMs = gapEndMs,
                            isIntro = false,
                            beforeLineIndex = idx,
                        ),
                    )
                }
            }
            val realWords =
                entry.words
                    ?.any { !it.isBackground && !it.isLineTimed && it.endTime > it.startTime } == true
            val bgText =
                entry.backgroundText
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?.let { raw -> if (raw.startsWith("(") && raw.endsWith(")")) raw else "($raw)" }
            add(
                SplitLyricsRow.Line(
                    key = "line_${idx}_${entry.time}",
                    entry = entry,
                    lineIndex = idx,
                    endMs = endMs,
                    hasRealWordTiming = realWords,
                    backgroundLine = bgText,
                ),
            )
            lastEndMs = maxOf(prevEnd ?: 0L, endMs)
        }
    }
}

internal fun resolveSplitRowAtPosition(
    rows: List<SplitLyricsRow>,
    lineRows: List<SplitLyricsRow.Line>,
    posMs: Long,
): Triple<Int, Int, Int> {
    if (lineRows.isEmpty()) return Triple(-1, 0, 0)
    // Prefer an actively singing line over any overlapping instrumental-dots gap so duet or
    // slightly overlapping word-synced karaoke entries can never trap the highlight on dots.
    val activeLine =
        lineRows.lastOrNull { line ->
            posMs >= line.entry.time && posMs < line.endMs
        }
    if (activeLine != null) {
        val rowIndex = rows.indexOfFirst { it is SplitLyricsRow.Line && it.lineIndex == activeLine.lineIndex }.coerceAtLeast(0)
        return Triple(activeLine.lineIndex, activeLine.lineIndex, rowIndex)
    }
    val activeDotIndex =
        rows.indexOfFirst { row ->
            row is SplitLyricsRow.Dots && posMs >= row.gapStartMs && posMs < row.gapEndMs
        }
    if (activeDotIndex >= 0) {
        val dot = rows[activeDotIndex] as SplitLyricsRow.Dots
        return Triple(-1, dot.beforeLineIndex, activeDotIndex)
    }
    val firstStart = lineRows.minOf { it.entry.time }
    if (posMs < firstStart) {
        return Triple(-1, 0, 0)
    }
    var current = lineRows.first().lineIndex
    var currentTime = Long.MIN_VALUE
    for (line in lineRows) {
        if (line.entry.time <= posMs && line.entry.time >= currentTime) {
            current = line.lineIndex
            currentTime = line.entry.time
        }
    }
    val rowIndex = rows.indexOfFirst { it is SplitLyricsRow.Line && it.lineIndex == current }.coerceAtLeast(0)
    return Triple(current, current, rowIndex)
}

/**
 * Apple Music-style split lyrics pane: strictly pure white heavy typography, three breathing dots
 * for intros and instrumental breaks, staggered damped-spring wave scrolling via [LyricsScrollShifter],
 * scale-based active focus (zero font-size relayout snaps), liquid word-by-word wipe via
 * [WordLevelLyrics], and softly blurred resting lines that clear smoothly while manually scrolling.
 */
@Composable
private fun StageSplitLyrics(
    lyrics: List<LyricsEntry>,
    positionState: State<Long>,
    isPlaying: Boolean,
    isPlaybackLoading: Boolean,
    songId: String?,
    textShadow: Shadow?,
    showTranslations: Boolean,
    canSeek: Boolean,
    onSeek: (Long) -> Unit,
    fontSizeSp: Float = 36f,
    lineHeightSp: Float = 43f,
    backgroundFontSizeSp: Float = 21f,
    backgroundLineHeightSp: Float = 27f,
    translationFontSizeSp: Float = 19f,
    translationLineHeightSp: Float = 25f,
    lineSpacing: Dp = 24.dp,
    horizontalStartPadding: Dp = 14.dp,
    horizontalEndPadding: Dp? = null,
    topAnchorFraction: Float = 0.10f,
    topPadFraction: Float = 0.14f,
    bottomPadFraction: Float = 0.62f,
) {
    val hasTiming = remember(lyrics) { LyricsUtils.hasPlaybackTiming(lyrics) }
    val rows = remember(lyrics, hasTiming) { buildSplitLyricsRows(lyrics, hasTiming) }
    val lineRows = remember(rows) { rows.filterIsInstance<SplitLyricsRow.Line>() }
    val lyricsStructureKey = remember(rows) { splitLyricsStructureKey(rows) }
    val linesBefore = remember(rows.size) { IntArray(rows.size + 1) { it } }
    val listState = rememberLazyListState()
    val scrollShifter = remember(songId) { LyricsScrollShifter() }
    val scrollCaptureFlag = remember(songId) { StageScrollCaptureFlag() }
    LaunchedEffect(scrollShifter) { scrollShifter.runClock() }
    val textMeasurer = rememberTextMeasurer()
    val bodyStyle = MaterialTheme.typography.bodyLarge
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    val isPlayingNow by rememberUpdatedState(isPlaying)
    val isPlaybackLoadingNow by rememberUpdatedState(isPlaybackLoading)
    var manualScrolling by remember(songId) { mutableStateOf(false) }
    var hasInitialSnap by remember(songId) { mutableStateOf(false) }
    var lastScrolledRowIndex by remember(songId) { mutableIntStateOf(-1) }
    var seekSnapTick by remember(songId) { mutableIntStateOf(0) }
    LaunchedEffect(songId, positionState) {
        var previousPos = positionState.value
        snapshotFlow { positionState.value }.collect { currentPos ->
            if (isStagePositionSeekJump(previousPos, currentPos)) {
                manualScrolling = false
                seekSnapTick++
            }
            previousPos = currentPos
        }
    }
    LaunchedEffect(isDragged) {
        if (isDragged) {
            manualScrolling = true
        } else if (manualScrolling) {
            delay(STAGE_MANUAL_SCROLL_RESUME_MS)
            manualScrolling = false
        }
    }
    val nativeBlurAvailable = remember { supportsNativeBlur() }
    val highlightState by remember(rows, lineRows, hasTiming, positionState) {
        derivedStateOf {
            if (!hasTiming || lineRows.isEmpty()) {
                Triple(-1, -1, 0)
            } else {
                val pos = positionState.value
                val lead = if (isPlayingNow && !isPlaybackLoadingNow && pos > 0L) STAGE_HIGHLIGHT_LOOK_AHEAD_MS else 0L
                resolveSplitRowAtPosition(rows, lineRows, pos + lead)
            }
        }
    }
    val scrollTargetRowIndex by remember(rows, lineRows, hasTiming, positionState) {
        derivedStateOf {
            if (!hasTiming || lineRows.isEmpty()) {
                0
            } else {
                val pos = positionState.value
                val lead = if (isPlayingNow && !isPlaybackLoadingNow && pos > 0L) STAGE_SCROLL_LOOK_AHEAD_MS else 0L
                resolveSplitRowAtPosition(rows, lineRows, pos + lead).third
            }
        }
    }
    val (activeLineIndex, anchorLineIndex, _) = highlightState
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val topPad = (maxHeight * topPadFraction).coerceIn(28.dp, 160.dp)
        val topAnchorPx = with(density) { (maxHeight * topAnchorFraction).roundToPx() }
        val bottomPad = (maxHeight * bottomPadFraction).coerceAtLeast(160.dp)
        val hasViewportHeight = maxHeight > 0.dp
        LaunchedEffect(songId, lyricsStructureKey, hasViewportHeight, topAnchorPx) {
            if (rows.isNotEmpty() && hasViewportHeight) {
                val initialRow = scrollTargetRowIndex.coerceIn(0, rows.lastIndex)
                manualScrolling = false
                scrollShifter.suppress(0L)
                listState.scrollToItem(initialRow, if (initialRow == 0) 0 else -topAnchorPx)
                lastScrolledRowIndex = initialRow
                hasInitialSnap = true
            }
        }
        LaunchedEffect(scrollTargetRowIndex, seekSnapTick, manualScrolling, isDragged, hasTiming, hasInitialSnap, rows.size) {
            if (!hasInitialSnap || !hasTiming || manualScrolling || isDragged || rows.isEmpty()) {
                return@LaunchedEffect
            }
            val clamped = scrollTargetRowIndex.coerceIn(0, rows.lastIndex)
            val anchorOffset = if (clamped == 0) 0 else topAnchorPx
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            val targetInfo = visibleItems.firstOrNull { it.index == clamped }
            val previousRow = lastScrolledRowIndex
            val isFarJump = targetInfo == null || (previousRow >= 0 && abs(clamped - previousRow) > 5)
            runCatching {
                if (targetInfo != null) {
                    val deltaPx = (targetInfo.offset - anchorOffset).toFloat()
                    if (abs(deltaPx) > 1f) {
                        val scrollingDown =
                            if (previousRow >= 0 && clamped != previousRow) {
                                clamped > previousRow
                            } else {
                                deltaPx >= 0f
                            }
                        val gapT =
                            (rows.getOrNull(clamped) as? SplitLyricsRow.Line)
                                ?.takeIf { it.lineIndex > 0 }
                                ?.let { line ->
                                    val prevEnd = lineRows[line.lineIndex - 1].endMs
                                    val gap = (line.entry.time - prevEnd).coerceIn(0L, STAGE_GAP_SPRING_WINDOW_MS)
                                    gap.toFloat() / STAGE_GAP_SPRING_WINDOW_MS.toFloat()
                                }
                        val durationMs =
                            if (isFarJump) {
                                400L
                            } else if (gapT != null) {
                                (460L + (gapT * 120f).toLong()).coerceIn(460L, 580L)
                            } else {
                                500L
                            }
                        val zeta =
                            if (isFarJump || abs(deltaPx) > viewportHeightPx * 0.5f) {
                                SPRING_ZETA_TIGHT_GAP
                            } else if (gapT != null) {
                                resolveDynamicSpringZeta(gapT).coerceAtLeast(0.82f)
                            } else {
                                SPRING_ZETA_DEFAULT.coerceAtLeast(0.82f)
                            }
                        val firstVis = visibleItems.firstOrNull { it.offset + it.size > 0 }?.index ?: clamped
                        val lastVis = visibleItems.lastOrNull { it.offset < viewportHeightPx }?.index ?: clamped
                        val refIndex =
                            when {
                                isFarJump -> clamped
                                scrollingDown -> maxOf(firstVis, clamped - 3)
                                else -> minOf(lastVis, clamped + 3)
                            }
                        val stagger =
                            LyricsScrollStagger(
                                scrollingDown = scrollingDown,
                                referenceIndex = refIndex,
                                staggerAfterIndex = refIndex,
                                durationMs = durationMs,
                                delayIncrementMs = if (isFarJump) 30f else durationMs * STAGE_STAGGER_DELAY_RATIO,
                                linesBefore = linesBefore,
                                zeta = zeta,
                                maxSteps = if (isFarJump) 6 else 10,
                            )
                        scrollShifter.clearSuppression()
                        scrollShifter.beginStaging()
                        scrollCaptureFlag.active = true
                        var scrolledPx = 0f
                        try {
                            scrolledPx = listState.scrollBy(deltaPx)
                            if (!scrollShifter.hasAnyStaged && abs(scrolledPx) > 1f) {
                                withFrameNanos { }
                            }
                        } finally {
                            scrollCaptureFlag.active = false
                            scrollShifter.arm(stagger)
                            scrollShifter.commitStaged(enteringFallbackDeltaPx = scrolledPx)
                        }
                    }
                } else {
                    val movingDown = previousRow < 0 || clamped >= previousRow
                    scrollShifter.suppress(LYRICS_FORCED_SCROLL_MS.toLong())
                    listState.scrollToItem(clamped, if (clamped == 0) 0 else -topAnchorPx)
                    withFrameNanos { }
                    val leadPx = (if (movingDown) 1f else -1f) * (viewportHeightPx * 0.28f)
                    val rewound = listState.scrollBy(-leadPx)
                    if (abs(rewound) > 1f) {
                        listState.animateScrollBy(
                            -rewound,
                            tween(durationMillis = LYRICS_FORCED_SCROLL_MS, easing = LyPlusScrollEasing),
                        )
                    }
                }
            }
            lastScrolledRowIndex = clamped
        }
        val splitEndPadding = horizontalEndPadding ?: if (Settings.shared.vocalControlEnabled) 44.dp else 20.dp
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = topPad, bottom = bottomPad, start = horizontalStartPadding, end = splitEndPadding),
            verticalArrangement = Arrangement.spacedBy(lineSpacing),
            modifier =
                Modifier
                    .fillMaxSize()
                    .fadingEdge(top = 48.dp, bottom = 108.dp),
        ) {
            itemsIndexed(rows, key = { _, row -> "${songId.orEmpty()}_${row.key}" }) { rowIndex, row ->
                val itemKey = "${songId.orEmpty()}_${row.key}"
                val flip = remember(itemKey) { LyricsItemFlip() }
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onPlaced { coordinates ->
                                val itemTop = coordinates.positionInParent().y
                                when {
                                    manualScrolling || isDragged || !hasTiming -> {
                                        scrollShifter.onPlacedWhileScrolling(
                                            flip = flip,
                                            index = rowIndex,
                                            top = itemTop,
                                        )
                                    }

                                    scrollCaptureFlag.active -> {
                                        scrollShifter.onPlaced(
                                            flip = flip,
                                            index = rowIndex,
                                            top = itemTop,
                                            enabled = true,
                                        )
                                    }

                                    else -> {
                                        scrollShifter.trackPositionWithoutFlip(
                                            flip = flip,
                                            index = rowIndex,
                                            top = itemTop,
                                        )
                                    }
                                }
                            }.graphicsLayer {
                                translationY = scrollShifter.translationFor(flip)
                            },
                ) {
                    when (row) {
                        is SplitLyricsRow.Dots -> {
                            val inGap by remember(row.gapStartMs, row.gapEndMs, positionState) {
                                derivedStateOf {
                                    val pos = positionState.value
                                    pos >= row.gapStartMs && pos < row.gapEndMs
                                }
                            }
                            val showDots = inGap || (row.isIntro && activeLineIndex <= 0)
                            val dotsAlphaState =
                                animateFloatAsState(
                                    targetValue =
                                        when {
                                            inGap -> 1f
                                            row.isIntro && activeLineIndex <= 0 -> 0.34f
                                            else -> 0f
                                        },
                                    animationSpec = tween(durationMillis = 440, easing = LyPlusScrollEasing),
                                    label = "SplitDotsAlpha",
                                )
                            val dotsScaleState =
                                animateFloatAsState(
                                    targetValue = if (inGap) 1f else 0.86f,
                                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 210f),
                                    label = "SplitDotsScale",
                                )
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showDots,
                                enter =
                                    expandVertically(
                                        animationSpec = tween(durationMillis = 440, easing = LyPlusScrollEasing),
                                        expandFrom = Alignment.Top,
                                    ) + fadeIn(tween(durationMillis = 380, easing = LyPlusScrollEasing)),
                                exit =
                                    shrinkVertically(
                                        animationSpec = tween(durationMillis = 380, easing = LyPlusScrollEasing),
                                        shrinkTowards = Alignment.Top,
                                    ) + fadeOut(tween(durationMillis = 260, easing = LyPlusScrollEasing)),
                            ) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp, bottom = 2.dp)
                                            .graphicsLayer {
                                                alpha = dotsAlphaState.value
                                                val scale = dotsScaleState.value
                                                scaleX = scale
                                                scaleY = scale
                                                transformOrigin = TransformOrigin(0f, 0.5f)
                                            },
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    LyricsThreeDotsIndicator(
                                        progress = {
                                            val span = (row.gapEndMs - row.gapStartMs).coerceAtLeast(1L)
                                            ((positionState.value - row.gapStartMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                                        },
                                        isPlaying = isPlaying && inGap,
                                        color = Color.White,
                                        dotSize = 12.dp,
                                        dotSpacing = 10.dp,
                                    )
                                }
                            }
                        }

                        is SplitLyricsRow.Line -> {
                            val isActive = hasTiming && row.lineIndex == activeLineIndex
                            val isActiveNow by rememberUpdatedState(isActive)
                            val distance =
                                when {
                                    !hasTiming -> 0
                                    isActive -> 0
                                    anchorLineIndex >= 0 -> abs(row.lineIndex - anchorLineIndex).coerceAtLeast(1)
                                    else -> 1
                                }
                            val inGapPreview = hasTiming && activeLineIndex < 0 && row.lineIndex == anchorLineIndex
                            val targetAlpha =
                                when {
                                    !hasTiming -> 0.94f
                                    isActive -> 1f
                                    manualScrolling -> 0.64f
                                    inGapPreview -> 0.48f
                                    distance == 1 -> 0.40f
                                    distance == 2 -> 0.31f
                                    distance == 3 -> 0.23f
                                    else -> 0.16f
                                }
                            val targetScale =
                                when {
                                    !hasTiming || isActive -> 1f
                                    manualScrolling -> 0.94f
                                    inGapPreview -> 0.94f
                                    distance == 1 -> 0.93f
                                    distance == 2 -> 0.89f
                                    distance == 3 -> 0.86f
                                    else -> 0.83f
                                }
                            val targetBlur =
                                when {
                                    !nativeBlurAvailable || !hasTiming || isActive || manualScrolling -> 0.dp
                                    inGapPreview -> 0.9.dp
                                    distance == 1 -> 1.5.dp
                                    distance == 2 -> 2.8.dp
                                    distance == 3 -> 4.1.dp
                                    else -> 5.4.dp
                                }
                            val lineAlphaState =
                                animateFloatAsState(
                                    targetValue = targetAlpha,
                                    animationSpec = tween(durationMillis = 480, easing = LyPlusScrollEasing),
                                    label = "SplitLineAlpha",
                                )
                            val lineScaleState =
                                animateFloatAsState(
                                    targetValue = targetScale,
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 185f),
                                    label = "SplitLineScale",
                                )
                            val activeLiftState =
                                animateDpAsState(
                                    targetValue = if (isActive) (-1.5).dp else 0.dp,
                                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 185f),
                                    label = "SplitLineLift",
                                )
                            val lineBlurState =
                                animateDpAsState(
                                    targetValue = targetBlur,
                                    animationSpec = tween(durationMillis = 540, easing = LyPlusScrollEasing),
                                    label = "SplitLineBlur",
                                )
                            val lineBlurCache = remember { LyricsBlurEffectCache() }
                            val isRtl = remember(row.entry.text) { isRtlText(row.entry.text) }
                            val hasJoining = remember(row.entry.text) { isJoiningScript(row.entry.text) }
                            val visualAlignment = if (isRtl) TextAlign.Right else TextAlign.Left
                            val pivotX = if (isRtl) 1f else 0f
                            val mainStyle =
                                remember(isRtl, hasJoining, visualAlignment, bodyStyle, fontSizeSp, lineHeightSp) {
                                    TextStyle(
                                        fontSize = fontSizeSp.sp,
                                        lineHeight = lineHeightSp.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = if (hasJoining) 0.sp else (-0.6).sp,
                                        textAlign = visualAlignment,
                                        textDirection = if (isRtl) TextDirection.ContentOrRtl else TextDirection.ContentOrLtr,
                                        fontFamily = bodyStyle.fontFamily,
                                        localeList = bodyStyle.localeList,
                                        fontFeatureSettings = "liga 0",
                                        textMotion = TextMotion.Animated,
                                        lineHeightStyle =
                                            LineHeightStyle(
                                                alignment = LineHeightStyle.Alignment.Center,
                                                trim = LineHeightStyle.Trim.Both,
                                            ),
                                    )
                                }
                            val timedWords =
                                remember(row.hasRealWordTiming, row.entry.words) {
                                    if (!row.hasRealWordTiming) {
                                        emptyList()
                                    } else {
                                        row.entry.words
                                            ?.filter { !it.isBackground && !it.isLineTimed && it.endTime > it.startTime }
                                            .orEmpty()
                                    }
                                }
                            val useWordWipe = hasTiming && timedWords.isNotEmpty()
                            Column(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .then(
                                            if (canSeek && hasTiming) {
                                                Modifier.clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null,
                                                ) {
                                                    manualScrolling = false
                                                    onSeek(row.entry.time)
                                                }
                                            } else {
                                                Modifier
                                            },
                                        ).graphicsLayer {
                                            val scale = lineScaleState.value
                                            scaleX = scale
                                            scaleY = scale
                                            transformOrigin = TransformOrigin(pivotX, 0.5f)
                                            translationY = activeLiftState.value.toPx()
                                            renderEffect = lineBlurCache.resolve(lineBlurState.value.toPx())
                                        },
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = if (isRtl) Alignment.End else Alignment.Start,
                            ) {
                                if (useWordWipe) {
                                    val lineColorProvider: () -> Color =
                                        remember(lineAlphaState) {
                                            {
                                                val a = if (isActiveNow) STAGE_UNLIT_WORD_ALPHA else lineAlphaState.value
                                                Color.White.copy(alpha = a)
                                            }
                                        }
                                    WordLevelLyrics(
                                        mainText = row.entry.text,
                                        words = timedWords,
                                        isActiveLine = isActive,
                                        positionProvider = { positionState.value },
                                        adjustedEndTimeMs = row.endMs,
                                        lyricStyle = mainStyle,
                                        lineColor = lineColorProvider,
                                        expressiveAccent = Color.White,
                                        isBackground = false,
                                        focusedAlpha = { STAGE_UNLIT_WORD_ALPHA },
                                        alignment = visualAlignment,
                                        textMeasurer = textMeasurer,
                                        isPlaying = isPlaying,
                                        animationStyle = LyricsAnimationStyle.APPLE,
                                        showSyllableRomanization = false,
                                        prewarmMasks = isActive || distance <= 1,
                                    )
                                } else {
                                    val plainStyle =
                                        remember(mainStyle, textShadow) {
                                            mainStyle.copy(shadow = textShadow)
                                        }
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .graphicsLayer {
                                                    alpha = lineAlphaState.value
                                                    compositingStrategy =
                                                        if (hasJoining) {
                                                            CompositingStrategy.Offscreen
                                                        } else {
                                                            CompositingStrategy.Auto
                                                        }
                                                },
                                    ) {
                                        Text(
                                            text = row.entry.text,
                                            style = plainStyle,
                                            color = Color.White,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                if (row.backgroundLine != null) {
                                    val bgBlurState =
                                        animateDpAsState(
                                            targetValue = if (nativeBlurAvailable && isActive && !manualScrolling) 1.1.dp else 0.dp,
                                            animationSpec = tween(durationMillis = 480, easing = LyPlusScrollEasing),
                                            label = "SplitBgBlur",
                                        )
                                    val bgBlurCache = remember { LyricsBlurEffectCache() }
                                    val bgAlphaState =
                                        animateFloatAsState(
                                            targetValue = if (isActive) 0.46f else (targetAlpha * 0.88f),
                                            animationSpec = tween(durationMillis = 480, easing = LyPlusScrollEasing),
                                            label = "SplitBgAlpha",
                                        )
                                    Text(
                                        text = row.backgroundLine,
                                        style =
                                            TextStyle(
                                                fontSize = backgroundFontSizeSp.sp,
                                                lineHeight = backgroundLineHeightSp.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.3).sp,
                                                textMotion = TextMotion.Animated,
                                            ),
                                        color = Color.White,
                                        modifier =
                                            Modifier.graphicsLayer {
                                                alpha = bgAlphaState.value
                                                renderEffect = bgBlurCache.resolve(bgBlurState.value.toPx())
                                            },
                                    )
                                }
                                val translation =
                                    if (showTranslations) {
                                        row.entry.translatedText?.takeIf { it.isNotBlank() }
                                    } else {
                                        null
                                    }
                                if (translation != null) {
                                    val translationAlphaState =
                                        animateFloatAsState(
                                            targetValue = if (isActive) 0.76f else (targetAlpha * 0.82f),
                                            animationSpec = tween(durationMillis = 480, easing = LyPlusScrollEasing),
                                            label = "SplitTranslationAlpha",
                                        )
                                    Text(
                                        text = translation,
                                        style =
                                            TextStyle(
                                                fontSize = translationFontSizeSp.sp,
                                                lineHeight = translationLineHeightSp.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                textMotion = TextMotion.Animated,
                                            ),
                                        color = Color.White,
                                        modifier = Modifier.graphicsLayer { alpha = translationAlphaState.value },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Apple Music-style queue + autoplay overlay hosted directly on top of the expanded lyrics pane:
 * top grabber, 4 rounded pill toggles (Shuffle / Repeat / Autoplay ∞ / AutoMix), and a transparent
 * white-ink QueueScreen layered over the blurred artwork backdrop.
 */
@Composable
private fun StageQueueOverlayPane(
    viewModel: PlayerViewModel,
    uiState: PlayerViewModel.PlayerUiState,
    accentColor: Color,
    onAccentColor: Color,
    queueContent: @Composable (Modifier) -> Unit,
    onClose: () -> Unit,
    showCloseButton: Boolean,
    modifier: Modifier = Modifier,
    showGrabber: Boolean = true,
) {
    var autoLoadMore by Settings.shared::autoLoadMore
    var autoMixEnabled by Settings.shared::autoMixEnabled
    var showAutoMixDisabledDialog by remember { mutableStateOf(false) }
    val shuffleDesc = stringResource(Res.string.shuffle)
    val repeatDesc =
        stringResource(
            when (uiState.repeatMode) {
                1 -> Res.string.repeat_mode_one
                2 -> Res.string.repeat_mode_all
                else -> Res.string.repeat_mode_off
            },
        )
    val autoPlayDesc = stringResource(Res.string.auto_load_more)
    val autoMixDesc = stringResource(Res.string.automix)
    val baseScheme = MaterialTheme.colorScheme
    val overlayColorScheme =
        remember(baseScheme, accentColor, onAccentColor) {
            baseScheme.copy(
                primary = accentColor,
                onPrimary = onAccentColor,
                primaryContainer = accentColor.copy(alpha = 0.28f),
                onPrimaryContainer = Color.White,
                secondary = Color.White.copy(alpha = 0.68f),
                onSecondary = Color.White,
                background = Color.Transparent,
                onBackground = Color.White,
                surface = Color.Transparent,
                onSurface = Color.White,
                surfaceVariant = Color.White.copy(alpha = 0.14f),
                onSurfaceVariant = Color.White.copy(alpha = 0.66f),
                surfaceContainer = Color.Transparent,
                surfaceContainerLowest = Color.Transparent,
                surfaceContainerLow = Color.Transparent,
                surfaceContainerHigh = Color.White.copy(alpha = 0.10f),
                surfaceContainerHighest = Color.White.copy(alpha = 0.16f),
                outline = Color.White.copy(alpha = 0.28f),
                outlineVariant = Color.White.copy(alpha = 0.16f),
            )
        }
    Column(
        modifier =
            modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showGrabber || showCloseButton) {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (showGrabber) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.42f)),
                    )
                }
                if (showCloseButton) {
                    StageCircleButton(
                        icon = MetrolistIcons.Default.Close,
                        contentDescription = stringResource(Res.string.close),
                        size = 36.dp,
                        iconSize = 18.dp,
                        onClick = onClose,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageQueueTogglePill(
                active = uiState.isShuffleOn,
                contentDescription = shuffleDesc,
                onClick = { viewModel.toggleShuffle() },
                modifier = Modifier.weight(1f),
            ) { tint ->
                Icon(
                    imageVector = MetrolistIcons.Rounded.Shuffle,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            StageQueueTogglePill(
                active = uiState.repeatMode != 0,
                contentDescription = repeatDesc,
                onClick = { viewModel.toggleRepeat() },
                modifier = Modifier.weight(1f),
            ) { tint ->
                Icon(
                    imageVector = if (uiState.repeatMode == 1) MetrolistIcons.Rounded.RepeatOne else MetrolistIcons.Rounded.Repeat,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
            }
            StageQueueTogglePill(
                active = autoLoadMore,
                contentDescription = autoPlayDesc,
                onClick = { autoLoadMore = !autoLoadMore },
                modifier = Modifier.weight(1f),
            ) { tint ->
                AutoplayInfinityGlyph(color = tint, modifier = Modifier.size(width = 22.dp, height = 13.dp))
            }
            StageQueueTogglePill(
                active = autoMixEnabled,
                contentDescription = autoMixDesc,
                onClick = {
                    if (autoMixEnabled) {
                        autoMixEnabled = false
                    } else {
                        showAutoMixDisabledDialog = true
                    }
                },
                accentBorder = if (autoMixEnabled) accentColor else null,
                modifier = Modifier.weight(1f),
            ) { tint ->
                AutoMixDiscsGlyph(color = tint, modifier = Modifier.size(width = 22.dp, height = 14.dp))
            }
        }
        MaterialTheme(colorScheme = overlayColorScheme) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                queueContent(Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
    if (showAutoMixDisabledDialog) {
        AlertDialog(
            onDismissRequest = { showAutoMixDisabledDialog = false },
            title = { Text(text = autoMixDesc) },
            text = { Text(text = stringResource(Res.string.automix_enable_in_settings_message)) },
            confirmButton = {
                TextButton(onClick = { showAutoMixDisabledDialog = false }) {
                    Text(text = stringResource(Res.string.ok))
                }
            },
        )
    }
}

@Composable
private fun StageQueueTogglePill(
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentBorder: Color? = null,
    icon: @Composable (Color) -> Unit,
) {
    val container =
        if (active) {
            Color.White.copy(alpha = 0.86f)
        } else {
            Color.White.copy(alpha = 0.16f)
        }
    val tint = if (active) Color(0xFF1A1C21) else Color.White
    val borderMod =
        if (accentBorder != null) {
            Modifier.border(width = 4.dp, color = accentBorder.copy(alpha = 0.72f), shape = CircleShape)
        } else {
            Modifier
        }
    Box(
        modifier =
            modifier
                .height(42.dp)
                .clip(CircleShape)
                .background(container)
                .then(borderMod)
                .semantics {
                    this.contentDescription = contentDescription
                    this.selected = active
                }.clickable(role = Role.Switch, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon(tint)
    }
}

@Composable
private fun AutoplayInfinityGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cy = h / 2f
        val stroke = 2.dp.toPx()
        val pad = stroke / 2f
        val leftX = pad
        val rightX = w - pad
        val cx = w / 2f
        val topY = pad
        val bottomY = h - pad
        val path =
            Path().apply {
                moveTo(cx, cy)
                cubicTo(cx - w * 0.16f, topY, leftX, topY, leftX, cy)
                cubicTo(leftX, bottomY, cx - w * 0.16f, bottomY, cx, cy)
                cubicTo(cx + w * 0.16f, topY, rightX, topY, rightX, cy)
                cubicTo(rightX, bottomY, cx + w * 0.16f, bottomY, cx, cy)
                close()
            }
        drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun AutoMixDiscsGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val r = (size.height * 0.42f).coerceAtMost(size.width * 0.28f)
        val cx = size.width / 2f
        val cy = size.height / 2f
        val offset = r * 0.68f
        val hole = r * 0.28f
        val ringStroke = (r - hole).coerceAtLeast(1.dp.toPx())
        val midR = hole + ringStroke / 2f
        drawCircle(color = color.copy(alpha = 0.72f), radius = midR, center = Offset(cx - offset, cy), style = Stroke(ringStroke))
        drawCircle(color = color, radius = midR, center = Offset(cx + offset, cy), style = Stroke(ringStroke))
    }
}

/** The stage's only chrome: two centred rows of circular controls over the artwork. */
@Composable
private fun StageControlCluster(
    viewModel: PlayerViewModel,
    isPlaying: Boolean,
    isPlaybackLoading: Boolean,
    isLive: Boolean,
    canControlPlayback: Boolean,
    canSeek: Boolean,
    accentColor: Color,
    compact: Boolean,
    playPauseFocusRequester: FocusRequester,
    videoModeActive: Boolean,
    translateActive: Boolean,
    isTranslating: Boolean,
    onToggleTranslations: () -> Unit,
    onToggleVideo: (() -> Unit)?,
    onOpenQueue: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    onShowAutoMixEditor: (() -> Unit)?,
    isAutoMixing: Boolean = false,
    onExitStage: () -> Unit,
) {
    val onLight = LocalStageOnLight.current
    val circle = if (compact) 40.dp else 48.dp
    val glyph = if (compact) 18.dp else 22.dp
    val playSize = if (compact) 52.dp else 62.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            StageCircleButton(
                icon = MetrolistIcons.Rounded.SkipPrevious,
                contentDescription = stringResource(Res.string.previous),
                size = circle,
                iconSize = glyph,
                enabled = canControlPlayback,
                onClick = { viewModel.previous() },
            )
            Box(
                modifier =
                    Modifier
                        .size(playSize)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .focusRequester(playPauseFocusRequester)
                        .clickable(enabled = canControlPlayback) { viewModel.togglePlayPause() },
                contentAlignment = Alignment.Center,
            ) {
                if (isPlaybackLoading) {
                    LoadingIndicator(color = Color.White, modifier = Modifier.size(playSize * 0.45f))
                } else {
                    Icon(
                        imageVector = if (isPlaying) MetrolistIcons.Filled.Pause else MetrolistIcons.Filled.PlayArrow,
                        contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                        modifier = Modifier.size(playSize * 0.42f),
                        tint = Color.White,
                    )
                }
            }
            StageCircleButton(
                icon = MetrolistIcons.Rounded.SkipNext,
                contentDescription = stringResource(Res.string.next),
                size = circle,
                iconSize = glyph,
                enabled = canControlPlayback,
                onClick = { viewModel.next() },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            StageCircleButton(
                icon = MetrolistIcons.Outlined.Translate,
                contentDescription = stringResource(Res.string.lyrics_show_translations),
                size = circle,
                iconSize = glyph,
                active = translateActive,
                isLoading = isTranslating,
                onClick = onToggleTranslations,
            )
            StageCircleButton(
                icon = MetrolistIcons.AutoMirrored.Rounded.QueueMusic,
                contentDescription = stringResource(Res.string.queue),
                size = circle,
                iconSize = glyph,
                onClick = onOpenQueue,
            )
            if (onShowAutoMixEditor != null && Settings.shared.autoMixEnabled) {
                StageCircleButton(
                    icon = MetrolistIcons.Outlined.AutoAwesome,
                    contentDescription = stringResource(Res.string.automix),
                    size = circle,
                    iconSize = glyph,
                    active = isAutoMixing,
                    onClick = onShowAutoMixEditor,
                )
            }
            StageCircleButton(
                icon = MetrolistIcons.Default.Close,
                contentDescription = stringResource(Res.string.close),
                size = circle,
                iconSize = glyph,
                onClick = onExitStage,
            )
        }
    }
}

@Composable
private fun StageCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    size: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    active: Boolean = false,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    overlayText: String? = null,
    iconModifier: Modifier = Modifier,
) {
    val onLight = LocalStageOnLight.current
    val ink = if (onLight) Color(0xFF1A1C21) else Color.White
    val resolvedTint = if (tint == Color.White) ink else tint
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    if (onLight) {
                        Color.Black.copy(alpha = if (active) 0.16f else 0.07f)
                    } else {
                        Color.White.copy(alpha = if (active) 0.24f else 0.10f)
                    },
                ).clickable(enabled = enabled && !isLoading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            LoadingIndicator(
                color = resolvedTint,
                modifier = Modifier.size(iconSize),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = iconModifier.size(iconSize),
                tint = resolvedTint.copy(alpha = if (enabled) 1f else 0.4f),
            )
        }
        if (overlayText != null) {
            Text(
                text = overlayText,
                style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                color = resolvedTint.copy(alpha = if (enabled) 1f else 0.4f),
            )
        }
    }
}

@Composable
private fun StagePillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
) {
    val onLight = LocalStageOnLight.current
    Box(
        modifier =
            modifier
                .height(height)
                .clip(CircleShape)
                .background(if (onLight) Color.Black.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.10f))
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            color = if (onLight) Color(0xFF1A1C21) else Color.White,
        )
    }
}

/** Key that changes whenever a new lyric word (or line) starts, so the glow can pulse with it. */
@Composable
internal fun rememberLyricsPulseKey(
    viewModel: PlayerViewModel,
    lyrics: List<LyricsEntry>,
    timingOffsetMs: Int,
    isPlaying: Boolean,
    songId: String?,
    isCasting: Boolean,
    isBuffering: Boolean,
    active: Boolean,
): State<Int> {
    val playbackSpeed = viewModel.playbackSpeed.collectAsState().value
    val positionState =
        rememberCaptionLyricsPositionState(
            lyrics = lyrics,
            isPlaying = isPlaying,
            songId = songId,
            timingOffsetMs = timingOffsetMs,
            isCasting = isCasting,
            currentPositionFlow = viewModel.currentPosition,
            positionReader = viewModel::currentPositionMs,
            enabled = active,
            isBuffering = isBuffering,
            finalLineDurationMs = LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS,
            playbackSpeed = playbackSpeed,
        )
    return remember(lyrics, positionState) {
        derivedStateOf { stageWordKey(lyrics, positionState.value) }
    }
}

private const val WORD_KEY_STRIDE = 1000

private fun stageWordKey(
    lyrics: List<LyricsEntry>,
    positionMs: Long,
): Int {
    if (lyrics.isEmpty()) return 0
    val lineIndex = LyricsUtils.findCurrentLineIndex(lyrics, positionMs)
    val line = lyrics.getOrNull(lineIndex) ?: return 0
    val words = line.words
    if (words.isNullOrEmpty()) return (lineIndex + 1) * WORD_KEY_STRIDE
    var wordIndex = -1
    words.forEachIndexed { index, word ->
        if (!word.isBackground && !word.isLineTimed && (word.startTime * 1000).toLong() <= positionMs) {
            wordIndex = index
        }
    }
    if (wordIndex < 0) return (lineIndex + 1) * WORD_KEY_STRIDE
    return (lineIndex + 1) * WORD_KEY_STRIDE + wordIndex + 1
}

/** Lifts the artwork colour into a vivid accent; near-grey artwork keeps a neutral tone. */
private fun stageAccentColor(color: Color): Color {
    val red = color.red
    val green = color.green
    val blue = color.blue
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val delta = max - min
    val saturation = if (max == 0f) 0f else delta / max
    val hue =
        when {
            delta == 0f -> 0f
            max == red -> 60f * (((green - blue) / delta) % 6f)
            max == green -> 60f * (((blue - red) / delta) + 2f)
            else -> 60f * (((red - green) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
    val vividness = (saturation / 0.1f).coerceIn(0f, 1f)
    val targetSaturation = saturation + (saturation.coerceAtLeast(0.55f) - saturation) * vividness
    val targetValue = max + (max.coerceAtLeast(0.72f) - max) * vividness
    val chroma = targetValue * targetSaturation
    val second = chroma * (1f - abs((hue / 60f) % 2f - 1f))
    val match = targetValue - chroma
    val (redPrime, greenPrime, bluePrime) =
        when {
            hue < 60f -> Triple(chroma, second, 0f)
            hue < 120f -> Triple(second, chroma, 0f)
            hue < 180f -> Triple(0f, chroma, second)
            hue < 240f -> Triple(0f, second, chroma)
            hue < 300f -> Triple(second, 0f, chroma)
            else -> Triple(chroma, 0f, second)
        }
    return Color(redPrime + match, greenPrime + match, bluePrime + match)
}

private data class StageGrainDot(
    val position: Offset,
    val jitter: Float,
    val light: Boolean,
)

internal data class StageBackdropPalette(
    val baseTop: Color,
    val baseBottom: Color,
    val warmGlow: Color,
    val edgeTint: Color,
    val veilAlpha: Float,
    val warmGlowAlpha: Float,
    val edgeAlpha: Float,
    val splitExtraVeilAlpha: Float,
)

private val StageWarmNeutralTop = Color(0xFF6A6157)
private val StageWarmNeutralBottom = Color(0xFF4F4840)
private val StageWarmUndertone = Color(0xFF706558)
private val StageDeepUmber = Color(0xFF231E19)

/**
 * Normalizes an album colour into a warm, luminous mid-tone backdrop inspired by Apple Music's
 * expanded lyric room: dark covers lift gently out of dead black, bright covers soften into a
 * rich artwork-tinted veil so pure white lyrics keep crisp readability without muddy black slabs.
 */
internal fun resolveStageBackdropPalette(
    washColors: List<Color>,
    artworkLuminance: Float,
    motionBackgroundReady: Boolean,
): StageBackdropPalette {
    val rawPrimary = washColors.firstOrNull() ?: StageWarmNeutralTop
    val rawSecondary = washColors.getOrNull(1) ?: lerp(rawPrimary, StageWarmNeutralBottom, 0.45f)
    val baseTop = normalizeStageTone(rawPrimary, targetMinLum = 0.085f, targetMaxLum = 0.19f)
    val baseBottom = normalizeStageTone(rawSecondary, targetMinLum = 0.055f, targetMaxLum = 0.13f)
    val warmGlow = lerp(baseTop, Color(0xFF9C8F7F), 0.22f)
    val edgeTint = lerp(baseBottom, StageDeepUmber, 0.55f)
    val brightFactor = ((artworkLuminance - 0.38f) / 0.42f).coerceIn(0f, 1f)
    val veilAlpha =
        if (motionBackgroundReady) {
            lerp(0.28f, 0.54f, brightFactor)
        } else {
            lerp(0.32f, 0.56f, brightFactor)
        }
    return StageBackdropPalette(
        baseTop = baseTop,
        baseBottom = baseBottom,
        warmGlow = warmGlow,
        edgeTint = edgeTint,
        veilAlpha = veilAlpha,
        warmGlowAlpha = lerp(0.22f, 0.36f, brightFactor),
        edgeAlpha = lerp(0.18f, 0.10f, brightFactor),
        splitExtraVeilAlpha = lerp(0f, 0.16f, brightFactor),
    )
}

private fun normalizeStageTone(
    color: Color,
    targetMinLum: Float,
    targetMaxLum: Float,
): Color {
    val maxChannel = maxOf(color.red, color.green, color.blue)
    val minChannel = minOf(color.red, color.green, color.blue)
    val saturation = if (maxChannel > 0.001f) (maxChannel - minChannel) / maxChannel else 0f
    // Infuse a gentle warm undertone into near-neutral or dark greys while leaving vivid album hues authentic.
    val warmthBlend = lerp(0.26f, 0.12f, (saturation / 0.45f).coerceIn(0f, 1f))
    var tuned = lerp(color.copy(alpha = 1f), StageWarmUndertone, warmthBlend)
    val lum = tuned.luminance()
    if (lum < targetMinLum) {
        val lift = ((targetMinLum - lum) / (StageWarmNeutralTop.luminance() - lum).coerceAtLeast(0.08f)).coerceIn(0f, 0.85f)
        tuned = lerp(tuned, StageWarmNeutralTop, lift)
    } else if (lum > targetMaxLum) {
        val darken = ((lum - targetMaxLum) / (lum - StageDeepUmber.luminance()).coerceAtLeast(0.12f)).coerceIn(0f, 0.78f)
        tuned = lerp(tuned, lerp(tuned, StageDeepUmber, 0.85f), darken)
    }
    return tuned.copy(alpha = 1f)
}

/**
 * Lightweight preview of the pre-prepared next track's opening lyrics rendered during an active
 * AutoMix transition so outgoing lines glide smoothly into incoming lines without duplicating
 * scrolling list state or stalling audio handoff.
 */
@Composable
private fun StageIncomingLyricsPreview(
    entries: List<LyricsEntry>,
    incomingPositionMs: Long,
    incomingTitle: String?,
    incomingArtists: String?,
    showTranslations: Boolean,
    textShadow: Shadow,
    isPlaying: Boolean,
    centered: Boolean,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 30f,
    lineHeightSp: Float = 38f,
) {
    val previewLines =
        remember(entries, incomingPositionMs / 250L) {
            val singable = entries.filter(::stageIsSingable)
            val current = singable.indexOfLast { it.time <= incomingPositionMs }.coerceAtLeast(0)
            singable.drop(current).take(4)
        }
    val alignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    val textAlign = if (centered) TextAlign.Center else TextAlign.Start
    Column(
        modifier = modifier.padding(vertical = 24.dp),
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        if (previewLines.isNotEmpty()) {
            val firstTime = previewLines.first().time
            if (firstTime >= STAGE_INTRO_DOTS_MIN_MS && incomingPositionMs < firstTime) {
                LyricsThreeDotsIndicator(
                    progress = { (incomingPositionMs.toFloat() / firstTime).coerceIn(0f, 1f) },
                    isPlaying = isPlaying,
                    color = Color.White.copy(alpha = 0.85f),
                    dotSize = 11.dp,
                    dotSpacing = 9.dp,
                )
            }
            previewLines.forEachIndexed { index, entry ->
                val lineAlpha =
                    when (index) {
                        0 -> 0.92f
                        1 -> 0.56f
                        2 -> 0.36f
                        else -> 0.22f
                    }
                Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = entry.text,
                        style =
                            MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = if (centered) 28.sp else fontSizeSp.sp,
                                lineHeight = if (centered) 35.sp else lineHeightSp.sp,
                                shadow = textShadow,
                            ),
                        color = Color.White.copy(alpha = lineAlpha),
                        textAlign = textAlign,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val translation = entry.translatedText?.takeIf { showTranslations && it.isNotBlank() }
                    if (translation != null) {
                        Text(
                            text = translation,
                            style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    shadow = textShadow,
                                ),
                            color = Color.White.copy(alpha = lineAlpha * 0.78f),
                            textAlign = textAlign,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            LyricsThreeDotsIndicator(
                progress = { 0.35f },
                isPlaying = isPlaying,
                color = Color.White.copy(alpha = 0.85f),
                dotSize = 12.dp,
                dotSpacing = 10.dp,
            )
            if (!incomingTitle.isNullOrBlank()) {
                Text(
                    text = incomingTitle,
                    style =
                        MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = textShadow,
                        ),
                    color = Color.White.copy(alpha = 0.85f),
                    textAlign = textAlign,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!incomingArtists.isNullOrBlank()) {
                Text(
                    text = incomingArtists,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White.copy(alpha = 0.62f),
                    textAlign = textAlign,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
