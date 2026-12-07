package com.metrolist.shared.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil3.Image
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Scale
import com.metrolist.shared.ui.player.LocalPlayerTrackArtwork
import com.metrolist.shared.ui.utils.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lightweight 2D visual analysis of an album cover used to automatically:
 * 1. Detect the main subject / face focal point `(focalX, focalY)` so blurred & frosted
 *    backdrops keep faces/subjects cleanly centered instead of shifted into a corner.
 * 2. Adapt frosted-glass contrast scrim opacity to bright vs dark covers so lyrics stay crisp.
 */
internal data class ArtworkSmartMetrics(
    val focalX: Float = 0.5f,
    val focalY: Float = 0.5f,
    val aspectRatio: Float = 1f,
    val headX: Float = 0.5f,
    val headY: Float = 0.38f,
    val headConfidence: Float = 0f,
    val headTopY: Float = 0f,
    val subjectTopY: Float = 0f,
    val upperFocalX: Float = focalX,
    val isAnalyzed: Boolean = false,
    val overallLuminance: Float = 0.40f,
    val landscapeLyricsLuminance: Float = 0.40f,
    val portraitLyricsLuminance: Float = 0.40f,
)

internal data class ArtworkAutoCenterTransform(
    val biasX: Float = 0f,
    val biasY: Float = 0f,
    val zoom: Float = 1f,
    val panFractionX: Float = 0f,
    val panFractionY: Float = 0f,
)

internal const val ARTWORK_HEAD_CONFIDENCE_THRESHOLD = 0.16f

internal data class ArtworkSmartAlignment(
    val biasX: Float,
    val biasY: Float,
) : Alignment {
    @Suppress("UNUSED_PARAMETER")
    override fun align(
        size: IntSize,
        space: IntSize,
        layoutDirection: LayoutDirection,
    ): IntOffset =
        IntOffset(
            ((space.width - size.width) * (biasX + 1f) * 0.5f).roundToInt(),
            ((space.height - size.height) * (biasY + 1f) * 0.5f).roundToInt(),
        )
}

/**
 * Aligns the detected head (or the main subject when no head is found) inside a cropped artwork viewport.
 * When [portraitSafe] is true (artist heroes, about photos, artist cards), vertical crops enforce a hard
 * headroom ceiling anchored above the detected head and uppermost foreground subject contour so heads,
 * tilted profiles, monochrome portraits, or hair are never pushed off the top edge by lower body regions,
 * and horizontal crops follow the upper-frame subject centroid instead of lower-body weight.
 */
internal fun computeArtworkSmartCropAlignment(
    metrics: ArtworkSmartMetrics,
    viewWidth: Float,
    viewHeight: Float,
    portraitSafe: Boolean = false,
): Alignment {
    if (!metrics.isAnalyzed || viewWidth <= 1f || viewHeight <= 1f) return Alignment.TopCenter

    val imageAspect = metrics.aspectRatio.coerceIn(0.35f, 3f)
    val viewAspect = (viewWidth / viewHeight).coerceIn(0.25f, 4f)
    val hasHead = metrics.headConfidence >= ARTWORK_HEAD_CONFIDENCE_THRESHOLD
    val focalX =
        when {
            hasHead -> metrics.headX
            portraitSafe -> metrics.upperFocalX
            else -> metrics.focalX
        }.coerceIn(0f, 1f)
    val focalY = (if (hasHead) metrics.headY else metrics.focalY).coerceIn(0f, 1f)
    val targetX = 0.5f
    val targetY = if (hasHead) 0.40f else 0.58f
    var biasX = 0f
    var biasY = 0f

    if (imageAspect > viewAspect) {
        val visibleX = (viewAspect / imageAspect).coerceIn(0.1f, 1f)
        biasX = cropBiasForFocal(focalX, visibleX, targetX)
    } else if (imageAspect < viewAspect) {
        val visibleY = (imageAspect / viewAspect).coerceIn(0.1f, 1f)
        biasY =
            if (portraitSafe) {
                portraitSafeVerticalBias(metrics, hasHead, focalY, visibleY)
            } else {
                // Favor headroom without discarding the detected main-subject focal point when no face candidate is reliable.
                cropBiasForFocal(focalY, visibleY, targetY)
            }
    }

    return ArtworkSmartAlignment(biasX, biasY)
}

private fun portraitSafeVerticalBias(
    metrics: ArtworkSmartMetrics,
    hasHead: Boolean,
    focalY: Float,
    visibleY: Float,
): Float {
    val cropSlack = (1f - visibleY).coerceAtLeast(0f)
    if (cropSlack <= 0.01f) return 0f
    val subjectTop = metrics.subjectTopY.coerceIn(0f, 1f)
    val cropStart =
        if (hasHead) {
            val headTop = metrics.headTopY.coerceIn(0f, 1f)
            // Anchor headroom to whichever starts higher: detected face top or uppermost subject contour
            // (hair, hat, monochrome/profile head). Prevents a false lower skin blob from cropping the head.
            val anchorTop = minOf(headTop, subjectTop)
            val headroomMargin = (0.14f * visibleY).coerceIn(0.05f, 0.14f)
            val maxCropStart = (anchorTop - headroomMargin).coerceAtLeast(0f)
            val desiredCropStart = focalY - 0.34f * visibleY
            minOf(desiredCropStart, maxCropStart).coerceIn(0f, cropSlack)
        } else {
            val headroomMargin = (0.10f * visibleY).coerceIn(0.05f, 0.12f)
            (subjectTop - headroomMargin).coerceIn(0f, cropSlack)
        }
    return (cropStart / cropSlack * 2f - 1f).coerceIn(-1f, 1f)
}

internal fun computeArtworkSmartCropOffset(
    metrics: ArtworkSmartMetrics,
    viewWidth: Float,
    viewHeight: Float,
): Offset {
    if (viewWidth <= 1f || viewHeight <= 1f) return Offset.Zero
    val imageAspect = metrics.aspectRatio.coerceIn(0.35f, 3f)
    val viewAspect = (viewWidth / viewHeight).coerceIn(0.25f, 4f)
    val alignment =
        if (metrics.isAnalyzed) {
            computeArtworkSmartCropAlignment(metrics, viewWidth, viewHeight) as? ArtworkSmartAlignment
                ?: return Offset.Zero
        } else {
            ArtworkSmartAlignment(0f, -1f)
        }

    return when {
        imageAspect > viewAspect -> {
            val overflow = (viewHeight * imageAspect - viewWidth).coerceAtLeast(0f)
            Offset(x = -alignment.biasX * overflow * 0.5f, y = 0f)
        }

        imageAspect < viewAspect -> {
            val overflow = (viewWidth / imageAspect - viewHeight).coerceAtLeast(0f)
            Offset(x = 0f, y = -alignment.biasY * overflow * 0.5f)
        }

        else -> {
            Offset.Zero
        }
    }
}

private fun cropBiasForFocal(
    focal: Float,
    visibleFraction: Float,
    target: Float,
): Float {
    val cropSlack = (1f - visibleFraction).coerceAtLeast(0f)
    if (cropSlack <= 0.01f) return 0f
    val cropStart = (focal - target * visibleFraction).coerceIn(0f, cropSlack)
    return (cropStart / cropSlack * 2f - 1f).coerceIn(-1f, 1f)
}

/**
 * Computes an edge-safe BiasAlignment and restrained zoom/pan transform for a `ContentScale.Crop` viewport.
 * Wide views place the focal point slightly below center; callers can instead pin the artwork's top edge so a
 * lower skin/body centroid cannot zoom or pan portrait headroom out of the frame.
 */
internal fun computeArtworkAutoCenterTransform(
    focalX: Float,
    focalY: Float,
    imageAspectRatio: Float,
    viewWidth: Float,
    viewHeight: Float,
    enabled: Boolean,
    preserveTopEdge: Boolean = false,
): ArtworkAutoCenterTransform {
    if (!enabled || viewWidth <= 1f || viewHeight <= 1f) {
        return ArtworkAutoCenterTransform()
    }
    val imgAspect = imageAspectRatio.coerceIn(0.35f, 3f)
    val viewAspect = (viewWidth / viewHeight).coerceIn(0.25f, 4f)
    val targetX = focalX.coerceIn(0.18f, 0.82f)
    val targetY = focalY.coerceIn(0.18f, 0.82f)
    val dx = targetX - 0.5f
    val dy = targetY - 0.5f

    if (viewAspect >= imgAspect) {
        // Wide viewports have vertical crop slack; default framing places the detected focal point slightly below center.
        val visibleYFraction = (imgAspect / viewAspect).coerceIn(0.1f, 1f)
        val halfSlackY = (1f - visibleYFraction) * 0.5f
        val focusFrameY = 0.58f
        val desiredTop = targetY - focusFrameY * visibleYFraction
        val calculatedBiasY =
            if (halfSlackY > 0.01f) {
                ((desiredTop - halfSlackY) / halfSlackY).coerceIn(-1f, 1f)
            } else {
                0f
            }
        val biasY = if (preserveTopEdge) -1f else calculatedBiasY

        // Keep the focal point from pulling a wide backdrop into an aggressive zoom that clips foreheads or glasses.
        val absDx = abs(dx)
        val zoomX =
            if (absDx > 0.06f) {
                (1f / (1f - 1.2f * absDx.coerceAtMost(0.10f))).coerceIn(1f, 1.12f)
            } else {
                1f
            }
        // Zoom around the artwork center, then offset just enough to keep its top edge in frame.
        val panY = if (preserveTopEdge) (zoomX - 1f) * 0.5f else 0f
        val maxPanX = (zoomX - 1f) * 0.5f
        val panX = (-dx * zoomX).coerceIn(-maxPanX, maxPanX)
        return ArtworkAutoCenterTransform(
            biasX = 0f,
            biasY = biasY,
            zoom = zoomX,
            panFractionX = panX,
            panFractionY = panY,
        )
    } else {
        // Portrait / taller viewports have horizontal crop slack; default framing may also zoom and pan vertically.
        val visibleXFraction = (viewAspect / imgAspect).coerceIn(0.1f, 1f)
        val halfSlackX = (1f - visibleXFraction) * 0.5f
        val biasX = if (halfSlackX > 0.01f) (dx / halfSlackX).coerceIn(-1f, 1f) else 0f
        val remainingDx = dx - biasX * halfSlackX

        val absDy = abs(dy)
        val zoomY =
            if (!preserveTopEdge && absDy > 0.04f) {
                (1f / (1f - 2f * absDy.coerceAtMost(0.16f))).coerceIn(1f, 1.35f)
            } else {
                1f
            }
        // Normalize the remaining focal offset to the visible crop width before zooming. Without this,
        // near-edge subjects stay noticeably off-center on tall phone viewports with narrow crop windows.
        val remainingDxOnScreen = remainingDx / visibleXFraction
        val absRemDxOnScreen = abs(remainingDxOnScreen)
        val zoomX =
            if (absRemDxOnScreen > 0.04f) {
                (1f / (1f - 2f * absRemDxOnScreen.coerceAtMost(0.14f))).coerceIn(1f, 1.32f)
            } else {
                1f
            }
        val zoom = maxOf(zoomX, zoomY).coerceIn(1f, 1.35f)
        val maxPanX = (zoom - 1f) * 0.5f
        val maxPanY = (zoom - 1f) * 0.5f
        val panX = (-remainingDxOnScreen * zoom).coerceIn(-maxPanX, maxPanX)
        // In tall views, a low skin centroid is often the torso; never pan or zoom the upper edge away.
        val panY =
            if (preserveTopEdge) {
                maxPanY
            } else {
                (-dy * zoom).coerceIn(-maxPanY, maxPanY)
            }
        return ArtworkAutoCenterTransform(
            biasX = biasX,
            biasY = 0f,
            zoom = zoom,
            panFractionX = panX,
            panFractionY = panY,
        )
    }
}

private const val SMART_ANALYSIS_SIZE = 48
private const val SMART_CACHE_MAX_ENTRIES = 64
private val smartArtworkCache = LinkedHashMap<String, ArtworkSmartMetrics>()

private fun cachedMetrics(url: String): ArtworkSmartMetrics? = smartArtworkCache[url]

private fun putCachedMetrics(
    url: String,
    metrics: ArtworkSmartMetrics,
) {
    smartArtworkCache[url] = metrics
    if (smartArtworkCache.size > SMART_CACHE_MAX_ENTRIES) {
        val oldest = smartArtworkCache.keys.firstOrNull()
        if (oldest != null) smartArtworkCache.remove(oldest)
    }
}

private fun pixelLuminance(argb: Int): Float {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

private fun pixelSaturation(
    r: Int,
    g: Int,
    b: Int,
): Float {
    val mx = maxOf(r, g, b)
    if (mx <= 0) return 0f
    val mn = minOf(r, g, b)
    return (mx - mn).toFloat() / mx.toFloat()
}

private fun isLikelySkinTone(
    r: Int,
    g: Int,
    b: Int,
): Boolean {
    if (r < 42 || g < 22 || b < 12) return false
    if (r <= g || r - g < 6 || g < b) return false
    if (maxOf(r, g, b) - minOf(r, g, b) < 12) return false
    if (r > g * 1.95f || r - b > 145) return false
    val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
    val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
    // Inclusive YCbCr skin gamut covering light through deep dark complexions while
    // rejecting terracotta/orange backdrops, vivid red coats, and bright yellow fabric.
    return cb in 74f..127f && cr in 131f..174f
}

private fun colorDistance(
    r: Int,
    g: Int,
    b: Int,
    refR: Float,
    refG: Float,
    refB: Float,
): Float {
    val dr = (r - refR) / 255f
    val dg = (g - refG) / 255f
    val db = (b - refB) / 255f
    return sqrt(dr * dr + dg * dg + db * db)
}

private data class ArtworkHeadDetection(
    val x: Float,
    val y: Float,
    val topY: Float,
    val confidence: Float,
)

/** Finds compact, textured skin-colored upper-body regions and isolates the topmost head band on tall or reclining poses. */
private fun detectArtworkHeadFocalPoint(
    skinMask: BooleanArray,
    edgeMap: FloatArray,
    sampleSize: Int,
    contentLeft: Int,
    contentTop: Int,
    contentWidth: Int,
    contentHeight: Int,
): ArtworkHeadDetection? {
    if (
        sampleSize <= 0 ||
        skinMask.size < sampleSize * sampleSize ||
        edgeMap.size < sampleSize * sampleSize ||
        contentWidth <= 0 ||
        contentHeight <= 0
    ) {
        return null
    }
    val contentRight = (contentLeft + contentWidth).coerceAtMost(sampleSize)
    val contentBottom = (contentTop + contentHeight).coerceAtMost(sampleSize)
    val visited = BooleanArray(sampleSize * sampleSize)
    val queue = IntArray(sampleSize * sampleSize)
    val normW = (contentWidth - 1).coerceAtLeast(1).toFloat()
    val normH = (contentHeight - 1).coerceAtLeast(1).toFloat()
    var best: ArtworkHeadDetection? = null

    for (startY in contentTop until contentBottom) {
        for (startX in contentLeft until contentRight) {
            val startIndex = startY * sampleSize + startX
            if (!skinMask[startIndex] || visited[startIndex]) continue

            var queueSize = 1
            queue[0] = startIndex
            visited[startIndex] = true
            var minX = startX
            var maxX = startX
            var minY = startY
            var maxY = startY
            var cursor = 0
            while (cursor < queueSize) {
                val index = queue[cursor++]
                val x = index % sampleSize
                val y = index / sampleSize
                minX = minOf(minX, x)
                maxX = maxOf(maxX, x)
                minY = minOf(minY, y)
                maxY = maxOf(maxY, y)
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val neighborX = x + dx
                        val neighborY = y + dy
                        if (
                            neighborX !in contentLeft until contentRight ||
                            neighborY !in contentTop until contentBottom
                        ) {
                            continue
                        }
                        val neighbor = neighborY * sampleSize + neighborX
                        if (skinMask[neighbor] && !visited[neighbor]) {
                            visited[neighbor] = true
                            queue[queueSize++] = neighbor
                        }
                    }
                }
            }

            val componentWidth = maxX - minX + 1
            val componentHeight = maxY - minY + 1
            val isExtendedBody =
                componentHeight > contentHeight * 0.26f || componentWidth > contentWidth * 0.34f
            val headRegionHeight =
                if (isExtendedBody) {
                    maxOf(3, (componentHeight * 0.28f).roundToInt())
                } else {
                    componentHeight
                }
            val headRegionBottom = minOf(maxY, minY + headRegionHeight - 1)
            var headCount = 0
            var headXSum = 0f
            var headYSum = 0f
            var headEdgeSum = 0f
            var headMinX = sampleSize
            var headMaxX = -1
            var headMinY = sampleSize
            var headMaxY = -1
            for (index in 0 until queueSize) {
                val pixel = queue[index]
                val x = pixel % sampleSize
                val y = pixel / sampleSize
                if (y > headRegionBottom) continue
                headCount++
                headXSum += x
                headYSum += y
                headEdgeSum += edgeMap[pixel]
                headMinX = minOf(headMinX, x)
                headMaxX = maxOf(headMaxX, x)
                headMinY = minOf(headMinY, y)
                headMaxY = maxOf(headMaxY, y)
            }
            if (headCount < 5) continue

            val headWidth = (headMaxX - headMinX + 1).coerceAtLeast(1)
            val headHeight = (headMaxY - headMinY + 1).coerceAtLeast(1)
            val aspect = headWidth.toFloat() / headHeight
            val fill = headCount.toFloat() / (headWidth * headHeight)
            val centerX = ((headXSum / headCount) - contentLeft) / normW
            val centerY = ((headYSum / headCount) - contentTop) / normH
            val topY = ((headMinY - contentTop) / normH).coerceIn(0f, 1f)
            // Keep tight top-edge heads (centerY down to 0.02) while rejecting lower-frame knees/feet.
            if (centerY !in 0.02f..0.64f) continue

            val shapeScore = (1f - abs(aspect - 0.9f) * 0.4f).coerceIn(0.30f, 1f)
            val sizeScore = (headCount / 24f).coerceIn(0.18f, 1f)
            val upperScore = (1f - (centerY - 0.18f).coerceAtLeast(0f) * 1.15f).coerceIn(0.25f, 1f)
            // Real faces carry higher internal luminance contrast (eyes/brows/mouth) than smooth walls or legs.
            val meanEdge = headEdgeSum / headCount
            val textureScore = (0.72f + meanEdge * 1.4f).coerceIn(0.72f, 1.25f)
            val tallComponentPenalty = if (componentHeight > contentHeight * 0.62f) 0.80f else 1f
            val confidence =
                (sizeScore * sqrt(fill.coerceIn(0f, 1f)) * shapeScore * upperScore * textureScore * tallComponentPenalty)
                    .coerceIn(0f, 1f)
            if (confidence > (best?.confidence ?: 0f)) {
                best = ArtworkHeadDetection(centerX.coerceIn(0f, 1f), centerY.coerceIn(0f, 1f), topY, confidence)
            }
        }
    }
    return best
}

internal fun analyzeArtworkSmartMetrics(bitmap: ImageBitmap): ArtworkSmartMetrics {
    if (bitmap.width <= 0 || bitmap.height <= 0) return ArtworkSmartMetrics()
    val sampleSize = SMART_ANALYSIS_SIZE
    val fitScale = minOf(sampleSize.toFloat() / bitmap.width, sampleSize.toFloat() / bitmap.height)
    val contentWidth = (bitmap.width * fitScale).roundToInt().coerceIn(1, sampleSize)
    val contentHeight = (bitmap.height * fitScale).roundToInt().coerceIn(1, sampleSize)
    val contentLeft = (sampleSize - contentWidth) / 2
    val contentTop = (sampleSize - contentHeight) / 2
    val contentRight = contentLeft + contentWidth
    val contentBottom = contentTop + contentHeight
    val sample = ImageBitmap(sampleSize, sampleSize)
    CanvasDrawScope().draw(
        Density(1f),
        LayoutDirection.Ltr,
        Canvas(sample),
        Size(sampleSize.toFloat(), sampleSize.toFloat()),
    ) {
        drawRect(Color.Black)
        drawImage(
            image = bitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(bitmap.width, bitmap.height),
            dstOffset = IntOffset(contentLeft, contentTop),
            dstSize = IntSize(contentWidth, contentHeight),
            filterQuality = FilterQuality.Medium,
        )
    }
    val pixels = IntArray(sampleSize * sampleSize)
    sample.readPixels(pixels)
    val luma = FloatArray(sampleSize * sampleSize) { idx -> pixelLuminance(pixels[idx]) }

    var totalLuma = 0f
    var leftLumaSum = 0f
    var leftCount = 0
    var centerLumaSum = 0f
    var centerCount = 0
    var borderR = 0f
    var borderG = 0f
    var borderB = 0f
    var borderCount = 0
    var topBorderR = 0f
    var topBorderG = 0f
    var topBorderB = 0f
    var topBorderCount = 0
    var sideBorderR = 0f
    var sideBorderG = 0f
    var sideBorderB = 0f
    var sideBorderCount = 0
    val leftMaxX = contentLeft + (contentWidth * 0.56f).roundToInt()
    val portraitMinY = contentTop + (contentHeight * 0.18f).roundToInt()
    val portraitMaxY = contentTop + (contentHeight * 0.78f).roundToInt()
    val sideUpperMaxY = contentTop + (contentHeight * 0.55f).roundToInt()
    for (y in contentTop until contentBottom) {
        for (x in contentLeft until contentRight) {
            val argb = pixels[y * sampleSize + x]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            totalLuma += luma[y * sampleSize + x]
            if (x < leftMaxX) {
                leftLumaSum += luma[y * sampleSize + x]
                leftCount++
            }
            if (y in portraitMinY until portraitMaxY) {
                centerLumaSum += luma[y * sampleSize + x]
                centerCount++
            }
            val isTopBand = y - contentTop < 2
            val isSideBand = x - contentLeft < 2 || contentRight - x <= 2
            val isBottomBand = contentBottom - y <= 2
            if (isTopBand || isSideBand || isBottomBand) {
                borderR += r
                borderG += g
                borderB += b
                borderCount++
            }
            if (isTopBand) {
                topBorderR += r
                topBorderG += g
                topBorderB += b
                topBorderCount++
            }
            if (isSideBand && y < sideUpperMaxY) {
                sideBorderR += r
                sideBorderG += g
                sideBorderB += b
                sideBorderCount++
            }
        }
    }
    if (borderCount > 0) {
        borderR /= borderCount
        borderG /= borderCount
        borderB /= borderCount
    }
    if (topBorderCount > 0) {
        topBorderR /= topBorderCount
        topBorderG /= topBorderCount
        topBorderB /= topBorderCount
    }
    if (sideBorderCount > 0) {
        sideBorderR /= sideBorderCount
        sideBorderG /= sideBorderCount
        sideBorderB /= sideBorderCount
    }

    // Measure color heterogeneity along the top edge so close-up portraits whose head/hair already
    // reach the top margin keep subjectTopY = 0 instead of trimming into hair or foreheads.
    var topBorderDistSum = 0f
    if (topBorderCount > 0) {
        val topEnd = minOf(contentBottom, contentTop + 2)
        for (y in contentTop until topEnd) {
            for (x in contentLeft until contentRight) {
                val argb = pixels[y * sampleSize + x]
                topBorderDistSum +=
                    colorDistance(
                        (argb ushr 16) and 0xFF,
                        (argb ushr 8) and 0xFF,
                        argb and 0xFF,
                        topBorderR,
                        topBorderG,
                        topBorderB,
                    )
            }
        }
    }
    val topEdgeUniform = topBorderCount > 0 && (topBorderDistSum / topBorderCount) < 0.085f

    var fgSumX = 0f
    var fgSumY = 0f
    var fgWeightSum = 0f
    var upperSumX = 0f
    var upperWeightSum = 0f
    val skinMask = BooleanArray(sampleSize * sampleSize)
    val edgeMap = FloatArray(sampleSize * sampleSize)
    val normalizedWidth = (contentWidth - 1).coerceAtLeast(1).toFloat()
    val normalizedHeight = (contentHeight - 1).coerceAtLeast(1).toFloat()
    val minActivePixelsForRow = maxOf(2, (contentWidth * 0.08f).roundToInt())
    var consecutiveActiveRows = 0
    var detectedSubjectTopY = if (topEdgeUniform) 1f else 0f
    for (y in (contentTop + 1) until (contentBottom - 1).coerceAtLeast(contentTop + 1)) {
        val rowOffset = y * sampleSize
        val normY = (y - contentTop) / normalizedHeight
        var rowActiveCount = 0
        for (x in (contentLeft + 1) until (contentRight - 1).coerceAtLeast(contentLeft + 1)) {
            val normX = (x - contentLeft) / normalizedWidth
            val argb = pixels[rowOffset + x]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val gx = abs(luma[rowOffset + x + 1] - luma[rowOffset + x - 1])
            val gy = abs(luma[(y + 1) * sampleSize + x] - luma[(y - 1) * sampleSize + x])
            val edge = gx + gy
            edgeMap[rowOffset + x] = edge

            val topBgDist = colorDistance(r, g, b, topBorderR, topBorderG, topBorderB)
            val sideBgDist =
                if (sideBorderCount > 0) {
                    colorDistance(r, g, b, sideBorderR, sideBorderG, sideBorderB)
                } else {
                    1f
                }
            val isFlatBackdrop =
                edge < 0.11f && ((topEdgeUniform && topBgDist < 0.14f) || sideBgDist < 0.11f)
            val skin = !isFlatBackdrop && isLikelySkinTone(r, g, b)
            if (skin) skinMask[rowOffset + x] = true

            if (topEdgeUniform && (topBgDist >= 0.15f || edge >= 0.16f || skin)) {
                rowActiveCount++
            }

            val bgDist = minOf(colorDistance(r, g, b, borderR, borderG, borderB), topBgDist)
            val saturation = pixelSaturation(r, g, b)
            var weight = edge * 1.40f + bgDist * 0.95f + saturation * 0.55f
            val isEdgeMargin = normX < 0.08f || normX > 0.92f || normY < 0.06f || normY > 0.92f
            if (isEdgeMargin) weight *= 0.30f
            if (skin) weight += 1.20f
            fgSumX += normX * weight
            fgSumY += normY * weight
            fgWeightSum += weight
            if (normY <= 0.48f && !isFlatBackdrop) {
                upperSumX += normX * weight
                upperWeightSum += weight
            }
        }
        if (topEdgeUniform && detectedSubjectTopY >= 1f) {
            if (rowActiveCount >= minActivePixelsForRow) {
                consecutiveActiveRows++
                if (consecutiveActiveRows >= 2) {
                    detectedSubjectTopY = ((y - 1 - contentTop) / normalizedHeight).coerceIn(0f, 0.70f)
                }
            } else {
                consecutiveActiveRows = 0
            }
        }
    }
    val subjectTopY = if (detectedSubjectTopY >= 1f) 0f else detectedSubjectTopY

    val fgX = if (fgWeightSum > 1e-4f) (fgSumX / fgWeightSum).coerceIn(0.12f, 0.88f) else 0.5f
    val fgY = if (fgWeightSum > 1e-4f) (fgSumY / fgWeightSum).coerceIn(0.12f, 0.88f) else 0.5f
    val upperFocalX = if (upperWeightSum > 1e-4f) (upperSumX / upperWeightSum).coerceIn(0.12f, 0.88f) else fgX
    val head =
        detectArtworkHeadFocalPoint(
            skinMask = skinMask,
            edgeMap = edgeMap,
            sampleSize = sampleSize,
            contentLeft = contentLeft,
            contentTop = contentTop,
            contentWidth = contentWidth,
            contentHeight = contentHeight,
        )
    val reliableHead = head?.takeIf { it.confidence >= ARTWORK_HEAD_CONFIDENCE_THRESHOLD }
    val focalX = if (reliableHead != null) reliableHead.x * 0.8f + upperFocalX * 0.2f else fgX
    val focalY = reliableHead?.y ?: fgY
    val pixelCount = (contentWidth * contentHeight).toFloat()
    val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.35f, 3f)
    return ArtworkSmartMetrics(
        focalX = focalX.coerceIn(0.12f, 0.88f),
        focalY = focalY.coerceIn(0.12f, 0.88f),
        aspectRatio = aspect,
        headX = head?.x ?: upperFocalX,
        headY = head?.y ?: focalY,
        headConfidence = head?.confidence ?: 0f,
        headTopY = head?.topY ?: subjectTopY,
        subjectTopY = subjectTopY,
        upperFocalX = upperFocalX,
        isAnalyzed = true,
        overallLuminance = (totalLuma / pixelCount).coerceIn(0f, 1f),
        landscapeLyricsLuminance = (leftLumaSum / leftCount.coerceAtLeast(1)).coerceIn(0f, 1f),
        portraitLyricsLuminance = (centerLumaSum / centerCount.coerceAtLeast(1)).coerceIn(0f, 1f),
    )
}

@Composable
internal fun rememberArtworkSmartMetrics(
    thumbnailUrl: String?,
    preparedBitmap: ImageBitmap? = null,
    preparedImage: Image? = null,
    loadIfMissing: Boolean = true,
): ArtworkSmartMetrics {
    val prepared = preparedBitmap ?: LocalPlayerTrackArtwork.current?.takeIf { it.url == thumbnailUrl }?.bitmap
    val context = LocalPlatformContext.current
    var metrics by remember(thumbnailUrl) {
        mutableStateOf(
            thumbnailUrl?.let(::cachedMetrics) ?: ArtworkSmartMetrics(),
        )
    }

    LaunchedEffect(thumbnailUrl, prepared, preparedImage, loadIfMissing) {
        if (thumbnailUrl.isNullOrBlank()) return@LaunchedEffect
        cachedMetrics(thumbnailUrl)?.let {
            metrics = it
            return@LaunchedEffect
        }
        if (prepared == null && preparedImage == null && !loadIfMissing) return@LaunchedEffect
        val analyzed =
            withContext(Dispatchers.IO) {
                val bitmap =
                    prepared ?: preparedImage?.let { runCatching { it.toImageBitmap() }.getOrNull() } ?: run {
                        val request =
                            ImageRequest
                                .Builder(context)
                                .data(thumbnailUrl)
                                .size(96, 96)
                                .scale(Scale.FIT)
                                .build()
                        runCatching {
                            val result = SingletonImageLoader.get(context).execute(request)
                            (result as? SuccessResult)?.image?.toImageBitmap()
                        }.getOrNull()
                    }
                bitmap?.let { runCatching { analyzeArtworkSmartMetrics(it) }.getOrNull() }
            }
        if (analyzed != null && analyzed.isAnalyzed) {
            putCachedMetrics(thumbnailUrl, analyzed)
            metrics = analyzed
        }
    }

    return metrics
}

private val fallbackGradientCache = mutableMapOf<String, List<Color>>()

/**
 * Platform palette extraction can come back empty (network-gated artwork, decoder quirks), which
 * leaves every accent at the default purple. Sample the artwork ourselves so accents still follow
 * the album: three luminance-ordered stops from a tiny decode, cached per cover.
 */
@Composable
internal fun rememberAlbumFallbackGradient(thumbnailUrl: String?): List<Color>? {
    val context = LocalPlatformContext.current
    var gradient by remember(thumbnailUrl) { mutableStateOf(thumbnailUrl?.let { fallbackGradientCache[it] }) }
    LaunchedEffect(thumbnailUrl) {
        if (thumbnailUrl.isNullOrBlank()) return@LaunchedEffect
        fallbackGradientCache[thumbnailUrl]?.let {
            gradient = it
            return@LaunchedEffect
        }
        val sampled =
            withContext(Dispatchers.IO) {
                val bitmap =
                    runCatching {
                        val request =
                            ImageRequest
                                .Builder(context)
                                .data(thumbnailUrl)
                                .size(64, 64)
                                .scale(Scale.FIT)
                                .build()
                        val result = SingletonImageLoader.get(context).execute(request)
                        (result as? SuccessResult)?.image?.toImageBitmap()
                    }.getOrNull() ?: return@withContext null
                runCatching {
                    val pixels = bitmap.toPixelMap()
                    if (pixels.width < 4 || pixels.height < 4) return@runCatching null
                    val stepX = maxOf(1, pixels.width / 8)
                    val stepY = maxOf(1, pixels.height / 8)
                    val samples = ArrayList<Color>(64)
                    var y = 0
                    while (y < pixels.height) {
                        var x = 0
                        while (x < pixels.width) {
                            samples += pixels[x, y]
                            x += stepX
                        }
                        y += stepY
                    }
                    if (samples.size < 8) return@runCatching null
                    val sorted = samples.sortedBy { it.luminance() }
                    listOf(
                        sorted[(sorted.size * 0.75f).toInt().coerceIn(0, sorted.size - 1)],
                        sorted[sorted.size / 2],
                        sorted[(sorted.size * 0.25f).toInt().coerceIn(0, sorted.size - 1)],
                    )
                }.getOrNull()
            }
        if (sampled != null) {
            fallbackGradientCache[thumbnailUrl] = sampled
            gradient = sampled
        }
    }
    return gradient
}
