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

/**
 * Lightweight visual analysis of an album cover used to automatically:
 * 1. Keep heads/faces and upper-third subjects framed on wide/landscape displays (e.g. iPad)
 *    instead of center-cropping them off the top edge.
 * 2. Adapt frosted-glass contrast scrim opacity to bright vs dark covers so lyrics stay crisp.
 */
internal data class ArtworkSmartMetrics(
    val landscapeVerticalBias: Float = -0.60f,
    val overallLuminance: Float = 0.40f,
    val landscapeLyricsLuminance: Float = 0.40f,
    val portraitLyricsLuminance: Float = 0.40f,
)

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

private fun isLikelySkinTone(argb: Int): Boolean {
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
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

    // Measure luminance across whole image, landscape lyrics zone (left 56%), and portrait lyrics zone (middle 60%).
    val leftMaxX = (size * 0.56f).toInt()
    val portraitMinY = (size * 0.18f).toInt()
    val portraitMaxY = (size * 0.78f).toInt()
    for (y in 0 until size) {
        val rowOffset = y * size
        for (x in 0 until size) {
            val l = luma[rowOffset + x]
            totalLuma += l
            if (x < leftMaxX) {
                leftLumaSum += l
                leftCount++
            }
            if (y in portraitMinY until portraitMaxY) {
                centerLumaSum += l
                centerCount++
            }
        }
    }

    // Measure vertical visual saliency (edge detail + portrait skin-tone presence in upper half)
    // to keep heads/faces framed cleanly instead of center-cropping them off in landscape mode.
    var weightedY = 0f
    var weightSum = 0f
    var upperEnergy = 0f
    var lowerEnergy = 0f
    var upperSkinCount = 0
    val upperHalfRows = size / 2
    val centerMinX = (size * 0.14f).toInt()
    val centerMaxX = (size * 0.86f).toInt()

    for (y in 1 until size - 1) {
        val rowOffset = y * size
        val normY = y.toFloat() / (size - 1).toFloat()
        // Mild portrait prior favoring upper subjects so faces near top edge are protected.
        val portraitPrior = if (normY < 0.45f) 1.35f else 0.90f
        for (x in 1 until size - 1) {
            val gx = abs(luma[rowOffset + x + 1] - luma[rowOffset + x - 1])
            val gy = abs(luma[(y + 1) * size + x] - luma[(y - 1) * size + x])
            val centerWeight = if (x in centerMinX..centerMaxX) 1.25f else 0.75f
            var energy = (gx + gy) * centerWeight * portraitPrior
            if (y < upperHalfRows && x in centerMinX..centerMaxX && isLikelySkinTone(pixels[rowOffset + x])) {
                energy += 0.24f
                upperSkinCount++
            }
            weightedY += normY * energy
            weightSum += energy
            if (y < upperHalfRows) upperEnergy += energy else lowerEnergy += energy
        }
    }

    val centerOfMassY = if (weightSum > 1e-4f) (weightedY / weightSum).coerceIn(0f, 1f) else 0.35f
    val upperRatio = if (upperEnergy + lowerEnergy > 1e-4f) upperEnergy / (upperEnergy + lowerEnergy) else 0.5f
    val hasUpperPortraitSubject = upperSkinCount >= 18 || upperRatio >= 0.54f

    // BiasAlignment verticalBias: -1f = pin top edge (never crops head), 0f = center, +1f = pin bottom.
    val rawBias = ((centerOfMassY - 0.5f) * 2.2f).coerceIn(-0.84f, 0.12f)
    val verticalBias =
        if (hasUpperPortraitSubject) {
            minOf(rawBias, -0.68f).coerceIn(-0.84f, -0.58f)
        } else {
            minOf(rawBias, -0.22f).coerceIn(-0.78f, 0.08f)
        }

    val pixelCount = (size * size).toFloat()
    return ArtworkSmartMetrics(
        landscapeVerticalBias = verticalBias,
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
