package com.metrolist.shared.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.utils.AppDeviceType
import com.metrolist.shared.ui.utils.currentAppDeviceType
import com.metrolist.shared.ui.utils.nativeBlurCompat
import com.metrolist.shared.ui.utils.supportsNativeBlur

val LocalAppArtworkBackdropActive = compositionLocalOf { false }

val LocalAppDeviceType = staticCompositionLocalOf { currentAppDeviceType() }

@Immutable
internal data class AppArtworkBackdropProfile(
    val blurRadius: Dp,
    val lightVeilTopAlpha: Float,
    val lightVeilMidAlpha: Float,
    val lightVeilBottomAlpha: Float,
    val darkVeilTopAlpha: Float,
    val darkVeilMidAlpha: Float,
    val darkVeilBottomAlpha: Float,
    val glassSheenAlpha: Float,
    val scrolledTopBarAlpha: Float,
    val navigationBarAlpha: Float,
    val cardContainerAlpha: Float,
    val detailPaneAlpha: Float,
)

private fun lerpFloat(
    start: Float,
    end: Float,
    fraction: Float,
): Float = start + (end - start) * fraction.coerceIn(0f, 1f)

internal fun backdropProfileFor(
    deviceType: AppDeviceType,
    transparency: Float = Settings.shared.blurredAppBackgroundTransparency,
    blurStrength: Float = Settings.shared.blurredAppBackgroundBlur,
): AppArtworkBackdropProfile {
    val t = transparency.coerceIn(0f, 1f)
    val b = blurStrength.coerceIn(0f, 1f)
    val deviceBlurScale =
        when (deviceType) {
            AppDeviceType.IPAD, AppDeviceType.IPHONE -> 0.45f
            AppDeviceType.ANDROID -> 0.95f
            AppDeviceType.DESKTOP -> 1.05f
        }
    // Full-resolution GPU blur keeps the cover visible on Apple mobile:
    // 0% = 0dp, 20% default = ~1.6dp on iPhone and iPad; maximum blur is ~8.1dp.
    val blurDp = (b * 18f * deviceBlurScale).coerceIn(0f, 22f).dp

    // Higher transparency (t -> 1f) = ultra-clear glass pane so the complete album artwork shines clearly through.
    val lightTop = lerpFloat(0.54f, 0.02f, t).coerceIn(0.02f, 0.60f)
    val lightMid = lerpFloat(0.58f, 0.04f, t).coerceIn(0.03f, 0.64f)
    val lightBottom = lerpFloat(0.62f, 0.06f, t).coerceIn(0.04f, 0.68f)

    val darkTop = lerpFloat(0.52f, 0.02f, t).coerceIn(0.02f, 0.58f)
    val darkMid = lerpFloat(0.56f, 0.04f, t).coerceIn(0.03f, 0.62f)
    val darkBottom = lerpFloat(0.60f, 0.06f, t).coerceIn(0.04f, 0.66f)

    return AppArtworkBackdropProfile(
        blurRadius = blurDp,
        lightVeilTopAlpha = lightTop,
        lightVeilMidAlpha = lightMid,
        lightVeilBottomAlpha = lightBottom,
        darkVeilTopAlpha = darkTop,
        darkVeilMidAlpha = darkMid,
        darkVeilBottomAlpha = darkBottom,
        glassSheenAlpha = lerpFloat(0.12f, 0.05f, t).coerceIn(0.04f, 0.14f),
        scrolledTopBarAlpha = lerpFloat(0.52f, 0.08f, t).coerceIn(0.06f, 0.58f),
        navigationBarAlpha = lerpFloat(0.48f, 0.06f, t).coerceIn(0.05f, 0.54f),
        cardContainerAlpha = lerpFloat(0.64f, 0.14f, t).coerceIn(0.12f, 0.70f),
        detailPaneAlpha = lerpFloat(0.42f, 0.04f, t).coerceIn(0.03f, 0.48f),
    )
}

@Composable
fun appBackdropSurfaceColor(fallback: Color = MaterialTheme.colorScheme.surface): Color =
    if (LocalAppArtworkBackdropActive.current) Color.Transparent else fallback

@Composable
fun appBackdropTopBarContainerColor(fallback: Color = MaterialTheme.colorScheme.surfaceContainer): Color =
    if (LocalAppArtworkBackdropActive.current) Color.Transparent else fallback

@Composable
fun appBackdropScrolledTopBarContainerColor(fallback: Color = MaterialTheme.colorScheme.surfaceContainer): Color =
    if (LocalAppArtworkBackdropActive.current) {
        val profile = backdropProfileFor(LocalAppDeviceType.current)
        MaterialTheme.colorScheme.surface.copy(alpha = profile.scrolledTopBarAlpha)
    } else {
        fallback
    }

@Composable
fun appBackdropNavigationContainerColor(fallback: Color = MaterialTheme.colorScheme.surfaceContainer): Color =
    if (LocalAppArtworkBackdropActive.current) {
        val profile = backdropProfileFor(LocalAppDeviceType.current)
        fallback.copy(alpha = profile.navigationBarAlpha)
    } else {
        fallback
    }

@Composable
fun appBackdropCardContainerColor(fallback: Color): Color =
    if (LocalAppArtworkBackdropActive.current) {
        val profile = backdropProfileFor(LocalAppDeviceType.current)
        fallback.copy(alpha = profile.cardContainerAlpha)
    } else {
        fallback
    }

@Composable
fun appBackdropDetailPaneContainerColor(fallback: Color): Color =
    if (LocalAppArtworkBackdropActive.current) {
        val profile = backdropProfileFor(LocalAppDeviceType.current)
        fallback.copy(alpha = profile.detailPaneAlpha)
    } else {
        fallback
    }

private val googleThumbSizeRegex = Regex("=w\\d+-h\\d+")
private val googleSquareSizeRegex = Regex("=s\\d+(?=[-&?]|$)")
private val appleThumbSizeRegex = Regex("/\\d+x\\d+bb(?=[./?]|$)")

internal fun highResArtworkUrl(url: String?): String? {
    if (url.isNullOrBlank()) return url
    return when {
        url.contains("googleusercontent.com") || url.contains("ggpht.com") -> {
            val widthUpgraded = googleThumbSizeRegex.replace(url, "=w1200-h1200")
            if (widthUpgraded != url) widthUpgraded else googleSquareSizeRegex.replace(url, "=s1200")
        }

        url.contains("mzstatic.com") -> {
            appleThumbSizeRegex.replace(url, "/1200x1200bb")
        }

        else -> url
    }
}

/**
 * Full-resolution album artwork layer with native GPU blur, smart alignment, and vibrancy.
 * Apple mobile framing pins the artwork's top edge so a lower body/skin focal point cannot crop heads.
 */
@Composable
internal fun CrispGlassArtworkImage(
    thumbnailUrl: String?,
    blurRadiusPx: Float,
    modifier: Modifier = Modifier,
    crossfade: Boolean = true,
    alignment: Alignment = Alignment.Center,
    saturation: Float = 1f,
    smartMetrics: ArtworkSmartMetrics? = null,
    autoCenter: Boolean = Settings.shared.artworkAutoCenter,
) {
    val resolvedUrl = highResArtworkUrl(thumbnailUrl)
    val useAutoCenter = autoCenter && smartMetrics != null
    // Keep every device class from panning portrait headroom away due to a lower torso centroid.
    val preserveTopEdge = useAutoCenter
    val animatedFocalX by animateFloatAsState(
        targetValue = if (useAutoCenter) smartMetrics.focalX else 0.5f,
        animationSpec = tween(340),
        label = "glassArtworkFocalX",
    )
    val animatedFocalY by animateFloatAsState(
        targetValue = if (useAutoCenter) smartMetrics.focalY else 0.5f,
        animationSpec = tween(340),
        label = "glassArtworkFocalY",
    )
    if (supportsNativeBlur()) {
        val applyBlur = blurRadiusPx > 0.5f
        val blurOverscanScale = if (applyBlur) (1f + (blurRadiusPx / 900f).coerceIn(0.01f, 0.05f)) else 1f
        BoxWithConstraints(modifier = modifier.clipToBounds()) {
            val transform =
                computeArtworkAutoCenterTransform(
                    focalX = animatedFocalX,
                    focalY = animatedFocalY,
                    imageAspectRatio = smartMetrics?.aspectRatio ?: 1f,
                    viewWidth = constraints.maxWidth.toFloat(),
                    viewHeight = constraints.maxHeight.toFloat(),
                    enabled = useAutoCenter,
                    preserveTopEdge = preserveTopEdge,
                )
            val resolvedAlignment =
                if (useAutoCenter) {
                    BiasAlignment(transform.biasX, transform.biasY)
                } else {
                    alignment
                }
            val totalScale = transform.zoom * blurOverscanScale
            val needsLayerTransform = applyBlur || totalScale > 1.001f || transform.panFractionX != 0f || transform.panFractionY != 0f
            val drawLayer: @Composable (String?) -> Unit = { url ->
                if (!url.isNullOrBlank()) {
                    AsyncImage(
                        url = url,
                        previewUrl = thumbnailUrl.takeIf { it != url },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = resolvedAlignment,
                        saturation = saturation,
                        smartCrop = false,
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .then(
                                    if (needsLayerTransform) {
                                        Modifier
                                            .graphicsLayer {
                                                scaleX = totalScale
                                                scaleY = totalScale
                                                translationX = transform.panFractionX * size.width
                                                translationY =
                                                    if (preserveTopEdge) {
                                                        (totalScale - 1f) * 0.5f * size.height
                                                    } else {
                                                        transform.panFractionY * size.height
                                                    }
                                            }.then(
                                                if (applyBlur) {
                                                    Modifier.nativeBlurCompat(blurRadiusPx, enabled = true)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                    } else {
                                        Modifier
                                    },
                                ),
                    )
                }
            }
            if (crossfade) {
                Crossfade(
                    targetState = resolvedUrl,
                    modifier = Modifier.fillMaxSize(),
                    animationSpec = tween(260),
                    label = "glassArtworkCrossfade",
                ) { url ->
                    drawLayer(url)
                }
            } else {
                drawLayer(resolvedUrl)
            }
        }
    } else {
        BlurredArtworkBackground(
            url = resolvedUrl,
            modifier = modifier,
            blurRadiusPx = blurRadiusPx.coerceAtLeast(1f),
            crossfade = crossfade,
        )
    }
}

@Composable
fun AppArtworkBackdrop(
    thumbnailUrl: String?,
    modifier: Modifier = Modifier,
) {
    val profile =
        backdropProfileFor(
            deviceType = LocalAppDeviceType.current,
            transparency = Settings.shared.blurredAppBackgroundTransparency,
            blurStrength = Settings.shared.blurredAppBackgroundBlur,
        )
    val surface = MaterialTheme.colorScheme.surface
    val isLight = surface.luminance() >= 0.5f
    val blurRadiusPx = with(LocalDensity.current) { profile.blurRadius.toPx() }
    val frostBrush =
        if (isLight) {
            Brush.verticalGradient(
                colors =
                    listOf(
                        surface.copy(alpha = profile.lightVeilTopAlpha),
                        surface.copy(alpha = profile.lightVeilMidAlpha),
                        surface.copy(alpha = profile.lightVeilBottomAlpha),
                    ),
            )
        } else {
            Brush.verticalGradient(
                colors =
                    listOf(
                        surface.copy(alpha = profile.darkVeilTopAlpha),
                        surface.copy(alpha = profile.darkVeilMidAlpha),
                        surface.copy(alpha = profile.darkVeilBottomAlpha),
                    ),
            )
        }

    // Subtle diagonal glass highlight so even very low blur feels like a clean frosted glass pane
    val sheen = profile.glassSheenAlpha
    val sheenBrush =
        Brush.linearGradient(
            0f to Color.White.copy(alpha = sheen),
            0.45f to Color.White.copy(alpha = sheen * 0.28f),
            1f to Color.White.copy(alpha = sheen * 0.72f),
        )

    val metrics = rememberArtworkSmartMetrics(thumbnailUrl)

    Box(modifier = modifier.background(surface)) {
        CrispGlassArtworkImage(
            thumbnailUrl = thumbnailUrl,
            blurRadiusPx = blurRadiusPx,
            modifier = Modifier.fillMaxSize(),
            crossfade = true,
            saturation = 1.06f,
            smartMetrics = metrics,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(frostBrush),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(sheenBrush),
        )
    }
}

/**
 * Dedicated album-page artwork backdrop displaying the album's own high-resolution cover art
 * with native GPU frosted blur and a theme-aware readability veil for Light & Dark modes.
 */
@Composable
fun AlbumArtworkBackdrop(
    thumbnailUrl: String?,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    if (thumbnailUrl.isNullOrBlank()) {
        Box(modifier = modifier.background(surface))
        return
    }
    val useCustomGlass = Settings.shared.blurredAppBackground
    val profile =
        if (useCustomGlass) {
            backdropProfileFor(
                deviceType = LocalAppDeviceType.current,
                transparency = Settings.shared.blurredAppBackgroundTransparency,
                blurStrength = Settings.shared.blurredAppBackgroundBlur,
            )
        } else {
            backdropProfileFor(
                deviceType = LocalAppDeviceType.current,
                transparency = 0.42f,
                blurStrength = 0.68f,
            )
        }
    val isLight = surface.luminance() >= 0.5f
    val blurRadiusPx = with(LocalDensity.current) { profile.blurRadius.toPx() }
    val frostBrush =
        if (isLight) {
            Brush.verticalGradient(
                colors =
                    listOf(
                        surface.copy(alpha = profile.lightVeilTopAlpha),
                        surface.copy(alpha = profile.lightVeilMidAlpha),
                        surface.copy(alpha = profile.lightVeilBottomAlpha),
                    ),
            )
        } else {
            Brush.verticalGradient(
                colors =
                    listOf(
                        surface.copy(alpha = profile.darkVeilTopAlpha),
                        surface.copy(alpha = profile.darkVeilMidAlpha),
                        surface.copy(alpha = profile.darkVeilBottomAlpha),
                    ),
            )
        }
    val sheen = profile.glassSheenAlpha
    val sheenBrush =
        Brush.linearGradient(
            0f to Color.White.copy(alpha = sheen),
            0.45f to Color.White.copy(alpha = sheen * 0.25f),
            1f to Color.White.copy(alpha = sheen * 0.65f),
        )
    val metrics = rememberArtworkSmartMetrics(thumbnailUrl)

    Box(modifier = modifier.background(surface)) {
        CrispGlassArtworkImage(
            thumbnailUrl = thumbnailUrl,
            blurRadiusPx = blurRadiusPx,
            modifier = Modifier.fillMaxSize(),
            crossfade = true,
            saturation = 1.08f,
            smartMetrics = metrics,
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(frostBrush),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(sheenBrush),
        )
    }
}
