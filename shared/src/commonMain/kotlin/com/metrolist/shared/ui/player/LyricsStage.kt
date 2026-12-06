/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.ambient_glow
import com.metrolist.shared.generated.resources.automix
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.lyrics
import com.metrolist.shared.generated.resources.lyrics_not_found
import com.metrolist.shared.generated.resources.lyrics_stage_style
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.settings
import com.metrolist.shared.generated.resources.skip_back_15
import com.metrolist.shared.generated.resources.skip_forward_15
import com.metrolist.shared.generated.resources.switch_to_audio
import com.metrolist.shared.generated.resources.switch_to_video
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.BlurredArtworkBackground
import com.metrolist.shared.ui.components.FloatingVocalControlPill
import com.metrolist.shared.ui.components.cyclingGlowEdge
import com.metrolist.shared.ui.components.lyrics.rememberCaptionLyricsPositionState
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random

private const val STAGE_PAUSED_POSITION_POLL_MS = 250L
private const val STAGE_POSITION_PUBLISH_INTERVAL_MS = 33L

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
    onToggleVideo: (() -> Unit)? = null,
    videoModeActive: Boolean = false,
    onOpenQueue: () -> Unit = {},
    onNavigateToArtist: (String) -> Unit,
    motionBackground: (@Composable (Modifier) -> Unit)? = null,
    motionBackgroundReady: Boolean = false,
    artworkLuminance: Float = 0.08f,
    washColors: List<Color> = emptyList(),
    backdropUrl: String? = null,
    onShowAutoMixEditor: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalIsTv.current
    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive()
    // Live-reader clock: the shared caption clock can settle into a passive branch after a
    // pause/resume race (stale isPlaying) and the words freeze until the next track. Reading
    // the player every frame while it plays - and polling while paused - cannot settle.
    val positionActive = LocalPlayerPositionActive.current
    val stagePositionMs = remember(songId) { mutableLongStateOf(viewModel.currentPositionMs().coerceAtLeast(0L)) }
    LaunchedEffect(songId, isPlaying, isBuffering, isCasting, positionActive) {
        if (!positionActive) return@LaunchedEffect
        if (isPlaying && !isBuffering && !isCasting) {
            // 30Hz is indistinguishable for word lighting but halves the invalidation chain
            // that made the stage feel janky; big jumps (seeks) publish immediately.
            var published = stagePositionMs.longValue
            while (true) {
                withFrameNanos { }
                val live = viewModel.currentPositionMs().coerceAtLeast(0L)
                if (live - published >= STAGE_POSITION_PUBLISH_INTERVAL_MS || kotlin.math.abs(live - published) > 400L) {
                    published = live
                    stagePositionMs.longValue = live
                }
            }
        } else {
            while (true) {
                stagePositionMs.longValue = viewModel.currentPositionMs().coerceAtLeast(0L)
                delay(STAGE_PAUSED_POSITION_POLL_MS)
            }
        }
    }
    val positionState =
        remember(timingOffsetMs) {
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
    val stageInk = Color(0xFF14161B)
    val accent =
        remember(accentColor, lightFactor) {
            val base = stageAccentColor(accentColor)
            lerp(base, lerp(base, Color.Black, 0.45f), lightFactor)
        }
    val stageTextColor = remember(accent, lightFactor) { lerp(lerp(accent, Color.White, 0.85f), stageInk, lightFactor) }
    val onAccentColor = if (accent.luminance() > 0.55f) Color.Black else Color.White
    val stageStyle = StageStyle.fromId(Settings.shared.lyricsStageStyle)
    // The scrim stays dark until the animated cover has a frame, then lets it show through.
    val scrimAlpha by animateFloatAsState(
        targetValue =
            if (motionBackgroundReady) {
                lerp(0.42f, 0.06f, lightFactor)
            } else {
                lerp(0.74f, 0.16f, lightFactor)
            },
        animationSpec = tween(durationMillis = 700),
        label = "StageScrim",
    )
    val motionFraction = ((0.74f - scrimAlpha) / 0.32f).coerceIn(0f, 1f)
    // A soft shadow keeps the words readable over a bright moving cover.
    val driftTransition = rememberInfiniteTransition(label = "StageParallax")
    val drift by driftTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 16000, easing = LinearEasing), RepeatMode.Reverse),
        label = "StageParallaxDrift",
    )
    val textShadow =
        remember(motionBackgroundReady) {
            when {
                !motionBackgroundReady -> null
                onLight -> Shadow(color = Color.White.copy(alpha = 0.6f), blurRadius = 10f)
                else -> Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 14f)
            }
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
        CompositionLocalProvider(LocalStageOnLight provides onLight) {
            if (backdropUrl.isNullOrBlank()) {
                AlbumColorWashBackground(colors = emptyList(), modifier = Modifier.fillMaxSize())
            } else {
                BlurredArtworkBackground(
                    url = backdropUrl,
                    modifier = Modifier.fillMaxSize(),
                    blurRadiusPx = with(density) { 64.dp.toPx() },
                    scrimAlpha = 0.2f,
                    verticalBias = -0.12f,
                    crossfade = true,
                )
            }
            if (motionBackground != null) {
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
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.5f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.4f * motionFraction * vignetteStrength),
                            ),
                        ),
            )
            val vignetteCenter = Offset(with(density) { maxWidth.toPx() } / 2f, with(density) { maxHeight.toPx() } / 2f)
            val vignetteRadius = hypot(with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() }) / 2f
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colorStops = arrayOf(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.42f * vignetteStrength)),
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
            // Ambient light edge: an accent-coloured comet looping around the stage frame.
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .cyclingGlowEdge(
                            accent = accent,
                            cornerRadius = 34.dp,
                            inset = 10.dp,
                            strength = if (onLight) 0.7f else 1f,
                        ),
            )
            val safeTop = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }
            val safeBottom = with(density) { WindowInsets.safeDrawing.getBottom(density).toDp() }
            val compactControls = maxHeight < 480.dp
            val horizontalPadding = if (maxWidth < 600.dp) 20.dp else 48.dp
            val topReserve = 64.dp
            val bottomReserve = if (compactControls) 84.dp else 204.dp
            val stageWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(120.dp)
            val stageHeight = (maxHeight - safeTop - safeBottom - topReserve - bottomReserve).coerceAtLeast(96.dp)

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = -drift * with(density) { 4.dp.toPx() }
                            translationY = drift * with(density) { 2.5.dp.toPx() }
                        }.windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = horizontalPadding)
                        .padding(top = topReserve, bottom = bottomReserve),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when {
                    isLoading -> {
                        LoadingIndicator(color = stageTextColor)
                    }

                    lyrics.isEmpty() -> {
                        Text(
                            text = stringResource(Res.string.lyrics_not_found),
                            style = MaterialTheme.typography.titleLarge,
                            color = stageTextColor.copy(alpha = 0.7f),
                        )
                    }

                    else -> {
                        StageStyleContent(
                            style = stageStyle,
                            lyrics = lyrics,
                            positionState = positionState,
                            textColor = stageTextColor,
                            accentColor = accent,
                            onAccentColor = onAccentColor,
                            maxWidth = stageWidth,
                            maxHeight = (stageHeight - 24.dp).coerceAtLeast(96.dp),
                            textShadow = textShadow,
                        )
                    }
                }
            }

            FloatingVocalControlPill(
                textColor = if (onLight) stageInk else Color.White,
                visible = true,
                modifier =
                    Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp),
            )

            AnimatedVisibility(
                visible = controlsVisible,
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
                    onToggleVideo = onToggleVideo,
                    onOpenQueue = onOpenQueue,
                    onShowPlayerMenu = onShowPlayerMenu,
                    onShowAutoMixEditor = onShowAutoMixEditor,
                    onExitStage = onHideLyrics,
                )
            }

            val hairlinePosition by viewModel.currentPosition.collectWhilePlayerActive()
            val hairlineFraction = if (duration > 0) (hairlinePosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
            val hairlineTrack = if (onLight) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.14f)
            Canvas(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp)) {
                val y = size.height / 2f
                drawLine(hairlineTrack, Offset(0f, y), Offset(size.width, y), strokeWidth = size.height)
                drawLine(accent, Offset(0f, y), Offset(size.width * hairlineFraction, y), strokeWidth = size.height)
            }
        }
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
    onToggleVideo: (() -> Unit)?,
    onOpenQueue: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    onShowAutoMixEditor: (() -> Unit)?,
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
            if (canSeek) {
                StageCircleButton(
                    icon = MetrolistIcons.Outlined.Replay,
                    overlayText = "15",
                    contentDescription = stringResource(Res.string.skip_back_15),
                    size = circle,
                    iconSize = glyph,
                    onClick = { viewModel.seekToPosition((viewModel.currentPositionMs() - 15_000L).coerceAtLeast(0L)) },
                )
            }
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
            if (canSeek) {
                StageCircleButton(
                    icon = MetrolistIcons.Outlined.Replay,
                    iconModifier = Modifier.graphicsLayer { rotationY = 180f },
                    overlayText = "15",
                    contentDescription = stringResource(Res.string.skip_forward_15),
                    size = circle,
                    iconSize = glyph,
                    onClick = { viewModel.seekToPosition(viewModel.currentPositionMs() + 15_000L) },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            StageCircleButton(
                icon = MetrolistIcons.Outlined.Palette,
                contentDescription = stringResource(Res.string.lyrics_stage_style),
                size = circle,
                iconSize = glyph,
                tint = accentColor,
                onClick = { Settings.shared.lyricsStageStyle = (Settings.shared.lyricsStageStyle + 1) % StageStyle.entries.size },
            )
            if (onShowAutoMixEditor != null) {
                StageCircleButton(
                    icon = MetrolistIcons.Outlined.AutoAwesome,
                    contentDescription = stringResource(Res.string.automix),
                    size = circle,
                    iconSize = glyph,
                    tint = accentColor,
                    onClick = onShowAutoMixEditor,
                )
            }
            StageCircleButton(
                icon = MetrolistIcons.Outlined.LightMode,
                contentDescription = stringResource(Res.string.ambient_glow),
                size = circle,
                iconSize = glyph,
                tint = if (Settings.shared.ambientGlowEnabled) accentColor else Color.White,
                active = Settings.shared.ambientGlowEnabled,
                onClick = { Settings.shared.ambientGlowEnabled = !Settings.shared.ambientGlowEnabled },
            )
            StagePillButton(
                label = stringResource(Res.string.settings),
                onClick = onShowPlayerMenu,
                height = circle,
            )
            if (onToggleVideo != null) {
                StageCircleButton(
                    icon = if (videoModeActive) MetrolistIcons.Outlined.Headphones else MetrolistIcons.Outlined.SmartDisplay,
                    contentDescription =
                        stringResource(if (videoModeActive) Res.string.switch_to_audio else Res.string.switch_to_video),
                    size = circle,
                    iconSize = glyph,
                    onClick = onToggleVideo,
                )
            }
            StageCircleButton(
                icon = MetrolistIcons.AutoMirrored.Filled.QueueMusic,
                contentDescription = stringResource(Res.string.queue),
                size = circle,
                iconSize = glyph,
                onClick = onOpenQueue,
            )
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
                ).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = iconModifier.size(iconSize),
            tint = resolvedTint.copy(alpha = if (enabled) 1f else 0.4f),
        )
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
