/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_like
import com.metrolist.shared.generated.resources.album_art
import com.metrolist.shared.generated.resources.automix
import com.metrolist.shared.generated.resources.cast
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.enter_pip
import com.metrolist.shared.generated.resources.exit_fullscreen
import com.metrolist.shared.generated.resources.lyrics
import com.metrolist.shared.generated.resources.mixing
import com.metrolist.shared.generated.resources.more_options
import com.metrolist.shared.generated.resources.next
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.previous
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.reset
import com.metrolist.shared.generated.resources.share
import com.metrolist.shared.generated.resources.unknown
import com.metrolist.shared.model.RepeatMode
import com.metrolist.shared.playback.LocalPlayerSession
import com.metrolist.shared.playback.SleepTimerState
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.LocalIsInPipMode
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.ui.components.ARTWORK_HEAD_CONFIDENCE_THRESHOLD
import com.metrolist.shared.ui.components.ArtworkSmartAlignment
import com.metrolist.shared.ui.components.AutoMixNextArtworkOverlay
import com.metrolist.shared.ui.components.FloatingVocalControlPill
import com.metrolist.shared.ui.components.PlayerConnectedButtonGroup
import com.metrolist.shared.ui.components.PlayerLikeShareButtons
import com.metrolist.shared.ui.components.PlayerPrimaryControls
import com.metrolist.shared.ui.components.applySheetBackContentTransform
import com.metrolist.shared.ui.components.applySheetBackTransform
import com.metrolist.shared.ui.components.formatSleepTimerRemaining
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.components.lyrics.ActiveLyricsLineContent
import com.metrolist.shared.ui.components.lyrics.rememberCaptionLyricsPositionState
import com.metrolist.shared.ui.components.rememberAlbumFallbackGradient
import com.metrolist.shared.ui.components.rememberArtworkSmartMetrics
import com.metrolist.shared.ui.components.rememberSheetBackProgress
import com.metrolist.shared.ui.components.sliders.collectPlaybackDisplayState
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.navigation.blockInput
import com.metrolist.shared.ui.navigation.navigationPopupSource
import com.metrolist.shared.ui.theme.DefaultThemeColor
import com.metrolist.shared.ui.theme.uiEnhanced
import com.metrolist.shared.ui.utils.AppDeviceType
import com.metrolist.shared.ui.utils.LocalAppDeviceType
import com.metrolist.shared.ui.utils.nativeBlurCompat
import com.metrolist.shared.ui.utils.supportsNativeBlur
import com.metrolist.shared.utils.formatDuration
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun FullscreenPlayerContent(
    viewModel: PlayerViewModel,
    currentSong: PlayerViewModel.SongUiModel?,
    isPlaying: Boolean,
    duration: Long,
    isLiked: Boolean,
    uiState: PlayerViewModel.PlayerUiState,
    textBackgroundColor: Color,
    showVideoSurface: Boolean,
    onNavigateToArtist: (String) -> Unit,
    onToggleLike: () -> Unit,
    onShareSong: () -> Unit,
    onAltShareSong: ((onCopied: () -> Unit) -> Unit)? = null,
    onToggleFullscreen: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    onShowSleepTimer: () -> Unit,
    onOpenCast: () -> Unit,
    isCasting: Boolean,
    isBuffering: Boolean = false,
    showSleepTimerButton: Boolean = true,
    canControlPlayback: Boolean,
    backHandlerEnabled: Boolean = true,
    displaySong: PlayerViewModel.SongUiModel? = currentSong,
    transitionPositionMs: Long? = null,
    onShowAutoMixEditor: (() -> Unit)? = null,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var subtitleOffset by remember { mutableStateOf(IntOffset.Zero) }

    val isSplitScreen = uiState.isLyricsVisible || uiState.isQueueVisible
    val drawerVisibility = remember { MutableTransitionState(isSplitScreen) }
    drawerVisibility.targetState = isSplitScreen
    var queueClosing by remember { mutableStateOf(false) }
    val backProgress =
        rememberSheetBackProgress(enabled = backHandlerEnabled && uiState.isQueueVisible) {
            queueClosing = true
            try {
                drawerVisibility.targetState = false
                viewModel.setQueueVisible(false)
                snapshotFlow { drawerVisibility.isIdle }.first { it }
            } finally {
                queueClosing = false
            }
        }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
    ) {
        val fallbackWash = rememberAlbumFallbackGradient(currentSong?.displayThumbnail)
        val washColors =
            if (uiState.dominantColor != DefaultThemeColor) {
                uiState.gradientColors
            } else {
                fallbackWash ?: uiState.gradientColors
            }
        val backdropUrl = currentSong?.displayThumbnail
        val fullscreenArtworkLuminance =
            remember(washColors) {
                washColors
                    .takeIf { it.isNotEmpty() }
                    ?.map { it.luminance() }
                    ?.average()
                    ?.toFloat() ?: 0.08f
            }
        if (backdropUrl.isNullOrBlank()) {
            AlbumColorWashBackground(colors = washColors, modifier = Modifier.fillMaxSize())
        } else if (Settings.shared.isPureBlackTheme()) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        } else {
            WarmAlbumPlayerBackdrop(
                thumbnailUrl = backdropUrl,
                washColors = washColors,
                artworkLuminance = fullscreenArtworkLuminance,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val playerSession = LocalPlayerSession.current
        val sessionVolume = playerSession?.volume?.collectAsState()
        val sessionVolumeValue = sessionVolume?.value
        val previewActiveFlow =
            remember(playerSession) {
                playerSession?.autoMixPreviewProgress?.map { it != null }?.distinctUntilChanged()
            }
        val isAutoMixPreviewing by
            previewActiveFlow?.collectAsState(initial = playerSession?.autoMixPreviewProgress?.value != null)
                ?: remember { mutableStateOf(false) }
        val autoMixingState = playerSession?.isAutoMixTransitioning?.collectAsState()
        val isAutoMixing = !isAutoMixPreviewing && autoMixingState?.value == true
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(if (isSplitScreen) 32.dp else 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                val videoModifier =
                    Modifier
                        .then(
                            if (isSplitScreen) {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(
                                        16 / 9f,
                                    ).clip(RoundedCornerShape(uiEnhanced(16.dp, 24.dp)))
                            } else {
                                Modifier.fillMaxSize()
                            },
                        )

                if (showVideoSurface) {
                    LocalPlayerPlatform.current.MusicVideoSurface(
                        modifier = videoModifier,
                        cornerRadius = if (isSplitScreen) uiEnhanced(16.dp, 24.dp) else 0.dp,
                        fillContainer = false,
                        showControls = false,
                        useSurfaceView = false,
                        onFullscreenClick = null,
                        onPiPClick = null,
                    )
                } else if (currentSong?.displayThumbnail != null) {
                    AsyncImage(
                        url = currentSong.displayThumbnail,
                        contentDescription = stringResource(Res.string.album_art),
                        modifier =
                            Modifier
                                .then(if (isSplitScreen) Modifier.align(Alignment.TopCenter).padding(top = 34.dp) else Modifier)
                                .fillMaxWidth(0.8f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(uiEnhanced(16.dp, 28.dp)))
                                .shadow(24.dp, RoundedCornerShape(uiEnhanced(16.dp, 28.dp))),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.Center,
                    )
                    AutoMixNextArtworkOverlay(
                        uiState = uiState,
                        modifier =
                            Modifier
                                .then(if (isSplitScreen) Modifier.align(Alignment.TopCenter).padding(top = 34.dp) else Modifier)
                                .fillMaxWidth(0.8f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(uiEnhanced(16.dp, 28.dp))),
                    )
                }
                val isInPipMode = LocalIsInPipMode.current

                if (!isInPipMode && isSplitScreen) {
                    AppleStyleSplitControls(
                        viewModel = viewModel,
                        displaySong = displaySong,
                        isPlaying = isPlaying,
                        duration = duration,
                        isLiked = isLiked,
                        onToggleLike = onToggleLike,
                        onShowPlayerMenu = onShowPlayerMenu,
                        onShareSong = onShareSong,
                        onToggleFullscreen = onToggleFullscreen,
                        onToggleLyrics = { viewModel.setLyricsVisible(!uiState.isLyricsVisible) },
                        onToggleQueue = { viewModel.setQueueVisible(!uiState.isQueueVisible) },
                        onOpenCast = onOpenCast,
                        isCasting = isCasting,
                        canControlPlayback = canControlPlayback,
                        isLyricsActive = uiState.isLyricsVisible,
                        isQueueActive = uiState.isQueueVisible,
                        volume = sessionVolumeValue,
                        onVolumeChange = { playerSession?.setVolume(it) },
                        onShowAutoMixEditor = onShowAutoMixEditor,
                        isAutoMixing = isAutoMixing,
                        transitionPositionMs = transitionPositionMs,
                        onNavigateToArtist = onNavigateToArtist,
                    )
                }
                if (!isInPipMode && !isSplitScreen) {
                    FullscreenControlsOverlay(
                        currentSong = currentSong,
                        isPlaying = isPlaying,
                        duration = duration,
                        isLiked = isLiked,
                        uiState = uiState,
                        showVideoSurface = showVideoSurface,
                        volume = sessionVolumeValue,
                        onVolumeChange = { playerSession?.setVolume(it) },
                        fabAccent = Color.White,
                        isAutoMixing = isAutoMixing,
                        onTogglePlay = viewModel::togglePlayPause,
                        onSkipNext = viewModel::next,
                        onSkipPrevious = viewModel::previous,
                        onToggleLike = onToggleLike,
                        onShareSong = onShareSong,
                        onToggleFullscreen = onToggleFullscreen,
                        onNavigateToArtist = onNavigateToArtist,
                        onToggleLyrics = { viewModel.setLyricsVisible(!uiState.isLyricsVisible) },
                        onToggleQueue = { viewModel.setQueueVisible(!uiState.isQueueVisible) },
                        onToggleShuffle = viewModel::toggleShuffle,
                        onToggleRepeat = viewModel::toggleRepeat,
                        onShowSleepTimer = onShowSleepTimer,
                        onShowPlayerMenu = onShowPlayerMenu,
                        onToggleSubtitle = { viewModel.setSubtitleActive(!uiState.isSubtitleActive) },
                        onOpenCast = onOpenCast,
                        isCasting = isCasting,
                        showSleepTimerButton = showSleepTimerButton,
                        canControlPlayback = canControlPlayback,
                        visible = controlsVisible,
                        onVisibilityChange = { controlsVisible = it },
                        viewModel = viewModel,
                        displaySong = displaySong,
                        transitionPositionMs = transitionPositionMs,
                    )
                }
                if (uiState.isSubtitleActive && !uiState.isLyricsVisible) {
                    SubtitleOverlay(
                        uiState = uiState,
                        currentPositionFlow = viewModel.currentPosition,
                        isPlaying = isPlaying,
                        isCasting = isCasting,
                        isBuffering = isBuffering,
                        offset = subtitleOffset,
                        onOffsetChange = { subtitleOffset = it },
                    )
                }
            }

            AnimatedVisibility(
                visibleState = drawerVisibility,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
                modifier = Modifier.fillMaxHeight().fillMaxWidth(0.45f),
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(topStart = 32.dp, bottomStart = 32.dp),
                    modifier =
                        Modifier.fillMaxSize().padding(vertical = 32.dp).padding(end = 32.dp).graphicsLayer {
                            applySheetBackTransform(backProgress.value, 0f)
                        },
                ) {
                    Box(Modifier.fillMaxSize().graphicsLayer { applySheetBackContentTransform(backProgress.value) }) {
                        if (uiState.isLyricsVisible) {
                            Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                                LyricsViewWithPosition(
                                    viewModel = viewModel,
                                    lyrics = uiState.lyrics,
                                    songwriters = uiState.lyricsSongwriters,
                                    agents = uiState.lyricsAgents,
                                    provider = uiState.lyricsProvider,
                                    timingOffsetMs = uiState.lyricsOffsetMs,
                                    onSeek = viewModel::seekToPosition,
                                    isLoading = uiState.isLyricsLoading,
                                    textColor = Color.White,
                                    isCasting = isCasting,
                                    isBuffering = isBuffering,
                                )
                                FloatingVocalControlPill(
                                    textColor = Color.White,
                                    visible = true,
                                    keepVisibleWhenActive = false,
                                    modifier =
                                        Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(end = 4.dp, bottom = 8.dp)
                                            .zIndex(2f),
                                )
                            }
                        } else if (uiState.isQueueVisible || queueClosing) {
                            QueueScreen(
                                onClose = { viewModel.setQueueVisible(false) },
                                onShowSleepTimer = onShowSleepTimer,
                                onNavigateToArtist = onNavigateToArtist,
                                modifier = Modifier.fillMaxSize().blockInput(!uiState.isQueueVisible),
                                viewModel = viewModel,
                                backHandlerEnabled = backHandlerEnabled && uiState.isQueueVisible,
                                handleDismissalBack = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FullscreenControlsOverlay(
    currentSong: PlayerViewModel.SongUiModel?,
    isPlaying: Boolean,
    duration: Long,
    isLiked: Boolean,
    uiState: PlayerViewModel.PlayerUiState,
    showVideoSurface: Boolean,
    volume: Float? = null,
    onVolumeChange: (Float) -> Unit = {},
    fabAccent: Color? = null,
    isAutoMixing: Boolean = false,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleLike: () -> Unit,
    onShareSong: () -> Unit,
    onAltShareSong: ((onCopied: () -> Unit) -> Unit)? = null,
    onToggleFullscreen: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onShowSleepTimer: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    onToggleSubtitle: () -> Unit,
    onOpenCast: () -> Unit,
    isCasting: Boolean,
    isBuffering: Boolean = false,
    showSleepTimerButton: Boolean = true,
    canControlPlayback: Boolean,
    visible: Boolean,
    onVisibilityChange: (Boolean) -> Unit,
    viewModel: PlayerViewModel,
    displaySong: PlayerViewModel.SongUiModel? = currentSong,
    transitionPositionMs: Long? = null,
) {
    val sleepTimerState by LocalPlayerSession.current?.sleepTimerState?.collectWhilePlayerActive()
        ?: remember { mutableStateOf(SleepTimerState()) }
    val isTv = LocalIsTv.current
    val videoFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    var remoteInteractionVersion by remember { mutableIntStateOf(0) }

    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive()
    val contentActive = LocalPlayerContentActive.current
    val autoMixHandoff = rememberAutoMixMetadataHandoff(uiState)
    LaunchedEffect(isPlaying, isPlaybackLoading, visible, remoteInteractionVersion, contentActive) {
        if (isPlaying && !isPlaybackLoading && visible && contentActive) {
            delay(5000.milliseconds)
            onVisibilityChange(false)
        }
    }
    LaunchedEffect(isTv, visible, canControlPlayback) {
        if (isTv) {
            withFrameNanos { }
            runCatching {
                if (visible && canControlPlayback) playPauseFocusRequester.requestFocus() else videoFocusRequester.requestFocus()
            }
        }
    }

    val currentSecond by viewModel.currentPosition.collectPlaybackDisplayState(contentActive && visible) {
        it.coerceAtLeast(0L) / 1_000L
    }

    val platform = LocalPlayerPlatform.current

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .focusRequester(videoFocusRequester)
                .onPreviewKeyEvent { event ->
                    if (!isTv || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp,
                        Key.DirectionDown,
                        Key.DirectionLeft,
                        Key.DirectionRight,
                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter,
                        -> {
                            remoteInteractionVersion++
                            if (!visible) {
                                onVisibilityChange(true)
                                true
                            } else {
                                false
                            }
                        }

                        else -> {
                            false
                        }
                    }
                }.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { onVisibilityChange(!visible) },
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
            ) {
                val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()
                val topPadding = systemBarsPadding.calculateTopPadding()
                val bottomPadding = systemBarsPadding.calculateBottomPadding()
                val leftPadding = systemBarsPadding.calculateStartPadding(LayoutDirection.Ltr)
                val rightPadding = systemBarsPadding.calculateEndPadding(LayoutDirection.Ltr)

                Row(
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(top = topPadding + 16.dp, start = leftPadding + 24.dp, end = rightPadding + 24.dp)
                            .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(48.dp),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(Res.string.close),
                            tint = Color.White,
                            modifier = Modifier.size(32.dp),
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Box {
                        Column(Modifier.graphicsLayer { alpha = autoMixHandoff.outgoingAlpha }) {
                            Text(
                                text = displaySong?.title ?: stringResource(Res.string.unknown),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                            )
                            PlayerArtistLine(
                                artists = displaySong?.artists,
                                onNavigateToArtist = onNavigateToArtist,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.7f),
                                iterations = 0,
                            )
                        }
                        if (autoMixHandoff.hasIncoming) {
                            Column(Modifier.graphicsLayer { alpha = autoMixHandoff.incomingAlpha }) {
                                Text(
                                    text = autoMixHandoff.incomingTitle.orEmpty(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = autoMixHandoff.incomingArtists.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (canControlPlayback) {
                    Box(
                        modifier = Modifier.align(Alignment.Center).widthIn(max = 300.dp).fillMaxWidth(),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides Color.White) {
                            PlayerPrimaryControls(
                                isPlaying = isPlaying,
                                isLoading = isPlaybackLoading && contentActive,
                                playText = stringResource(Res.string.play),
                                pauseText = stringResource(Res.string.pause),
                                plainGlyphs = true,
                                onSkipPrevious = onSkipPrevious,
                                onTogglePlay = onTogglePlay,
                                onSkipNext = onSkipNext,
                                buttonHeight = 56.dp,
                                showLabels = false,
                                useRoundedRect = false,
                                playPauseFocusRequester = if (isTv) playPauseFocusRequester else null,
                            )
                        }
                    }
                }

                if (canControlPlayback && volume != null) {
                    Row(
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                .widthIn(max = 340.dp)
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = MetrolistIcons.AutoMirrored.Filled.VolumeDown,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp),
                        )
                        Slider(
                            value = volume,
                            onValueChange = onVolumeChange,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = MetrolistIcons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = bottomPadding + 16.dp, start = leftPadding + 24.dp, end = rightPadding + 24.dp)
                            .fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = formatDuration(currentSecond * 1_000L),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        if (isAutoMixing) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(bottom = 4.dp),
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(Res.string.mixing),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White.copy(alpha = 0.9f),
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 4.dp),
                        ) {
                            Text(
                                text = "-${formatDuration((duration - currentSecond * 1_000L).coerceAtLeast(0L))}",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.8f),
                            )
                            if (platform.supportsPictureInPicture) {
                                IconButton(
                                    onClick = { platform.enterPictureInPicture(isPlaying = isPlaying, hasVideo = showVideoSurface) },
                                    modifier = Modifier.size(40.dp, 32.dp),
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = MetrolistIcons.Filled.PictureInPicture,
                                        contentDescription = stringResource(Res.string.enter_pip),
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }

                            IconButton(
                                onClick = onToggleFullscreen,
                                modifier = Modifier.size(40.dp, 32.dp),
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.Default.FullscreenExit,
                                    contentDescription = stringResource(Res.string.exit_fullscreen),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    PlayerProgressSlider(
                        viewModel = viewModel,
                        duration = duration,
                        positionMs = transitionPositionMs,
                        isPlaying = isPlaying,
                        textBackgroundColor = Color.White,
                        canSeek = canControlPlayback && transitionPositionMs == null,
                        isCasting = isCasting,
                        songId = currentSong?.id,
                        showTimers = false,
                        isLive = viewModel.uiState.value.isLive,
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PlayerLikeShareButtons(
                                isLiked = isLiked,
                                onLikeClick = onToggleLike,
                                onShareClick = onShareSong,
                                onAltShareClick = onAltShareSong,
                                groupHeight = 40.dp,
                                iconSize = 20.dp,
                            )

                            PlayerConnectedButtonGroup(
                                modifier = Modifier.weight(1f, fill = false),
                                onQueueClick = onToggleQueue,
                                onLyricsClick = onToggleLyrics,
                                isLyricsActive = uiState.isLyricsVisible,
                                isQueueActive = uiState.isQueueVisible,
                                isShuffled = uiState.isShuffleOn,
                                onShuffleClick = onToggleShuffle.takeIf { canControlPlayback },
                                onRepeatClick = onToggleRepeat.takeIf { canControlPlayback },
                                repeatMode =
                                    when (uiState.repeatMode) {
                                        1 -> RepeatMode.ONE
                                        2 -> RepeatMode.ALL
                                        else -> RepeatMode.OFF
                                    },
                                onSleepTimerClick = onShowSleepTimer.takeIf { canControlPlayback && showSleepTimerButton },
                                isSleepTimerActive = sleepTimerState.isActive,
                                sleepTimerDisplay =
                                    sleepTimerState.remainingMs
                                        ?.takeIf { sleepTimerState.isActive }
                                        ?.let(::formatSleepTimerRemaining),
                                sleepTimerContentDescription = sleepTimerContentDescription(sleepTimerState),
                                onSubtitleClick = onToggleSubtitle,
                                isSubtitleActive = uiState.isSubtitleActive,
                                onCastClick = onOpenCast.takeIf { canControlPlayback },
                                isCasting = isCasting,
                                touchTarget = 40.dp,
                                iconTint = Color.White,
                                fabAccent = fabAccent,
                            )
                        }

                        IconButton(
                            onClick = onShowPlayerMenu,
                            modifier = Modifier.size(40.dp).navigationPopupSource(),
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                MetrolistIcons.Default.MoreVert,
                                contentDescription = stringResource(Res.string.more_options),
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SubtitleOverlay(
    uiState: PlayerViewModel.PlayerUiState,
    currentPositionFlow: StateFlow<Long>,
    isPlaying: Boolean,
    isCasting: Boolean,
    isBuffering: Boolean = false,
    offset: IntOffset,
    onOffsetChange: (IntOffset) -> Unit,
) {
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var subtitleSize by remember { mutableStateOf(IntSize.Zero) }
    val boundedOffset = clampSubtitleOffset(offset, viewportSize, subtitleSize)
    val latestOffset by rememberUpdatedState(boundedOffset)
    val resetLabel = stringResource(Res.string.reset)
    val latestOnOffsetChange by rememberUpdatedState(onOffsetChange)
    val lyrics = uiState.lyrics
    if (!LyricsUtils.hasPlaybackTiming(lyrics)) return
    val lyricsOffsetMs = uiState.lyricsOffsetMs
    val playerSession = LocalPlayerSession.current
    val lyricsPositionState =
        rememberCaptionLyricsPositionState(
            lyrics = lyrics,
            currentPositionFlow = currentPositionFlow,
            positionReader = playerSession?.let { it::currentPositionMs },
            playbackSpeed = playerSession?.playbackSpeedFlow?.collectAsState()?.value ?: Settings.shared.playbackSpeed,
            isPlaying = isPlaying,
            enabled = LocalPlayerPositionActive.current,
            songId = uiState.currentSong?.id,
            timingOffsetMs = lyricsOffsetMs,
            isCasting = isCasting,
            isBuffering = isBuffering,
            finalLineDurationMs = LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS,
        )

    val currentLineIndex by remember(lyrics, lyricsPositionState) {
        derivedStateOf(structuralEqualityPolicy()) { LyricsUtils.findCurrentLineIndex(lyrics, lyricsPositionState.value) }
    }
    val currentLine = lyrics.getOrNull(currentLineIndex)
    val nextLine = lyrics.getOrNull(currentLineIndex + 1)

    val lineEndTime =
        if (currentLine != null) {
            LyricsUtils.getLineEndTime(currentLine, nextLine, LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS)
        } else {
            0L
        }

    val isVisible by remember(lyrics, currentLineIndex, currentLine, nextLine, lineEndTime, lyricsPositionState) {
        derivedStateOf(structuralEqualityPolicy()) {
            val lyricsPosition = lyricsPositionState.value
            val inSignificantGap =
                currentLine != null &&
                    nextLine != null &&
                    lyricsPosition > lineEndTime &&
                    (nextLine.time - lineEndTime) > 5000L
            val afterLastLine = currentLine != null && nextLine == null && lyricsPosition > lineEndTime + 2000L
            val isBeforeFirstLine =
                currentLineIndex == -1 &&
                    (lyrics.firstOrNull()?.time ?: 0L) > 5000L &&
                    lyricsPosition < (lyrics.firstOrNull()?.time ?: 0L)
            currentLine != null && !inSignificantGap && !afterLastLine && !isBeforeFirstLine
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(bottom = 64.dp, start = 32.dp, end = 32.dp)
                .onSizeChanged { viewportSize = it },
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = isVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier =
                Modifier
                    .offset { boundedOffset }
                    .onSizeChanged { subtitleSize = it }
                    .semantics {
                        customActions =
                            listOf(
                                CustomAccessibilityAction(resetLabel) {
                                    latestOnOffsetChange(IntOffset.Zero)
                                    true
                                },
                            )
                    }.pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { latestOnOffsetChange(IntOffset.Zero) })
                    }.pointerInput(viewportSize, subtitleSize) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            latestOnOffsetChange(
                                clampSubtitleOffset(
                                    IntOffset(
                                        (latestOffset.x + dragAmount.x).roundToInt(),
                                        (latestOffset.y + dragAmount.y).roundToInt(),
                                    ),
                                    viewportSize,
                                    subtitleSize,
                                ),
                            )
                        }
                    },
        ) {
            Surface(
                color = lerp(MaterialTheme.colorScheme.secondaryContainer, Color.Black, 0.25f).copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.large,
                modifier =
                    Modifier
                        .wrapContentSize(Alignment.Center)
                        .animateContentSize(animationSpec = tween(200))
                        .widthIn(min = 120.dp, max = 600.dp),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = currentLine to lineEndTime,
                        transitionSpec = {
                            (fadeIn(animationSpec = tween(200)) + slideInVertically(initialOffsetY = { it / 4 }))
                                .togetherWith(fadeOut(animationSpec = tween(200)))
                        },
                        label = "subtitleContentSwitch",
                    ) { (line, displayedLineEndTime) ->
                        if (line != null) {
                            val isActive by remember(line, displayedLineEndTime, lyricsPositionState) {
                                derivedStateOf(structuralEqualityPolicy()) { lyricsPositionState.value in line.time..displayedLineEndTime }
                            }
                            val style =
                                MaterialTheme.typography.titleMedium.copy(
                                    fontSize = Settings.shared.subtitleTextSize.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = LyricsUtils.textAlignment(Settings.shared.activeLyricsTextPosition),
                                )
                            ActiveLyricsLineContent(
                                entry = line,
                                isActive = isActive,
                                positionProvider = { lyricsPositionState.value },
                                lineEndTimeMs = displayedLineEndTime,
                                isPlaying = isPlaying,
                                textColor = Color.White,
                                lyricStyle = style,
                                textMeasurer = rememberTextMeasurer(),
                                alignment = LyricsUtils.textAlignment(Settings.shared.activeLyricsTextPosition),
                                fillWidth = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerCircleButton(
    onClick: () -> Unit,
    background: Color,
    content: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// Apple Music-style split layout: artwork on top, then title row with circle buttons, slider,
// times, plain transport glyphs, volume lane and the lyrics / cast / queue circle row.
@Composable
private fun AppleStyleSplitControls(
    viewModel: PlayerViewModel,
    displaySong: PlayerViewModel.SongUiModel?,
    isPlaying: Boolean,
    duration: Long,
    isLiked: Boolean,
    onToggleLike: () -> Unit,
    onShowPlayerMenu: () -> Unit,
    onShareSong: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onOpenCast: () -> Unit,
    isCasting: Boolean,
    canControlPlayback: Boolean,
    isLyricsActive: Boolean,
    isQueueActive: Boolean,
    volume: Float?,
    onVolumeChange: (Float) -> Unit,
    onShowAutoMixEditor: (() -> Unit)?,
    isAutoMixing: Boolean,
    transitionPositionMs: Long?,
    onNavigateToArtist: (String) -> Unit,
) {
    val currentSecond by viewModel.currentPosition.collectPlaybackDisplayState(true) { it.coerceAtLeast(0L) / 1_000L }
    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive()
    val contentColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = contentColor.copy(alpha = 0.6f)
    val chipBackground = contentColor.copy(alpha = 0.08f)
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val metadataUiState by viewModel.uiState.collectAsState()
    val autoMixHandoff = rememberAutoMixMetadataHandoff(metadataUiState)
    Box(Modifier.fillMaxSize()) {
        // Sheet-style drag handle: tapping it dismisses the fullscreen player.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .size(56.dp, 5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(contentColor.copy(alpha = 0.25f))
                .clickable(interactionSource = null, indication = null) { onToggleFullscreen() },
        )
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onShowAutoMixEditor != null && Settings.shared.autoMixEnabled) {
                PlayerCircleButton(onClick = onShowAutoMixEditor, background = chipBackground) {
                    Icon(
                        MetrolistIcons.Outlined.AutoAwesome,
                        contentDescription = stringResource(Res.string.automix),
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            PlayerCircleButton(onClick = onShareSong, background = chipBackground) {
                Icon(
                    MetrolistIcons.Default.Share,
                    contentDescription = stringResource(Res.string.share),
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = autoMixHandoff.outgoingAlpha }) {
                        Text(
                            text = displaySong?.title ?: stringResource(Res.string.unknown),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        PlayerArtistLine(
                            artists = displaySong?.artists,
                            onNavigateToArtist = onNavigateToArtist,
                            style = MaterialTheme.typography.titleMedium,
                            color = mutedColor,
                            iterations = 0,
                        )
                    }
                    if (autoMixHandoff.hasIncoming) {
                        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = autoMixHandoff.incomingAlpha }) {
                            Text(
                                text = autoMixHandoff.incomingTitle.orEmpty(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = autoMixHandoff.incomingArtists.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = mutedColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                PlayerCircleButton(onClick = onToggleLike, background = chipBackground) {
                    Icon(
                        if (isLiked) MetrolistIcons.Default.Favorite else MetrolistIcons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(Res.string.action_like),
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                PlayerCircleButton(onClick = onShowPlayerMenu, background = chipBackground) {
                    Icon(
                        MetrolistIcons.Default.MoreHoriz,
                        contentDescription = stringResource(Res.string.more_options),
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            PlayerProgressSlider(
                viewModel = viewModel,
                duration = duration,
                positionMs = transitionPositionMs,
                isPlaying = isPlaying,
                textBackgroundColor = contentColor,
                canSeek = canControlPlayback && transitionPositionMs == null,
                isCasting = isCasting,
                songId = displaySong?.id,
                showTimers = false,
                isLive = viewModel.uiState.value.isLive,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatDuration(currentSecond * 1_000L), style = MaterialTheme.typography.labelLarge, color = mutedColor)
                if (isAutoMixing) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            MetrolistIcons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(stringResource(Res.string.mixing), style = MaterialTheme.typography.labelLarge, color = contentColor)
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                Text(
                    "-" + formatDuration((duration - currentSecond * 1_000L).coerceAtLeast(0L)),
                    style = MaterialTheme.typography.labelLarge,
                    color = mutedColor,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (canControlPlayback) viewModel.previous() }, modifier = Modifier.size(52.dp)) {
                    Icon(
                        MetrolistIcons.Rounded.SkipPrevious,
                        contentDescription = stringResource(Res.string.previous),
                        tint = contentColor,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.width(28.dp))
                IconButton(onClick = { if (canControlPlayback) viewModel.togglePlayPause() }, modifier = Modifier.size(64.dp)) {
                    if (isPlaybackLoading) {
                        LoadingIndicator(color = contentColor, modifier = Modifier.size(28.dp))
                    } else {
                        Icon(
                            if (isPlaying) MetrolistIcons.Filled.Pause else MetrolistIcons.Filled.PlayArrow,
                            contentDescription = stringResource(if (isPlaying) Res.string.pause else Res.string.play),
                            tint = contentColor,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                Spacer(Modifier.width(28.dp))
                IconButton(onClick = { if (canControlPlayback) viewModel.next() }, modifier = Modifier.size(52.dp)) {
                    Icon(
                        MetrolistIcons.Rounded.SkipNext,
                        contentDescription = stringResource(Res.string.next),
                        tint = contentColor,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            if (volume != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        MetrolistIcons.AutoMirrored.Filled.VolumeDown,
                        contentDescription = null,
                        tint = mutedColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Slider(value = volume, onValueChange = onVolumeChange, modifier = Modifier.weight(1f))
                    Icon(
                        MetrolistIcons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = mutedColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayerCircleButton(onClick = onToggleLyrics, background = if (isLyricsActive) accent else Color.Transparent) {
                    Icon(
                        MetrolistIcons.Default.Lyrics,
                        contentDescription = stringResource(Res.string.lyrics),
                        tint = if (isLyricsActive) onAccent else contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(36.dp))
                PlayerCircleButton(onClick = onOpenCast, background = if (isCasting) chipBackground else Color.Transparent) {
                    Icon(
                        if (isCasting) MetrolistIcons.Filled.Devices else MetrolistIcons.Outlined.Devices,
                        contentDescription = stringResource(Res.string.cast),
                        tint = contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(36.dp))
                PlayerCircleButton(onClick = onToggleQueue, background = if (isQueueActive) accent else Color.Transparent) {
                    Icon(
                        MetrolistIcons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = stringResource(Res.string.queue),
                        tint = if (isQueueActive) onAccent else contentColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
