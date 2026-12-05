/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.album_art
import com.metrolist.shared.generated.resources.automix
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.lyrics
import com.metrolist.shared.generated.resources.lyrics_not_found
import com.metrolist.shared.generated.resources.more_options
import com.metrolist.shared.generated.resources.unknown
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.VintagePlayerControls
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.components.lyrics.rememberCaptionLyricsPositionState
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs

private enum class StageWordState { FUTURE, CURRENT, PAST }

private data class StageWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

private data class StageRow(
    val words: List<StageWord>,
    val widthPx: Float,
)

private data class StageLayout(
    val rows: List<StageRow>,
    val fontSize: TextUnit,
    val rowGap: Dp,
    val wordGap: Dp,
)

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
    songTitle: String?,
    artists: List<ArtistTiny>?,
    artworkUrl: String?,
    isLive: Boolean,
    isCasting: Boolean,
    isBuffering: Boolean,
    canControlPlayback: Boolean,
    accentColor: Color,
    playPauseFocusRequester: FocusRequester,
    onClose: () -> Unit,
    onHideLyrics: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    motionBackground: (@Composable (Modifier) -> Unit)? = null,
    motionBackgroundReady: Boolean = false,
    onShowAutoMixEditor: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isTv = LocalIsTv.current
    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive()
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
            enabled = LocalPlayerPositionActive.current,
            isBuffering = isBuffering,
            finalLineDurationMs = LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS,
            playbackSpeed = playbackSpeed,
        )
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
    val accent = remember(accentColor) { stageAccentColor(accentColor) }
    val stageTextColor = remember(accent) { lerp(accent, Color.White, 0.62f) }
    val onAccentColor = if (accent.luminance() > 0.55f) Color.Black else Color.White
    // The scrim stays dark until the animated cover has a frame, then lets it show through.
    val scrimAlpha by animateFloatAsState(
        targetValue = if (motionBackgroundReady) 0.42f else 0.74f,
        animationSpec = tween(durationMillis = 700),
        label = "StageScrim",
    )
    val motionFraction = ((0.74f - scrimAlpha) / 0.32f).coerceIn(0f, 1f)
    // A soft shadow keeps the words readable over a bright moving cover.
    val textShadow =
        remember(motionBackgroundReady) {
            if (motionBackgroundReady) Shadow(color = Color.Black.copy(alpha = 0.6f), blurRadius = 14f) else null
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
        if (motionBackground != null) {
            motionBackground(Modifier.fillMaxSize())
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
                            1f to Color.Black.copy(alpha = 0.4f * motionFraction),
                        ),
                    ),
        )
        val density = LocalDensity.current
        val safeTop = WindowInsets.safeDrawing.getTop(density)
        val safeBottom = WindowInsets.safeDrawing.getBottom(density)
        val compactControls = maxHeight < 480.dp
        val horizontalPadding = if (maxWidth < 600.dp) 20.dp else 48.dp
        val topReserve = 64.dp
        val bottomReserve = if (compactControls) 84.dp else 232.dp
        val stageWidth = (maxWidth - horizontalPadding * 2).coerceAtLeast(120.dp)
        val stageHeight = (maxHeight - safeTop - safeBottom - topReserve - bottomReserve).coerceAtLeast(96.dp)

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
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
                    StageLyrics(
                        lyrics = lyrics,
                        positionState = positionState,
                        textColor = stageTextColor,
                        accentColor = accent,
                        onAccentColor = onAccentColor,
                        maxWidth = stageWidth,
                        maxHeight = (stageHeight - 56.dp).coerceAtLeast(96.dp),
                        textShadow = textShadow,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onClose,
                    shapes = IconButtonDefaults.shapes(shape = CircleShape),
                    modifier = Modifier.focusedPlayerBorder(CircleShape),
                ) {
                    Icon(
                        imageVector = MetrolistIcons.Default.Close,
                        contentDescription = stringResource(Res.string.close),
                        modifier = Modifier.size(24.dp),
                        tint = Color.White,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onShowAutoMixEditor != null) {
                        IconButton(
                            onClick = onShowAutoMixEditor,
                            shapes = IconButtonDefaults.shapes(shape = CircleShape),
                            modifier = Modifier.focusedPlayerBorder(CircleShape),
                        ) {
                            Icon(
                                imageVector = MetrolistIcons.Outlined.AutoAwesome,
                                contentDescription = stringResource(Res.string.automix),
                                modifier = Modifier.size(24.dp),
                                tint = accent,
                            )
                        }
                    }
                    IconButton(
                        onClick = onHideLyrics,
                        shapes = IconButtonDefaults.shapes(shape = CircleShape),
                        modifier = Modifier.focusedPlayerBorder(CircleShape),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Outlined.Lyrics,
                            contentDescription = stringResource(Res.string.lyrics),
                            modifier = Modifier.size(24.dp),
                            tint = accent,
                        )
                    }
                    IconButton(
                        onClick = onShowPlayerMenu,
                        shapes = IconButtonDefaults.shapes(shape = CircleShape),
                        modifier = Modifier.focusedPlayerBorder(CircleShape),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Default.MoreVert,
                            contentDescription = stringResource(Res.string.more_options),
                            modifier = Modifier.size(24.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            StageControls(
                viewModel = viewModel,
                songTitle = songTitle,
                artists = artists,
                artworkUrl = artworkUrl,
                isPlaying = isPlaying,
                isPlaybackLoading = isPlaybackLoading,
                duration = duration,
                songId = songId,
                isLive = isLive,
                isCasting = isCasting,
                canControlPlayback = canControlPlayback,
                accentColor = accent,
                compact = compactControls,
                playPauseFocusRequester = playPauseFocusRequester,
                onNavigateToArtist = onNavigateToArtist,
            )
        }
    }
}

@Composable
private fun StageLyrics(
    lyrics: List<LyricsEntry>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow? = null,
) {
    val mainIndex by remember(lyrics, positionState) {
        derivedStateOf { stageMainIndex(lyrics, positionState.value) }
    }
    val nextIndex = remember(lyrics, mainIndex) { stageNextIndex(lyrics, mainIndex) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        AnimatedContent(
            targetState = mainIndex,
            transitionSpec = {
                (
                    fadeIn(animationSpec = tween(durationMillis = 260)) +
                        slideInVertically(animationSpec = tween(durationMillis = 320)) { it / 6 }
                ).togetherWith(fadeOut(animationSpec = tween(durationMillis = 160)))
            },
            label = "StageMainLine",
        ) { index ->
            StageLine(
                entry = lyrics.getOrNull(index),
                followingEntry = lyrics.getOrNull(index + 1),
                positionState = positionState,
                textColor = textColor,
                accentColor = accentColor,
                onAccentColor = onAccentColor,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                textShadow = textShadow,
            )
        }
        if (nextIndex >= 0) {
            AnimatedContent(
                targetState = nextIndex,
                transitionSpec = {
                    fadeIn(animationSpec = tween(durationMillis = 300))
                        .togetherWith(fadeOut(animationSpec = tween(durationMillis = 200)))
                },
                label = "StageNextLine",
            ) { index ->
                Text(
                    text = lyrics.getOrNull(index)?.text.orEmpty(),
                    style = MaterialTheme.typography.titleLarge.copy(shadow = textShadow),
                    color = textColor.copy(alpha = 0.46f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun StageLine(
    entry: LyricsEntry?,
    followingEntry: LyricsEntry?,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val words = remember(entry, followingEntry) { entry?.let { stageWords(it, followingEntry) }.orEmpty() }
    val layout =
        remember(words, maxWidth, maxHeight, textMeasurer, density) {
            buildStageLayout(
                words = words,
                maxWidthPx = with(density) { maxWidth.toPx() },
                maxHeightPx = with(density) { maxHeight.toPx() },
                textMeasurer = textMeasurer,
                density = density,
            )
        }
    val wordStyle = remember(layout.fontSize, textShadow) { stageWordStyle(layout.fontSize, textShadow) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(layout.rowGap),
    ) {
        layout.rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(layout.wordGap)) {
                row.words.forEach { word ->
                    StageWordText(
                        word = word,
                        positionState = positionState,
                        style = wordStyle,
                        textColor = textColor,
                        accentColor = accentColor,
                        onAccentColor = onAccentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun StageWordText(
    word: StageWord,
    positionState: State<Long>,
    style: TextStyle,
    textColor: Color,
    accentColor: Color,
    onAccentColor: Color,
) {
    val state by remember(word, positionState) {
        derivedStateOf { stageWordState(word, positionState.value) }
    }
    val emphasis by animateFloatAsState(
        targetValue = if (state == StageWordState.CURRENT) 1f else 0f,
        animationSpec = tween(durationMillis = 170),
        label = "StageWordEmphasis",
    )
    val lit by animateFloatAsState(
        targetValue = if (state == StageWordState.FUTURE) 0f else 1f,
        animationSpec = tween(durationMillis = 240),
        label = "StageWordLit",
    )
    val density = LocalDensity.current
    val wordColor = lerp(textColor.copy(alpha = 0.36f + 0.64f * lit), onAccentColor, emphasis)
    val blockShape = RoundedCornerShape(with(density) { (style.fontSize * 0.12f).toDp() })

    Box(
        modifier =
            Modifier
                .graphicsLayer {
                    rotationZ = -2.4f * emphasis
                    scaleX = 1f + 0.05f * emphasis
                    scaleY = 1f + 0.05f * emphasis
                }.background(accentColor.copy(alpha = emphasis), blockShape)
                .padding(
                    horizontal = with(density) { (style.fontSize * 0.14f).toDp() },
                    vertical = with(density) { (style.fontSize * 0.03f).toDp() },
                ),
    ) {
        Text(
            text = word.text,
            style = style,
            color = wordColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun StageControls(
    viewModel: PlayerViewModel,
    songTitle: String?,
    artists: List<ArtistTiny>?,
    artworkUrl: String?,
    isPlaying: Boolean,
    isPlaybackLoading: Boolean,
    duration: Long,
    songId: String?,
    isLive: Boolean,
    isCasting: Boolean,
    canControlPlayback: Boolean,
    accentColor: Color,
    compact: Boolean,
    playPauseFocusRequester: FocusRequester,
    onNavigateToArtist: (String) -> Unit,
) {
    val onSkipPrevious: (() -> Unit)? = if (canControlPlayback) ({ viewModel.previous() }) else null
    val onSkipNext: (() -> Unit)? = if (canControlPlayback) ({ viewModel.next() }) else null

    if (compact) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageSongInfo(
                songTitle = songTitle,
                artists = artists,
                artworkUrl = artworkUrl,
                artworkSize = 40.dp,
                onNavigateToArtist = onNavigateToArtist,
                modifier = Modifier.weight(1f),
            )
            Box(modifier = Modifier.width(176.dp)) {
                VintagePlayerControls(
                    text = vintagePlayerControlsText(),
                    isPlaying = isPlaying,
                    isLoading = isPlaybackLoading,
                    onSkipPrevious = onSkipPrevious,
                    onTogglePlay = viewModel::togglePlayPause,
                    onSkipNext = onSkipNext,
                    sideButtonColor = Color.White,
                    buttonSize = 48.dp,
                    iconSize = 32.dp,
                    playButtonSize = 56.dp,
                    playIconSize = 36.dp,
                    spacing = 4.dp,
                    playPauseFocusRequester = playPauseFocusRequester,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    } else {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            StageSongInfo(
                songTitle = songTitle,
                artists = artists,
                artworkUrl = artworkUrl,
                artworkSize = 52.dp,
                onNavigateToArtist = onNavigateToArtist,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(4.dp))
            PlayerProgressSlider(
                viewModel = viewModel,
                duration = duration,
                isPlaying = isPlaying,
                textBackgroundColor = Color.White,
                canSeek = canControlPlayback,
                isCasting = isCasting,
                songId = songId,
                progressColor = accentColor,
                timerTextStyle = MaterialTheme.typography.labelLarge,
                isLive = isLive,
            )
            VintagePlayerControls(
                text = vintagePlayerControlsText(),
                isPlaying = isPlaying,
                isLoading = isPlaybackLoading,
                onSkipPrevious = onSkipPrevious,
                onTogglePlay = viewModel::togglePlayPause,
                onSkipNext = onSkipNext,
                sideButtonColor = Color.White,
                buttonSize = 64.dp,
                iconSize = 40.dp,
                playButtonSize = 80.dp,
                playIconSize = 52.dp,
                spacing = 28.dp,
                playPauseFocusRequester = playPauseFocusRequester,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StageSongInfo(
    songTitle: String?,
    artists: List<ArtistTiny>?,
    artworkUrl: String?,
    artworkSize: Dp,
    onNavigateToArtist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            url = artworkUrl,
            contentDescription = stringResource(Res.string.album_art),
            modifier = Modifier.size(artworkSize).clip(RoundedCornerShape(10.dp)),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = songTitle ?: stringResource(Res.string.unknown),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PlayerArtistLine(
                artists = artists,
                onNavigateToArtist = onNavigateToArtist,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            )
        }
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

private fun stageIsSingable(entry: LyricsEntry?): Boolean = entry != null && !entry.isBackground && entry.text.isNotBlank()

/** The line being sung, or the next one to come when the current slot is blank or a backing vocal. */
private fun stageMainIndex(
    lyrics: List<LyricsEntry>,
    positionMs: Long,
): Int {
    if (lyrics.isEmpty()) return -1
    val current = LyricsUtils.findCurrentLineIndex(lyrics, positionMs)
    if (stageIsSingable(lyrics.getOrNull(current))) return current
    for (index in (current + 1).coerceAtLeast(0) until lyrics.size) {
        if (stageIsSingable(lyrics[index])) return index
    }
    for (index in (current - 1).coerceAtLeast(0) downTo 0) {
        if (stageIsSingable(lyrics[index])) return index
    }
    return -1
}

private fun stageNextIndex(
    lyrics: List<LyricsEntry>,
    mainIndex: Int,
): Int {
    for (index in (mainIndex + 1).coerceAtLeast(0) until lyrics.size) {
        if (stageIsSingable(lyrics[index])) return index
    }
    return -1
}

/** Word timings when the provider has them, otherwise an even spread across the line. */
private fun stageWords(
    entry: LyricsEntry,
    followingEntry: LyricsEntry?,
): List<StageWord> {
    val timed =
        entry.words
            ?.filter { !it.isBackground && !it.isLineTimed && it.endTime > it.startTime }
            ?.takeIf { it.isNotEmpty() }
    if (timed != null) {
        return timed
            .map { word ->
                StageWord(
                    text = word.text.trim(),
                    startMs = (word.startTime * 1000).toLong(),
                    endMs = (word.endTime * 1000).toLong(),
                )
            }.filter { it.text.isNotEmpty() }
    }
    val tokens =
        entry.text
            .split(' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    val lineEnd = LyricsUtils.getLineEndTime(entry, followingEntry, LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS)
    val span = (lineEnd - entry.time).coerceIn(300L, 8000L)
    val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
    var elapsedChars = 0
    return tokens.map { token ->
        val start = entry.time + span * elapsedChars / totalChars
        elapsedChars += token.length
        val end = entry.time + span * elapsedChars / totalChars
        StageWord(text = token, startMs = start, endMs = end)
    }
}

private fun stageWordState(
    word: StageWord,
    positionMs: Long,
): StageWordState =
    when {
        positionMs >= word.endMs -> StageWordState.PAST
        positionMs >= word.startMs -> StageWordState.CURRENT
        else -> StageWordState.FUTURE
    }

private fun stageWordStyle(
    fontSize: TextUnit,
    shadow: Shadow? = null,
): TextStyle =
    TextStyle(
        fontSize = fontSize,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.02).sp,
        shadow = shadow,
    )

/** Largest font size at which the words fit the stage, wrapped into rows. */
private fun buildStageLayout(
    words: List<StageWord>,
    maxWidthPx: Float,
    maxHeightPx: Float,
    textMeasurer: TextMeasurer,
    density: Density,
): StageLayout {
    if (words.isEmpty()) return StageLayout(emptyList(), 48.sp, 0.dp, 0.dp)
    val maxFontPx = minOf(maxWidthPx / 4.4f, maxHeightPx / 3.4f, with(density) { 132.sp.toPx() })
    val minFontPx = with(density) { 28.sp.toPx() }
    var fontPx = maxFontPx.coerceAtLeast(minFontPx)
    var rows = wrapStageWords(words, fontPx, maxWidthPx, textMeasurer, density)
    while (fontPx > minFontPx && !stageLayoutFits(rows, fontPx, maxWidthPx, maxHeightPx)) {
        fontPx = (fontPx * 0.9f).coerceAtLeast(minFontPx)
        rows = wrapStageWords(words, fontPx, maxWidthPx, textMeasurer, density)
    }
    return StageLayout(
        rows = rows,
        fontSize = with(density) { fontPx.toSp() },
        rowGap = with(density) { (fontPx * 0.06f).toDp() },
        wordGap = with(density) { (fontPx * 0.26f).toDp() },
    )
}

private fun stageLayoutFits(
    rows: List<StageRow>,
    fontPx: Float,
    maxWidthPx: Float,
    maxHeightPx: Float,
): Boolean = rows.all { it.widthPx <= maxWidthPx } && rows.size * fontPx * 1.12f <= maxHeightPx

private fun wrapStageWords(
    words: List<StageWord>,
    fontPx: Float,
    maxWidthPx: Float,
    textMeasurer: TextMeasurer,
    density: Density,
): List<StageRow> {
    val style = stageWordStyle(with(density) { fontPx.toSp() })
    val gapPx = fontPx * 0.26f
    val rows = mutableListOf<StageRow>()
    var current = mutableListOf<StageWord>()
    var width = 0f
    words.forEach { word ->
        val wordWidth =
            textMeasurer
                .measure(text = word.text, style = style, maxLines = 1, softWrap = false)
                .size.width
                .toFloat()
        val nextWidth = if (current.isEmpty()) wordWidth else width + gapPx + wordWidth
        if (current.isNotEmpty() && nextWidth > maxWidthPx) {
            rows += StageRow(current, width)
            current = mutableListOf(word)
            width = wordWidth
        } else {
            current.add(word)
            width = nextWidth
        }
    }
    if (current.isNotEmpty()) rows += StageRow(current, width)
    return rows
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
