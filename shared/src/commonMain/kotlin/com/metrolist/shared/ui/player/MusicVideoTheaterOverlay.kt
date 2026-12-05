@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
@file:Suppress("FunctionName")

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.exit_fullscreen
import com.metrolist.shared.generated.resources.lyrics
import com.metrolist.shared.generated.resources.more_options
import com.metrolist.shared.generated.resources.mv_theater_loading
import com.metrolist.shared.generated.resources.mv_theater_retry
import com.metrolist.shared.generated.resources.mv_theater_return_audio
import com.metrolist.shared.generated.resources.mv_theater_unavailable
import com.metrolist.shared.generated.resources.pause
import com.metrolist.shared.generated.resources.play
import com.metrolist.shared.generated.resources.queue
import com.metrolist.shared.generated.resources.repeat
import com.metrolist.shared.generated.resources.shuffle
import com.metrolist.shared.generated.resources.unknown
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.PlayerLikeShareButtons
import com.metrolist.shared.ui.components.PlayerPrimaryControls
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds

/**
 * Dedicated Desktop-style full-screen Theater MV Player overlay.
 * Pops out immediately when the user taps the Video button in the player, displaying
 * edge-to-edge video playback on pure black with bottom transport bar, lyrics/queue drawer,
 * and live captions.
 */
@Composable
internal fun MusicVideoTheaterOverlay(
    viewModel: PlayerViewModel,
    currentSong: PlayerViewModel.SongUiModel?,
    isPlaying: Boolean,
    duration: Long,
    isLiked: Boolean,
    uiState: PlayerViewModel.PlayerUiState,
    isVideoModeActive: Boolean,
    isVideoResolving: Boolean,
    hasVideoResource: Boolean,
    videoError: String?,
    isCasting: Boolean,
    isBuffering: Boolean,
    canControlPlayback: Boolean,
    onClose: () -> Unit,
    onRetryVideo: () -> Unit,
    onToggleLike: () -> Unit,
    onShareSong: () -> Unit,
    onAltShareSong: ((onCopied: () -> Unit) -> Unit)? = null,
    onShowPlayerMenu: () -> Unit,
    onShowSleepTimer: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    displaySong: PlayerViewModel.SongUiModel? = currentSong,
    transitionPositionMs: Long? = null,
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    var showLyricsDrawer by remember { mutableStateOf(false) }
    var showQueueDrawer by remember { mutableStateOf(false) }
    var subtitleOffset by remember { mutableStateOf(IntOffset.Zero) }

    val platform = LocalPlayerPlatform.current
    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive()
    val videoReadyToDisplay = isVideoModeActive && hasVideoResource

    LaunchedEffect(isPlaying, isPlaybackLoading, controlsVisible, interactionNonce, videoReadyToDisplay, showLyricsDrawer, showQueueDrawer) {
        if (videoReadyToDisplay && isPlaying && !isPlaybackLoading && controlsVisible && !showLyricsDrawer && !showQueueDrawer) {
            delay(4500.milliseconds)
            controlsVisible = false
        }
    }

    val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()
    val topPadding = systemBarsPadding.calculateTopPadding()
    val bottomPadding = systemBarsPadding.calculateBottomPadding()
    val startPadding = systemBarsPadding.calculateStartPadding(LayoutDirection.Ltr)
    val endPadding = systemBarsPadding.calculateEndPadding(LayoutDirection.Ltr)

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black),
    ) {
        val isWideTheater = maxWidth >= 680.dp
        val isSplitOpen = isWideTheater && (showLyricsDrawer || showQueueDrawer)

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Main video stage
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            controlsVisible = !controlsVisible
                            interactionNonce++
                        },
                contentAlignment = Alignment.Center,
            ) {
                if (videoReadyToDisplay) {
                    val stageModifier =
                        if (isSplitOpen) {
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(16.dp))
                        } else {
                            Modifier.fillMaxSize()
                        }
                    platform.MusicVideoSurface(
                        modifier = stageModifier,
                        cornerRadius = if (isSplitOpen) 16.dp else 0.dp,
                        fillContainer = false,
                        showControls = false,
                        useSurfaceView = false,
                        onFullscreenClick = null,
                        onPiPClick = null,
                    )
                } else {
                    // Dimmed cover backdrop while resolving or when unavailable
                    if (currentSong?.displayThumbnail != null) {
                        AsyncImage(
                            url = currentSong.displayThumbnail,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(0.28f),
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        if (isVideoResolving) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = stringResource(Res.string.mv_theater_loading),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Icon(
                                imageVector = MetrolistIcons.Outlined.SmartDisplay,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(48.dp),
                            )
                            Text(
                                text = videoError?.takeUnless { it == "NO_VIDEO" } ?: stringResource(Res.string.mv_theater_unavailable),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = onRetryVideo,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                ) {
                                    Text(stringResource(Res.string.mv_theater_retry))
                                }
                                Button(
                                    onClick = onClose,
                                    colors =
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                ) {
                                    Text(stringResource(Res.string.mv_theater_return_audio))
                                }
                            }
                        }
                    }
                }

                // Live synced subtitles overlay when CC is toggled on
                if (uiState.isSubtitleActive && !showLyricsDrawer) {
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

                // Top + Bottom Theater Controls Overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = controlsVisible || !videoReadyToDisplay,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top bar scrim + Back button (matching Desktop image-7.png)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.72f),
                                                Color.Transparent,
                                            ),
                                        ),
                                    ).padding(
                                        top = topPadding + 10.dp,
                                        start = startPadding + 14.dp,
                                        end = endPadding + 14.dp,
                                        bottom = 24.dp,
                                    ),
                        ) {
                            IconButton(
                                onClick = onClose,
                                modifier = Modifier.size(44.dp),
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = MetrolistIcons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(Res.string.close),
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        // Bottom Desktop-style bar (matching image-7.png)
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.78f),
                                                Color.Black.copy(alpha = 0.94f),
                                            ),
                                        ),
                                    ).padding(
                                        start = startPadding + 18.dp,
                                        end = endPadding + 18.dp,
                                        top = 28.dp,
                                        bottom = bottomPadding + 14.dp,
                                    ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PlayerProgressSlider(
                                viewModel = viewModel,
                                duration = duration,
                                positionMs = transitionPositionMs,
                                isPlaying = isPlaying,
                                textBackgroundColor = Color.White,
                                canSeek = canControlPlayback && transitionPositionMs == null,
                                isCasting = isCasting,
                                songId = currentSong?.id,
                                showTimers = true,
                                isLive = uiState.isLive,
                            )

                            if (isWideTheater) {
                                // Wide iPad / Landscape single-row bar matching Desktop image-7.png
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // Left: Cover + Title + Artist + Share / Heart / More
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        if (currentSong?.displayThumbnail != null) {
                                            AsyncImage(
                                                url = currentSong.displayThumbnail,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier =
                                                    Modifier
                                                        .size(44.dp)
                                                        .clip(RoundedCornerShape(8.dp)),
                                            )
                                        }
                                        Column(modifier = Modifier.widthIn(min = 72.dp, max = 180.dp)) {
                                            Text(
                                                text = displaySong?.title ?: stringResource(Res.string.unknown),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            PlayerArtistLine(
                                                artists = displaySong?.artists,
                                                onNavigateToArtist = {
                                                    onClose()
                                                    onNavigateToArtist(it)
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.72f),
                                                iterations = 0,
                                            )
                                        }
                                        PlayerLikeShareButtons(
                                            isLiked = isLiked,
                                            onLikeClick = {
                                                interactionNonce++
                                                onToggleLike()
                                            },
                                            onShareClick = {
                                                interactionNonce++
                                                onShareSong()
                                            },
                                            onAltShareClick = onAltShareSong,
                                            groupHeight = 36.dp,
                                            iconSize = 18.dp,
                                        )
                                        TheaterBarPillIcon(
                                            icon = MetrolistIcons.Default.MoreVert,
                                            contentDescription = stringResource(Res.string.more_options),
                                            active = false,
                                            isCircle = true,
                                            onClick = {
                                                interactionNonce++
                                                onShowPlayerMenu()
                                            },
                                        )
                                    }

                                    // Center: Previous / Big Pill Play-Pause / Next
                                    if (canControlPlayback) {
                                        Box(
                                            modifier = Modifier.widthIn(min = 210.dp, max = 270.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            PlayerPrimaryControls(
                                                isPlaying = isPlaying,
                                                isLoading = isPlaybackLoading,
                                                playText = stringResource(Res.string.play),
                                                pauseText = stringResource(Res.string.pause),
                                                onSkipPrevious = {
                                                    interactionNonce++
                                                    viewModel.previous()
                                                },
                                                onTogglePlay = {
                                                    interactionNonce++
                                                    viewModel.togglePlayPause()
                                                },
                                                onSkipNext = {
                                                    interactionNonce++
                                                    viewModel.next()
                                                },
                                                buttonHeight = 46.dp,
                                                showLabels = true,
                                                useRoundedRect = Settings.shared.useRoundedRectPlayButton,
                                            )
                                        }
                                    }

                                    // Right: Queue / Lyrics / Shuffle / Repeat / Active Video / CC / Exit
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            TheaterBarPillIcon(
                                                icon = MetrolistIcons.AutoMirrored.Rounded.QueueMusic,
                                                contentDescription = stringResource(Res.string.queue),
                                                active = showQueueDrawer,
                                                onClick = {
                                                    interactionNonce++
                                                    showQueueDrawer = !showQueueDrawer
                                                    if (showQueueDrawer) showLyricsDrawer = false
                                                },
                                            )
                                            TheaterBarPillIcon(
                                                icon = MetrolistIcons.Default.Lyrics,
                                                contentDescription = stringResource(Res.string.lyrics),
                                                active = showLyricsDrawer,
                                                onClick = {
                                                    interactionNonce++
                                                    showLyricsDrawer = !showLyricsDrawer
                                                    if (showLyricsDrawer) showQueueDrawer = false
                                                },
                                            )
                                            if (canControlPlayback) {
                                                TheaterBarPillIcon(
                                                    icon = MetrolistIcons.Rounded.Shuffle,
                                                    contentDescription = stringResource(Res.string.shuffle),
                                                    active = uiState.isShuffleOn,
                                                    onClick = {
                                                        interactionNonce++
                                                        viewModel.toggleShuffle()
                                                    },
                                                )
                                                TheaterBarPillIcon(
                                                    icon =
                                                        if (uiState.repeatMode == 1) {
                                                            MetrolistIcons.Rounded.RepeatOne
                                                        } else {
                                                            MetrolistIcons.Rounded.Repeat
                                                        },
                                                    contentDescription = stringResource(Res.string.repeat),
                                                    active = uiState.repeatMode != 0,
                                                    onClick = {
                                                        interactionNonce++
                                                        viewModel.toggleRepeat()
                                                    },
                                                )
                                            }
                                            // Highlighted Video toggle button (matching gold button in image-7.png)
                                            TheaterBarPillIcon(
                                                icon = MetrolistIcons.Filled.SmartDisplay,
                                                contentDescription = stringResource(Res.string.mv_theater_return_audio),
                                                active = true,
                                                onClick = onClose,
                                            )
                                            TheaterBarPillIcon(
                                                icon = MetrolistIcons.Default.ClosedCaption,
                                                contentDescription = stringResource(Res.string.lyrics),
                                                active = uiState.isSubtitleActive,
                                                onClick = {
                                                    interactionNonce++
                                                    viewModel.setSubtitleActive(!uiState.isSubtitleActive)
                                                },
                                            )
                                            TheaterBarPillIcon(
                                                icon = MetrolistIcons.Default.FullscreenExit,
                                                contentDescription = stringResource(Res.string.exit_fullscreen),
                                                active = false,
                                                onClick = onClose,
                                            )
                                        }
                                    }
                                }
                            } else {
                                // Compact iPhone / Portrait 2-row layout
                                if (canControlPlayback) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(modifier = Modifier.widthIn(max = 260.dp)) {
                                            PlayerPrimaryControls(
                                                isPlaying = isPlaying,
                                                isLoading = isPlaybackLoading,
                                                playText = stringResource(Res.string.play),
                                                pauseText = stringResource(Res.string.pause),
                                                onSkipPrevious = {
                                                    interactionNonce++
                                                    viewModel.previous()
                                                },
                                                onTogglePlay = {
                                                    interactionNonce++
                                                    viewModel.togglePlayPause()
                                                },
                                                onSkipNext = {
                                                    interactionNonce++
                                                    viewModel.next()
                                                },
                                                buttonHeight = 46.dp,
                                                showLabels = true,
                                                useRoundedRect = Settings.shared.useRoundedRectPlayButton,
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        if (currentSong?.displayThumbnail != null) {
                                            AsyncImage(
                                                url = currentSong.displayThumbnail,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier =
                                                    Modifier
                                                        .size(38.dp)
                                                        .clip(RoundedCornerShape(8.dp)),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = displaySong?.title ?: stringResource(Res.string.unknown),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            PlayerArtistLine(
                                                artists = displaySong?.artists,
                                                onNavigateToArtist = {
                                                    onClose()
                                                    onNavigateToArtist(it)
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.72f),
                                                iterations = 0,
                                            )
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TheaterBarPillIcon(
                                            icon = MetrolistIcons.Filled.SmartDisplay,
                                            contentDescription = stringResource(Res.string.mv_theater_return_audio),
                                            active = true,
                                            onClick = onClose,
                                        )
                                        TheaterBarPillIcon(
                                            icon = MetrolistIcons.Default.ClosedCaption,
                                            contentDescription = stringResource(Res.string.lyrics),
                                            active = uiState.isSubtitleActive,
                                            onClick = {
                                                interactionNonce++
                                                viewModel.setSubtitleActive(!uiState.isSubtitleActive)
                                            },
                                        )
                                        TheaterBarPillIcon(
                                            icon = MetrolistIcons.Default.MoreVert,
                                            contentDescription = stringResource(Res.string.more_options),
                                            active = false,
                                            onClick = {
                                                interactionNonce++
                                                onShowPlayerMenu()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right-side split drawer for Lyrics / Queue (Desktop / iPad landscape)
            AnimatedVisibility(
                visible = isSplitOpen,
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
                modifier = Modifier.fillMaxHeight().fillMaxWidth(0.36f),
            ) {
                Surface(
                    color = Color(0xFF141414),
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(top = topPadding + 16.dp, bottom = bottomPadding + 16.dp, end = endPadding + 16.dp),
                ) {
                    if (showLyricsDrawer) {
                        Box(modifier = Modifier.fillMaxSize().padding(20.dp)) {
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
                        }
                    } else if (showQueueDrawer) {
                        QueueScreen(
                            onClose = { showQueueDrawer = false },
                            onShowSleepTimer = onShowSleepTimer,
                            onNavigateToArtist = {
                                onClose()
                                onNavigateToArtist(it)
                            },
                            modifier = Modifier.fillMaxSize(),
                            viewModel = viewModel,
                            backHandlerEnabled = false,
                            handleDismissalBack = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TheaterBarPillIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    isCircle: Boolean = false,
    onClick: () -> Unit,
) {
    val containerColor =
        if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.White.copy(alpha = 0.14f)
        }
    val contentColor =
        if (active) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            Color.White
        }
    Surface(
        color = containerColor,
        shape = if (isCircle) CircleShape else RoundedCornerShape(10.dp),
        modifier =
            Modifier
                .size(width = if (isCircle) 36.dp else 38.dp, height = 34.dp)
                .clip(if (isCircle) CircleShape else RoundedCornerShape(10.dp))
                .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}
