/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.utils

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.metrolist.shared.ui.theme.gridCellShape

fun CornerBasedShape.top(): CornerBasedShape = copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))

@Composable
fun segmentedGroupShape(
    isFirst: Boolean,
    isLast: Boolean,
    pressed: Boolean,
    outer: Dp = 20.dp,
    inner: Dp = 5.dp,
): Shape {
    val spec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val top by animateDpAsState(if (isFirst || pressed) outer else inner, spec, label = "segmentTop")
    val bottom by animateDpAsState(if (isLast || pressed) outer else inner, spec, label = "segmentBottom")
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** Uses a clean rounded square for artist artwork so heads and off-center portraits are never clipped by cutouts. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun artistArtworkShape(seed: String): Shape = gridCellShape()

// Material's toShape() returns one reused Path per shape; Skiko frees it under another layer sharing the shape (#1205).
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RoundedPolygon.toPolygonShape(startAngle: Int = 0): Shape {
    val path = toPath(startAngle = startAngle)
    return remember(this, startAngle) { FittedPolygonShape(path) }
}

// Desktop Skia syncs a mutated path lazily on first read; syncing here keeps two readers from closing its builder twice (#4956).
internal fun Path.settled(): Path = apply { getBounds() }

/** Rotation can expand polygon bounds past 0..1; fit the rotated bounds to avoid covering captions. */
internal class FittedPolygonShape(
    private val sourcePath: Path,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val path = Path().apply { addPath(sourcePath) }
        val bounds = path.getBounds()
        if (bounds.width > 0f && bounds.height > 0f && size.width > 0f && size.height > 0f) {
            val scale = minOf(size.width / bounds.width, size.height / bounds.height)
            path.translate(-bounds.center)
            path.transform(Matrix().apply { scale(scale, scale) })
            path.translate(Offset(size.width / 2f, size.height / 2f))
        }
        return Outline.Generic(path.settled())
    }
}
