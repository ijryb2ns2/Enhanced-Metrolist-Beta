package com.metrolist.shared.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.utils.AppDeviceType
import com.metrolist.shared.ui.utils.currentAppDeviceType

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
            AppDeviceType.IPAD -> 1.05f
            AppDeviceType.IPHONE -> 0.85f
            AppDeviceType.ANDROID -> 0.95f
            AppDeviceType.DESKTOP -> 1.15f
        }
    val deviceVeilOffset =
        when (deviceType) {
            AppDeviceType.IPAD -> 0f
            AppDeviceType.IPHONE -> 0.04f
            AppDeviceType.ANDROID -> 0.02f
            AppDeviceType.DESKTOP -> -0.02f
        }
    // Blur range: ~10dp (clear tinted glass) up to ~76dp (deep frosted diffusion)
    val blurDp = ((10f + b * 60f) * deviceBlurScale).coerceIn(8f, 84f).dp

    // Higher transparency (t -> 1f) = lower veil alpha so album artwork shows clearly through Home & Settings
    val lightTop = (lerpFloat(0.68f, 0.14f, t) + deviceVeilOffset).coerceIn(0.08f, 0.82f)
    val lightMid = (lerpFloat(0.74f, 0.20f, t) + deviceVeilOffset).coerceIn(0.12f, 0.86f)
    val lightBottom = (lerpFloat(0.80f, 0.26f, t) + deviceVeilOffset).coerceIn(0.16f, 0.90f)

    val darkTop = (lerpFloat(0.62f, 0.12f, t) + deviceVeilOffset).coerceIn(0.08f, 0.78f)
    val darkMid = (lerpFloat(0.70f, 0.18f, t) + deviceVeilOffset).coerceIn(0.12f, 0.84f)
    val darkBottom = (lerpFloat(0.78f, 0.26f, t) + deviceVeilOffset).coerceIn(0.16f, 0.88f)

    return AppArtworkBackdropProfile(
        blurRadius = blurDp,
        lightVeilTopAlpha = lightTop,
        lightVeilMidAlpha = lightMid,
        lightVeilBottomAlpha = lightBottom,
        darkVeilTopAlpha = darkTop,
        darkVeilMidAlpha = darkMid,
        darkVeilBottomAlpha = darkBottom,
        scrolledTopBarAlpha = lerpFloat(0.72f, 0.24f, t).coerceIn(0.18f, 0.82f),
        navigationBarAlpha = lerpFloat(0.68f, 0.22f, t).coerceIn(0.16f, 0.78f),
        cardContainerAlpha = lerpFloat(0.78f, 0.30f, t).coerceIn(0.24f, 0.86f),
        detailPaneAlpha = lerpFloat(0.60f, 0.14f, t).coerceIn(0.10f, 0.72f),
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

    val sheenBrush =
        if (isLight) {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.14f),
                0.5f to Color.White.copy(alpha = 0.04f),
                1f to Color.White.copy(alpha = 0.10f),
            )
        } else {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.07f),
                0.5f to Color.White.copy(alpha = 0.02f),
                1f to Color.White.copy(alpha = 0.05f),
            )
        }

    Box(modifier = modifier.background(surface)) {
        BlurredArtworkBackground(
            url = thumbnailUrl,
            modifier = Modifier.fillMaxSize(),
            blurRadiusPx = blurRadiusPx,
            crossfade = true,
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
