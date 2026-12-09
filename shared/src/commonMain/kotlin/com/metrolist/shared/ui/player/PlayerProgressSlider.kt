/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cd_playback_position
import com.metrolist.shared.generated.resources.live
import com.metrolist.shared.generated.resources.playback_position_time
import com.metrolist.shared.playback.AutoMixWindow
import com.metrolist.shared.playback.LocalPlayerSession
import com.metrolist.shared.playback.PendingSeekPosition
import com.metrolist.shared.playback.interpolatePlaybackPosition
import com.metrolist.shared.playback.smoothPlaybackPosition
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.SliderStyle
import com.metrolist.shared.ui.components.LiveBadge
import com.metrolist.shared.ui.components.sliders.PlaybackProgressSlider
import com.metrolist.shared.ui.components.sliders.collectPlaybackDisplayState
import com.metrolist.shared.ui.components.sliders.progressAtPixel
import com.metrolist.shared.ui.components.sliders.rememberPendingSeekPosition
import com.metrolist.shared.ui.haptics.HapticEvent
import com.metrolist.shared.ui.haptics.rememberMetrolistHaptics
import com.metrolist.shared.ui.utils.LocalAppDeviceType
import com.metrolist.shared.ui.utils.isAppleMobile
import com.metrolist.shared.utils.Logger
import com.metrolist.shared.utils.formatDuration
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlayerProgressSlider(
    viewModel: PlayerViewModel,
    duration: Long,
    isPlaying: Boolean,
    textBackgroundColor: Color,
    canSeek: Boolean,
    isCasting: Boolean,
    songId: String? = null,
    showTimers: Boolean = true,
    progressColor: Color? = null,
    timerTextStyle: TextStyle = MaterialTheme.typography.labelMedium,
    isLive: Boolean = false,
    positionMs: Long? = null,
) {
    val useAppleMusicStyle = LocalAppDeviceType.current.isAppleMobile
    // Keep seeking generous while rendering the iPhone and iPad track as a medium-bold Apple Music pill.
    val active = LocalPlayerContentActive.current
    val positionActive = LocalPlayerPositionActive.current
    val canSeekCurrentTrack = canSeek && positionMs == null
    var trackWidthPx by remember { mutableIntStateOf(0) }
    val progressWidthPx = trackWidthPx
    val playerPosition by key(songId) { viewModel.currentPosition.collectWhilePlayerActive(positionActive) }
    val currentPosition = positionMs ?: playerPosition
    val playbackSpeed by viewModel.playbackSpeed.collectWhilePlayerActive(positionActive)
    val interpolationSpeed = if (isCasting) 1f else playbackSpeed
    val isPlaybackLoading by viewModel.isPlaybackLoading.collectWhilePlayerActive(positionActive)
    val playerSession = LocalPlayerSession.current
    val previewActiveFlow =
        remember(playerSession) {
            playerSession?.autoMixPreviewProgress?.map { it != null }?.distinctUntilChanged()
        }
    val isAutoMixPreviewing by previewActiveFlow?.collectAsState(initial = playerSession?.autoMixPreviewProgress?.value != null)
        ?: remember { mutableStateOf(false) }
    val rawAutoMixTransitioning by
        playerSession?.isAutoMixTransitioning?.collectAsState()
            ?: remember { mutableStateOf(false) }
    val isAutoMixTransitioning = !isAutoMixPreviewing && rawAutoMixTransitioning
    val isProgressAnimating = active && isPlaying && !isPlaybackLoading && !isLive && !isAutoMixPreviewing
    val latestPosition by rememberUpdatedState(currentPosition)
    val latestSpeed by rememberUpdatedState(interpolationSpeed)
    val latestDuration by rememberUpdatedState(duration)
    val displayedPosition by
        produceState(
            currentPosition,
            songId,
            duration,
            interpolationSpeed,
            isProgressAnimating,
            currentPosition.takeUnless { isProgressAnimating },
        ) {
            val seededPosition =
                (positionMs ?: viewModel.currentPositionMs().takeIf { positionActive && !isCasting } ?: currentPosition)
                    .coerceAtLeast(0L)
            value = seededPosition
            if (isProgressAnimating) {
                var lastFlowSample = currentPosition
                var sampledPosition = seededPosition
                var sampleFrameNanos = 0L
                while (true) {
                    withFrameNanos { frameNanos ->
                        val newSample = latestPosition
                        val backwardSeek = newSample < lastFlowSample
                        if (newSample != lastFlowSample || sampleFrameNanos == 0L) {
                            if (newSample != lastFlowSample) {
                                lastFlowSample = newSample
                                sampledPosition = newSample
                            }
                            sampleFrameNanos = frameNanos
                        }
                        val nextPosition =
                            interpolatePlaybackPosition(
                                sampledPositionMs = sampledPosition,
                                elapsedRealtimeMs = (frameNanos - sampleFrameNanos) / 1_000_000L,
                                playbackSpeed = latestSpeed,
                                durationMs = latestDuration,
                            )
                        // Small corrections from sampled native clocks should not move the thumb
                        // backwards; genuine backward seeks must still be reflected immediately.
                        value = smoothPlaybackPosition(value, nextPosition, backwardSeek)
                    }
                }
            }
        }
    // Read the rendered clock when the slider requests it, including the frame that acknowledges a seek.
    val progress = {
        if (isLive) {
            1f
        } else if (duration > 0L) {
            progressAtPixel(displayedPosition.toFloat() / duration, progressWidthPx)
        } else {
            0f
        }
    }
    val playerSecond by key(songId) {
        viewModel.currentPosition.collectPlaybackDisplayState(positionActive) { it.coerceAtLeast(0L) / 1_000L }
    }
    val currentSecond = positionMs?.coerceAtLeast(0L)?.div(1_000L) ?: playerSecond
    val playerBufferedProgress by viewModel.bufferedProgress.collectPlaybackDisplayState(positionActive) {
        progressAtPixel(it, progressWidthPx)
    }
    val bufferedProgress =
        if (positionMs != null && duration > 0L) {
            progressAtPixel(positionMs.toFloat() / duration, progressWidthPx)
        } else {
            playerBufferedProgress
        }
    var sliderValue by remember(songId, duration, isLive) { mutableFloatStateOf(0f) }
    var isDraggingSlider by remember(songId, duration, isLive) { mutableStateOf(false) }
    var pendingSeek by rememberPendingSeekPosition(
        songId = songId,
        durationMs = duration,
        enabled = canSeekCurrentTrack && !isLive && duration > 0L,
        position = { currentPosition },
        renderedPosition = { displayedPosition },
    )
    val hapticManager = rememberMetrolistHaptics()
    val displayedSecond =
        when {
            isDraggingSlider -> (sliderValue.toDouble() * duration).toLong() / 1_000L
            pendingSeek != null -> pendingSeek!!.targetMs / 1_000L
            else -> currentSecond
        }
    val elapsedText = remember(displayedSecond) { formatDuration(displayedSecond * 1_000L) }
    val durationText = remember(duration) { formatDuration(duration) }
    // AutoMix hand-over zone for the outgoing track, published by the player as soon as a plan
    // exists (null when AutoMix is off or the next track is not prepared yet).
    val autoMixWindow by
        LocalPlayerSession.current?.autoMixWindow?.collectAsState()
            ?: remember { mutableStateOf<AutoMixWindow?>(null) }
    val positionLabel = stringResource(Res.string.cd_playback_position)
    val liveLabel = stringResource(Res.string.live)
    val timeDescription =
        if (isLive) {
            stringResource(Res.string.playback_position_time, elapsedText, liveLabel)
        } else {
            stringResource(Res.string.playback_position_time, elapsedText, durationText)
        }

    Box(Modifier.fillMaxWidth()) {
        // Painted under the track: the AutoMix zone shows where this song hands over to the next,
        // pulsing luminously while an actual (non-preview) AutoMix transition is active.
        val mixWindow = autoMixWindow
        val mixGlowPulse =
            if (isAutoMixTransitioning && !isLive && active) {
                val pulseTransition = rememberInfiniteTransition(label = "sliderAutoMixPulse")
                pulseTransition
                    .animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec =
                            infiniteRepeatable(
                                animation = tween(durationMillis = 1_000, easing = FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse,
                            ),
                        label = "sliderAutoMixGlow",
                    ).value
            } else {
                0f
            }
        if (!isLive && mixWindow != null && duration > 0L) {
            val startFraction = (mixWindow.startMs.toFloat() / duration).coerceIn(0f, 1f)
            val endFraction = (mixWindow.endMs.toFloat() / duration).coerceIn(0f, 1f)
            val zoneColor = progressColor ?: MaterialTheme.colorScheme.primary
            Spacer(
                Modifier
                    .matchParentSize()
                    .drawWithContent {
                        drawContent()
                        if (endFraction > startFraction) {
                            val baseHeight = if (useAppleMusicStyle) 6.dp.toPx() else 5.dp.toPx()
                            val zoneHeight = if (isAutoMixTransitioning) baseHeight + 2.dp.toPx() else baseHeight
                            val left = size.width * startFraction
                            val right = size.width * endFraction
                            val top = (size.height - zoneHeight) / 2f
                            val width = (right - left).coerceAtLeast(1f)
                            if (isAutoMixTransitioning) {
                                val haloPad = 3.dp.toPx()
                                drawRoundRect(
                                    color = zoneColor.copy(alpha = 0.20f + 0.16f * mixGlowPulse),
                                    topLeft = Offset(left - haloPad * 0.5f, top - haloPad),
                                    size = Size(width + haloPad, zoneHeight + haloPad * 2f),
                                    cornerRadius = CornerRadius((zoneHeight + haloPad * 2f) / 2f, (zoneHeight + haloPad * 2f) / 2f),
                                )
                            }
                            val zoneAlpha =
                                if (isAutoMixTransitioning) {
                                    0.58f + 0.26f * mixGlowPulse
                                } else {
                                    0.4f
                                }
                            drawRoundRect(
                                color = zoneColor.copy(alpha = zoneAlpha),
                                topLeft = Offset(left, top),
                                size = Size(width, zoneHeight),
                                cornerRadius = CornerRadius(zoneHeight / 2f, zoneHeight / 2f),
                            )
                            drawRect(
                                color = zoneColor.copy(alpha = if (isAutoMixTransitioning) 1f else 0.9f),
                                topLeft = Offset(left, top - 1.dp.toPx()),
                                size = Size(2.dp.toPx(), zoneHeight + 2.dp.toPx()),
                            )
                        }
                    },
            )
        }

        key(songId, isLive) {
            PlaybackProgressSlider(
                modifier =
                    Modifier
                        .onSizeChanged { trackWidthPx = it.width }
                        .semantics {
                            contentDescription = positionLabel
                            stateDescription = timeDescription
                        },
                // Only seed in composition; subsequent samples update SliderState through the provider.
                value = if (isLive) 1f else remember { progress() },
                valueProvider = {
                    if (isLive) {
                        1f
                    } else if (isDraggingSlider) {
                        sliderValue
                    } else {
                        pendingSeek?.let { it.targetMs.toFloat() / duration } ?: progress()
                    }
                },
                onValueChange = { newValue ->
                    if (canSeekCurrentTrack && !isLive && duration > 0L) {
                        pendingSeek = null
                        isDraggingSlider = true
                        sliderValue = newValue
                    }
                },
                onValueChangeFinished = {
                    if (isDraggingSlider && canSeekCurrentTrack && !isLive && duration > 0L) {
                        Logger.d("Haptics", "Trigger PlayerScreen slider release value=$sliderValue")
                        hapticManager.perform(HapticEvent.CONFIRM)
                        val seek =
                            PendingSeekPosition(
                                targetMs = (sliderValue.coerceIn(0f, 1f).toDouble() * duration).toLong(),
                                previousPositionMs = viewModel.currentPosition.value,
                            )
                        if (viewModel.seekTo(sliderValue, duration, songId)) pendingSeek = seek
                    }
                    isDraggingSlider = false
                },
                enabled = canSeekCurrentTrack && !isLive && duration > 0L,
                showThumb = true,
                style = if (useAppleMusicStyle) SliderStyle.LINEAR else Settings.shared.sliderStyle,
                isPlaying = isPlaying && !isPlaybackLoading,
                bufferedFraction = if (isLive) 1f else bufferedProgress,
                animate = active,
                trackThicknessDp = if (useAppleMusicStyle) 6f else Settings.shared.sliderTrackThicknessDp,
                minimumTrackThicknessDp = if (useAppleMusicStyle) 4f else 2f,
                drawLinearThumb = false,
                expandLinearOnDrag = useAppleMusicStyle,
                colors =
                    if (isLive) {
                        val activeColor = progressColor ?: MaterialTheme.colorScheme.primary
                        val inactiveColor = activeColor.copy(alpha = 0.24f)
                        SliderDefaults.colors(
                            thumbColor = activeColor,
                            activeTrackColor = activeColor,
                            inactiveTrackColor = inactiveColor,
                            disabledThumbColor = activeColor,
                            disabledActiveTrackColor = activeColor,
                            disabledInactiveTrackColor = inactiveColor,
                        )
                    } else {
                        val activeColor = progressColor ?: MaterialTheme.colorScheme.primary
                        val inactive = activeColor.copy(alpha = activeColor.alpha * (77f / 255f))
                        SliderDefaults.colors(
                            thumbColor = activeColor,
                            activeTrackColor = activeColor,
                            inactiveTrackColor = inactive,
                            disabledThumbColor = activeColor,
                            disabledActiveTrackColor = activeColor,
                            disabledInactiveTrackColor = inactive,
                        )
                    },
            )
        }
    }

    if (showTimers) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isLive) {
                LiveBadge()
                Text(
                    text = elapsedText,
                    style = timerTextStyle,
                    color = textBackgroundColor.copy(alpha = 0.75f),
                )
            } else {
                Text(
                    text = elapsedText,
                    style = timerTextStyle,
                    color = textBackgroundColor.copy(alpha = 0.75f),
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isAutoMixTransitioning,
                        enter = fadeIn(tween(240)) + scaleIn(tween(240), initialScale = 0.90f),
                        exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.92f),
                    ) {
                        AutoMixMixingCapsule(ink = textBackgroundColor)
                    }
                }
                Text(
                    text = durationText,
                    style = timerTextStyle,
                    color = textBackgroundColor.copy(alpha = 0.75f),
                )
            }
        }
    }
}
