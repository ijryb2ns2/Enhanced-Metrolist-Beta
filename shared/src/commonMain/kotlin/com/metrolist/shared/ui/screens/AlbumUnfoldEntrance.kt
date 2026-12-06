/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.navigation.rememberNavigationMotion

/**
 * Collection entrance choreography: the tapped cover grows into a centred hero, then the
 * page unfolds out of it - two surface halves slide apart vertically while the cover
 * settles into its header slot. Every knob lives here so the feel is tunable in one place.
 */
internal const val UNFOLD_TOTAL_MS = 680
internal const val UNFOLD_HERO_FRACTION = 0.42f
internal const val UNFOLD_OPEN_START = 0.50f
internal val UNFOLD_HERO_SIZE_X = 0.62f
internal val UNFOLD_HERO_SIZE_Y = 0.46f
internal val UNFOLD_HERO_CORNER = 24.dp
internal val UNFOLD_SLOT_CORNER = 16.dp
internal val UNFOLD_HERO_START_SCALE = 0.55f
internal val UNFOLD_SHADOW_DP = 10.dp

private fun easeOutBack(t: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val u = t - 1f
    return 1f + c3 * u * u * u + c1 * u * u
}

private fun easeOutQuint(t: Float): Float = 1f - (1f - t).let { it * it * it * it * it }

private fun lerpRect(
    from: Rect,
    to: Rect,
    t: Float,
): Rect =
    Rect(
        left = from.left + (to.left - from.left) * t,
        top = from.top + (to.top - from.top) * t,
        right = from.right + (to.right - from.right) * t,
        bottom = from.bottom + (to.bottom - from.bottom) * t,
    )

/** Drives one unfold entrance per collection page instance. */
internal class CollectionUnfoldState(
    val active: Boolean,
    val progress: Float,
    val artworkRectLocal: Rect?,
    val overlayModifier: Modifier,
    val onArtworkPlaced: (LayoutCoordinates) -> Unit,
)

@Composable
internal fun rememberCollectionUnfold(pageId: String?): CollectionUnfoldState {
    val enabled = Settings.shared.albumUnfoldEnter && rememberNavigationMotion().enabled
    val progress = remember(pageId) { Animatable(1f) }
    val entered = rememberSaveable(pageId) { mutableStateOf(false) }
    var artworkWindowRect by remember { mutableStateOf<Rect?>(null) }
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(pageId) {
        if (!enabled || pageId == null || entered.value) return@LaunchedEffect
        entered.value = true
        progress.snapTo(0f)
        progress.animateTo(1f, tween(UNFOLD_TOTAL_MS))
    }
    val overlayModifier =
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { overlayOrigin = it.positionInWindow() }
    val artworkRectLocal =
        artworkWindowRect?.let { rect ->
            Rect(
                rect.left - overlayOrigin.x,
                rect.top - overlayOrigin.y,
                rect.right - overlayOrigin.x,
                rect.bottom - overlayOrigin.y,
            )
        }
    val onArtworkPlaced: (LayoutCoordinates) -> Unit = { coords ->
        val pos = coords.positionInWindow()
        artworkWindowRect = Rect(pos.x, pos.y, pos.x + coords.size.width, pos.y + coords.size.height)
    }
    return CollectionUnfoldState(
        active = enabled && progress.value < 1f,
        progress = progress.value,
        artworkRectLocal = artworkRectLocal,
        overlayModifier = overlayModifier,
        onArtworkPlaced = onArtworkPlaced,
    )
}

@Composable
internal fun CollectionUnfoldOverlay(
    thumbnail: String?,
    artworkRect: Rect?,
    progress: Float,
    surfaceColor: Color,
    modifier: Modifier = Modifier,
    targetProvider: ((widthPx: Float, heightPx: Float) -> Rect)? = null,
) {
    if (progress >= 1f) return
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val heroT = easeOutBack((progress / UNFOLD_HERO_FRACTION).coerceIn(0f, 1f))
        val open = easeOutQuint(((progress - UNFOLD_OPEN_START) / (1f - UNFOLD_OPEN_START)).coerceIn(0f, 1f))
        val side = minOf(widthPx * UNFOLD_HERO_SIZE_X, heightPx * UNFOLD_HERO_SIZE_Y)
        val hero = Rect((widthPx - side) / 2f, (heightPx - side) / 2f, (widthPx + side) / 2f, (heightPx + side) / 2f)
        val rect = lerpRect(hero, targetProvider?.invoke(widthPx, heightPx) ?: artworkRect ?: hero, open)
        val cornerPx = with(density) { (UNFOLD_HERO_CORNER + (UNFOLD_SLOT_CORNER - UNFOLD_HERO_CORNER) * open).toPx() }
        val halfHeight = with(density) { (heightPx / 2f).toDp() }
        val slide = halfHeight * open

        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(halfHeight)
                    .offset(y = -slide)
                    .background(surfaceColor),
        )
        Box(
            modifier =
                Modifier
                    .offset(y = halfHeight + slide)
                    .fillMaxWidth()
                    .height(halfHeight)
                    .background(surfaceColor),
        )
        val scale = UNFOLD_HERO_START_SCALE + (1f - UNFOLD_HERO_START_SCALE) * heroT
        val cornerDp = with(density) { cornerPx.toDp() }
        Box(
            modifier =
                Modifier
                    .offset(x = with(density) { rect.left.toDp() }, y = with(density) { rect.top.toDp() })
                    .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
                    .shadow(UNFOLD_SHADOW_DP * heroT.coerceIn(0f, 1f), RoundedCornerShape(cornerDp))
                    .graphicsLayer {
                        shape = RoundedCornerShape(cornerDp)
                        clip = true
                        val centerX = size.width / 2f
                        val centerY = size.height / 2f
                        scaleX = scale
                        scaleY = scale
                        translationX = centerX * (1f - scale)
                        translationY = centerY * (1f - scale)
                    },
        ) {
            AsyncImage(url = thumbnail, modifier = Modifier.fillMaxSize())
        }
    }
}
