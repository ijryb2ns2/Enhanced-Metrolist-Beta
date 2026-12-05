/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.min

/**
 * Ambient rim light along the screen edges.
 *
 * The glow takes its two colours from the artwork, breathes slowly and pulses whenever a new
 * lyric word starts, which stands in for beat sync without analysing the audio.
 */
@Composable
internal fun AmbientRimGlow(
    colors: List<Color>,
    intensity: Float,
    thickness: Float,
    pulseKey: Int,
    pulseEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryTarget = colors.firstOrNull() ?: return
    val secondaryTarget = colors.getOrNull(1) ?: primaryTarget
    val primary by animateColorAsState(
        targetValue = primaryTarget,
        animationSpec = tween(durationMillis = 900),
        label = "AmbientGlowPrimary",
    )
    val secondary by animateColorAsState(
        targetValue = secondaryTarget,
        animationSpec = tween(durationMillis = 900),
        label = "AmbientGlowSecondary",
    )
    val breathTransition = rememberInfiniteTransition(label = "AmbientGlowBreath")
    val breath by breathTransition.animateFloat(
        initialValue = 0.76f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = FastOutLinearInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "AmbientGlowBreathValue",
    )
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(pulseKey, pulseEnabled) {
        if (pulseEnabled && pulseKey > 0) {
            pulse.snapTo(1f)
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 620, easing = FastOutLinearInEasing),
            )
        }
    }

    Canvas(modifier = modifier) {
        val edge = thickness.coerceIn(0.02f, 0.5f) * min(size.width, size.height)
        if (edge <= 0f) return@Canvas
        val alpha = (intensity.coerceIn(0f, 1f) * breath * (0.6f + 0.4f * pulse.value)).coerceIn(0f, 1f)
        if (alpha <= 0f) return@Canvas
        val side = lerp(primary, secondary, 0.5f)
        val vertical = size.height
        val horizontal = size.width
        // Corners overlap, so they read slightly brighter like a real light source.
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to primary.copy(alpha = alpha),
                    0.4f to primary.copy(alpha = alpha * 0.34f),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = edge,
                ),
            size = Size(horizontal, edge),
            blendMode = BlendMode.Screen,
        )
        drawRect(
            brush =
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.6f to secondary.copy(alpha = alpha * 0.34f),
                    1f to secondary.copy(alpha = alpha),
                    startY = vertical - edge,
                    endY = vertical,
                ),
            topLeft = Offset(0f, vertical - edge),
            size = Size(horizontal, edge),
            blendMode = BlendMode.Screen,
        )
        drawRect(
            brush =
                Brush.horizontalGradient(
                    0f to side.copy(alpha = alpha),
                    0.4f to side.copy(alpha = alpha * 0.34f),
                    1f to Color.Transparent,
                    startX = 0f,
                    endX = edge,
                ),
            size = Size(edge, vertical),
            blendMode = BlendMode.Screen,
        )
        drawRect(
            brush =
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.6f to side.copy(alpha = alpha * 0.34f),
                    1f to side.copy(alpha = alpha),
                    startX = horizontal - edge,
                    endX = horizontal,
                ),
            topLeft = Offset(horizontal - edge, 0f),
            size = Size(edge, vertical),
            blendMode = BlendMode.Screen,
        )
    }
}
