package com.metrolist.shared.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min

/**
 * A hairline of album-coloured light that cycles around a rounded rect forever: a faint
 * standing ring in [accent] plus a bright comet head that travels the perimeter once per
 * [cycleMillis]. Drawn inside the node bounds (optionally [inset] from them), so it works
 * both as the lyric stage frame and as the fullscreen artwork card's edge.
 */
@Composable
fun Modifier.cyclingGlowEdge(
    accent: Color,
    cornerRadius: Dp,
    inset: Dp = 0.dp,
    cycleMillis: Int = 6400,
    strength: Float = 1f,
): Modifier {
    val transition = rememberInfiniteTransition(label = "CyclingGlowEdge")
    val phase by
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(cycleMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "CyclingGlowEdgePhase",
        )
    val head = remember(accent) { lerp(accent, Color.White, 0.55f) }
    return this then
        Modifier.drawBehind {
            val inPx = inset.toPx()
            val edgeWidth = size.width - inPx * 2f
            val edgeHeight = size.height - inPx * 2f
            if (edgeWidth <= 2f || edgeHeight <= 2f) return@drawBehind
            val center = Offset(inPx + edgeWidth / 2f, inPx + edgeHeight / 2f)
            val radius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
            val topLeft = Offset(inPx, inPx)
            val box = Size(edgeWidth, edgeHeight)
            val steps = 32

            fun edgeBrush(
                alphaScale: Float,
                headBoost: Float,
            ): Brush {
                val colors = ArrayList<Color>(steps + 1)
                for (i in 0..steps) {
                    var d = i.toFloat() / steps - phase
                    d -= floor(d)
                    val dist = min(d, 1f - d)
                    val glow = exp(-(dist * dist) / (2f * 0.085f * 0.085f)).toFloat()
                    val alpha = (0.14f * alphaScale + glow * (0.28f * alphaScale + headBoost)) * strength
                    colors += lerp(accent, head, glow).copy(alpha = alpha.coerceIn(0f, 1f))
                }
                return Brush.sweepGradient(colors, center)
            }
            drawRoundRect(
                brush = edgeBrush(0.5f, 0.08f),
                topLeft = topLeft,
                size = box,
                cornerRadius = radius,
                style = Stroke(10.dp.toPx()),
            )
            drawRoundRect(
                brush = edgeBrush(0.8f, 0.3f),
                topLeft = topLeft,
                size = box,
                cornerRadius = radius,
                style = Stroke(3.5.dp.toPx()),
            )
            drawRoundRect(
                brush = edgeBrush(1f, 0.55f),
                topLeft = topLeft,
                size = box,
                cornerRadius = radius,
                style = Stroke(1.5.dp.toPx()),
            )
        }
}
