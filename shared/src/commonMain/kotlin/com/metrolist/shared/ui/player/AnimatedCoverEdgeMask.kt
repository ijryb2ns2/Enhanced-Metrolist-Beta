package com.metrolist.shared.ui.player

import androidx.compose.runtime.compositionLocalOf

internal enum class AnimatedCoverMaskOrientation {
    HORIZONTAL,
    VERTICAL,
}

internal data class AnimatedCoverMaskStop(
    val location: Float,
    val alpha: Float,
)

internal data class AnimatedCoverEdgeMask(
    val orientation: AnimatedCoverMaskOrientation,
    val stops: List<AnimatedCoverMaskStop>,
)

internal val LocalAnimatedCoverEdgeMask = compositionLocalOf<AnimatedCoverEdgeMask?> { null }
internal val LocalAnimatedCoverAlpha = compositionLocalOf { 1f }

internal fun interpolateAnimatedCoverMaskAlpha(
    stops: List<AnimatedCoverMaskStop>,
    t: Float,
): Float {
    if (stops.isEmpty()) return 1f
    val clamped = t.coerceIn(0f, 1f)
    if (clamped <= stops.first().location) return stops.first().alpha.coerceIn(0f, 1f)
    if (clamped >= stops.last().location) return stops.last().alpha.coerceIn(0f, 1f)
    for (i in 0 until stops.lastIndex) {
        val a = stops[i]
        val b = stops[i + 1]
        if (clamped <= b.location) {
            val span = (b.location - a.location).coerceAtLeast(1e-5f)
            val fraction = ((clamped - a.location) / span).coerceIn(0f, 1f)
            return (a.alpha + (b.alpha - a.alpha) * fraction).coerceIn(0f, 1f)
        }
    }
    return stops.last().alpha.coerceIn(0f, 1f)
}
