package com.metrolist.shared.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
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
    if (r < 70 || g < 35 || b < 20) return false
    if (r <= g || g < b) return false
    val maxChannel = maxOf(r, g, b)
    val minChannel = minOf(r, g, b)
    return (maxChannel - minChannel) >= 18 && (r - g) >= 10
}

internal fun analyzeArtworkSmartMetrics(bitmap: ImageBitmap): ArtworkSmartMetrics {
    val size = SMART_ANALYSIS_SIZE
    val sample = ImageBitmap(size, size)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(sample), Size(size.toFloat(), size.toFloat())) {
        drawRect(Color.Black)
        drawImage(
            image = bitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(bitmap.width, bitmap.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size, size),
            filterQuality = FilterQuality.Medium,
        )
    }
    val pixels = IntArray(size * size)
    sample.readPixels(pixels)

    val luma = FloatArray(size * size) { idx -> pixelLuminance(pixels[idx]) }

    var totalLuma = 0f
    var leftLumaSum = 0f
    var leftCount = 0
    var centerLumaSum = 0f
    var centerCount = 0

    // Measure border background color (outer 2px frame) to separate foreground subjects from plain margins.
    var borderR = 0f
    var borderG = 0f
    var borderB = 0f
    var borderCount = 0

    val leftMaxX = (size * 0.56f).toInt()
    val portraitMinY = (size * 0.18f).toInt()
    val portraitMaxY = (size * 0.78f).toInt()
    for (y in 0 until size) {
        val rowOffset = y * size
        for (x in 0 until size) {
            val idx = rowOffset + x
            val l = luma[idx]
            totalLuma += l
            if (x < leftMaxX) {
                leftLumaSum += l
                leftCount++
            }
            if (y in portraitMinY until portraitMaxY) {
                centerLumaSum += l
                centerCount++
            }
            if (x < 2 || x >= size - 2 || y < 2 || y >= size - 2) {
                val argb = pixels[idx]
                borderR += (argb ushr 16) and 0xFF
                borderG += (argb ushr 8) and 0xFF
                borderB += argb and 0xFF
                borderCount++
            }
        }
    }
    if (borderCount > 0) {
        borderR /= borderCount
        borderG /= borderCount
        borderB /= borderCount
    }

    // 2D visual subject focal point combining:
    // - Edge detail saliency
    // - Foreground contrast against outer border background (ignores plain white/black margins)
    // - Chromatic saturation (vivid hair/clothing/subject vs neutral margins)
    // - Human skin-tone centroid (strongly anchors portraits on the face/head)
    var fgSumX = 0f
    var fgSumY = 0f
    var fgWeightSum = 0f
    var skinSumX = 0f
    var skinSumY = 0f
    var skinCount = 0

    for (y in 1 until size - 1) {
        val rowOffset = y * size
        val normY = y.toFloat() / (size - 1).toFloat()
        for (x in 1 until size - 1) {
            val normX = x.toFloat() / (size - 1).toFloat()
            val argb = pixels[rowOffset + x]
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF

            val gx = abs(luma[rowOffset + x + 1] - luma[rowOffset + x - 1])
            val gy = abs(luma[(y + 1) * size + x] - luma[(y - 1) * size + x])
            val edge = gx + gy

            val dr = (r - borderR) / 255f
            val dg = (g - borderG) / 255f
            val db = (b - borderB) / 255f
            val bgDist = sqrt(dr * dr + dg * dg + db * db)
            val sat = pixelSaturation(r, g, b)

            var weight = edge * 1.40f + bgDist * 0.95f + sat * 0.55f
            val isEdgeMargin = normX < 0.08f || normX > 0.92f || normY < 0.06f || normY > 0.92f
            if (isEdgeMargin) {
                weight *= 0.30f
            } else if (isLikelySkinTone(r, g, b)) {
                weight += 1.65f
                skinSumX += normX
                skinSumY += normY
                skinCount++
            }

            fgSumX += normX * weight
            fgSumY += normY * weight
            fgWeightSum += weight
        }
    }

    val fgX = if (fgWeightSum > 1e-4f) (fgSumX / fgWeightSum).coerceIn(0.20f, 0.80f) else 0.5f
    val fgY = if (fgWeightSum > 1e-4f) (fgSumY / fgWeightSum).coerceIn(0.20f, 0.80f) else 0.5f

    val rawFocalX: Float
    val rawFocalY: Float
    if (skinCount >= 14) {
        val skinX = (skinSumX / skinCount).coerceIn(0.18f, 0.82f)
        val skinY = (skinSumY / skinCount).coerceIn(0.18f, 0.82f)
        // Anchor strongly on detected face/skin while preserving overall subject balance.
        rawFocalX = 0.65f * skinX + 0.35f * fgX
        rawFocalY = 0.65f * skinY + 0.35f * fgY
    } else {
        rawFocalX = fgX
        rawFocalY = fgY
    }

    val aspect =
        if (bitmap.height > 0) {
            (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.35f, 3f)
        } else {
            1f
        }
    val pixelCount = (size * size).toFloat()
    return ArtworkSmartMetrics(
        focalX = rawFocalX.coerceIn(0.20f, 0.80f),
        focalY = rawFocalY.coerceIn(0.20f, 0.80f),
        aspectRatio = aspect,
        overallLuminance = (totalLuma / pixelCount).coerceIn(0f, 1f),
        landscapeLyricsLuminance = (leftLumaSum / leftCount.coerceAtLeast(1)).coerceIn(0f, 1f),
        portraitLyricsLuminance = (centerLumaSum / centerCount.coerceAtLeast(1)).coerceIn(0f, 1f),
    )
}

@Composable
internal fun rememberArtworkSmartMetrics(thumbnailUrl: String?): ArtworkSmartMetrics {
    val prepared = LocalPlayerTrackArtwork.current?.takeIf { it.url == thumbnailUrl }?.bitmap
    val context = LocalPlatformContext.current
    var metrics by remember(thumbnailUrl) {
        mutableStateOf(
            thumbnailUrl?.let(::cachedMetrics) ?: ArtworkSmartMetrics(),
        )
    }

    LaunchedEffect(thumbnailUrl, prepared) {
        if (thumbnailUrl.isNullOrBlank()) return@LaunchedEffect
        cachedMetrics(thumbnailUrl)?.let {
            metrics = it
            return@LaunchedEffect
        }
        val analyzed =
            withContext(Dispatchers.IO) {
                val bitmap =
                    prepared ?: run {
                        val request =
                            ImageRequest
                                .Builder(context)
                                .data(thumbnailUrl)
                                .size(96, 96)
                                .scale(Scale.FIT)
                                .build()
                        val result = runCatching { SingletonImageLoader.get(context).execute(request) }.getOrNull()
                        (result as? SuccessResult)?.image?.toImageBitmap()
                    }
                bitmap?.let { runCatching { analyzeArtworkSmartMetrics(it) }.getOrNull() }
            }
        if (analyzed != null) {
            putCachedMetrics(thumbnailUrl, analyzed)
            metrics = analyzed
        }
    }

    return metrics
}
