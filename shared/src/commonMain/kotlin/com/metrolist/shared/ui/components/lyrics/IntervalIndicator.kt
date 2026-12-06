/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.components.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.ui.components.lyrics.words.withLyricsMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds

private val GapEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
private const val GAP_SHOW_DELAY_MS = 200L
private const val GAP_FADE_MS = 200
private const val GAP_HIDE_FADE_DELAY_MS = 280L
private const val GAP_ENDED_MS = 520
private const val GAP_CLOSE_MS = 560L
private const val DOTS_COUNT = 3
private const val DOTS_BREATH_CYCLE_MS = 1800

internal val IntervalIndicatorHeight = 52.dp

/**
 * Apple Music-style three pulsing dots for song intros and instrumental interludes.
 * Progress across [0f..1f] lights the dots left-to-right while a gentle wave breathes while playing.
 */
@Composable
internal fun LyricsThreeDotsIndicator(
    progress: () -> Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    dotSize: Dp = 11.dp,
    dotSpacing: Dp = 9.dp,
) {
    val breathTransition = rememberInfiniteTransition(label = "LyricsDotsBreath")
    val breathPhase by breathTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(DOTS_BREATH_CYCLE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "LyricsDotsPhase",
    )
    val totalWidth = dotSize * DOTS_COUNT + dotSpacing * (DOTS_COUNT - 1)
    val canvasHeight = dotSize * 1.4f
    Canvas(modifier = modifier.size(width = totalWidth, height = canvasHeight)) {
        val p = progress().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val diameterPx = dotSize.toPx()
        val spacingPx = dotSpacing.toPx()
        val baseRadius = diameterPx / 2f
        val centerY = size.height / 2f
        val segment = 1f / DOTS_COUNT
        for (i in 0 until DOTS_COUNT) {
            val segFill = ((p - i * segment) / segment).coerceIn(0f, 1f)
            val wave =
                if (isPlaying) {
                    (sin((breathPhase - i * 0.18f) * 2.0 * PI).toFloat() + 1f) * 0.5f
                } else {
                    0.2f
                }
            val dotAlpha = (0.28f + 0.54f * segFill + 0.18f * wave * (0.35f + 0.65f * segFill)).coerceIn(0.24f, 1f)
            val dotScale = 0.88f + 0.18f * segFill + if (isPlaying) 0.08f * wave else 0f
            val cx = baseRadius + i * (diameterPx + spacingPx)
            drawCircle(
                color = color.copy(alpha = dotAlpha),
                radius = baseRadius * dotScale,
                center = Offset(cx, centerY),
            )
        }
    }
}

@Composable
internal fun IntervalIndicator(
    gapStartMs: Long,
    gapEndMs: Long,
    currentPositionMs: () -> Long,
    visible: Boolean,
    surfaceVisible: Boolean = true,
    isPlaying: Boolean = true,
    animateClose: Boolean = true,
    holdOpen: Boolean = false,
    delayedClose: Boolean = true,
    onLayoutShift: (Float) -> Unit = {},
    color: Color,
    contentAlignment: Alignment = Alignment.CenterStart,
    modifier: Modifier = Modifier,
) {
    val animAlpha = remember { Animatable(0f) }
    val animScale = remember { Animatable(if (visible) 1f else 0f) }
    var open by remember { mutableStateOf(visible) }

    LaunchedEffect(visible, animateClose) {
        withLyricsMotion {
            if (visible) {
                open = true
                animScale.snapTo(1f)
                delay(GAP_SHOW_DELAY_MS.milliseconds)
                animAlpha.animateTo(1f, tween(GAP_FADE_MS, easing = GapEase))
            } else if (animateClose) {
                coroutineScope {
                    if (animAlpha.value > 0f) {
                        launch {
                            delay(GAP_HIDE_FADE_DELAY_MS.milliseconds)
                            animAlpha.animateTo(0f, tween(GAP_FADE_MS, easing = GapEase))
                        }
                    }
                    launch {
                        animScale.snapTo(1f)
                        animScale.animateTo(
                            0f,
                            keyframes {
                                durationMillis = GAP_ENDED_MS
                                1f at 0 using GapEase
                                1.12f at (GAP_ENDED_MS * 35 / 100) using GapEase
                                0f at GAP_ENDED_MS
                            },
                        )
                    }
                }
                delay((GAP_CLOSE_MS - GAP_ENDED_MS).milliseconds)
                open = false
            } else {
                animAlpha.snapTo(0f)
                animScale.snapTo(0f)
                open = false
            }
        }
    }

    LaunchedEffect(delayedClose) {
        if (!delayedClose && !visible) open = false
    }
    val expanded = visible || holdOpen || (delayedClose && open)

    val hasVisibleDots by remember { derivedStateOf { animAlpha.value > 0f } }
    val lastLayoutH = remember { intArrayOf(-1) }
    Box(
        modifier =
            modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val layoutH = if (expanded) placeable.height else 0
                    if (lastLayoutH[0] >= 0 && lastLayoutH[0] != layoutH) {
                        onLayoutShift((layoutH - lastLayoutH[0]).toFloat())
                    }
                    lastLayoutH[0] = layoutH
                    layout(placeable.width, layoutH) { placeable.place(0, 0) }
                }.height(IntervalIndicatorHeight)
                .padding(bottom = 8.dp)
                .graphicsLayer {
                    this.alpha = animAlpha.value
                    this.clip = false
                },
        contentAlignment = contentAlignment,
    ) {
        if (surfaceVisible && hasVisibleDots) {
            LyricsThreeDotsIndicator(
                progress = {
                    if (gapEndMs > gapStartMs) {
                        ((currentPositionMs() - gapStartMs).toFloat() / (gapEndMs - gapStartMs).toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                },
                isPlaying = isPlaying && visible,
                color = Color.White.copy(alpha = color.alpha),
                modifier =
                    Modifier.graphicsLayer {
                        scaleX = animScale.value
                        scaleY = animScale.value
                    },
            )
        }
    }
}
