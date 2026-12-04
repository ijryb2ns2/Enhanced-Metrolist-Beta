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

internal fun backdropProfileFor(deviceType: AppDeviceType): AppArtworkBackdropProfile =
    when (deviceType) {
        AppDeviceType.IPAD -> {
            AppArtworkBackdropProfile(
                blurRadius = 72.dp,
                lightVeilTopAlpha = 0.64f,
                lightVeilMidAlpha = 0.70f,
                lightVeilBottomAlpha = 0.74f,
                darkVeilTopAlpha = 0.54f,
                darkVeilMidAlpha = 0.62f,
                darkVeilBottomAlpha = 0.70f,
                scrolledTopBarAlpha = 0.62f,
                navigationBarAlpha = 0.54f,
                cardContainerAlpha = 0.66f,
                detailPaneAlpha = 0.44f,
            )
        }

        AppDeviceType.IPHONE -> {
            AppArtworkBackdropProfile(
                blurRadius = 56.dp,
                lightVeilTopAlpha = 0.70f,
                lightVeilMidAlpha = 0.76f,
                lightVeilBottomAlpha = 0.80f,
                darkVeilTopAlpha = 0.60f,
                darkVeilMidAlpha = 0.68f,
                darkVeilBottomAlpha = 0.76f,
                scrolledTopBarAlpha = 0.66f,
                navigationBarAlpha = 0.60f,
                cardContainerAlpha = 0.70f,
                detailPaneAlpha = 0.50f,
            )
        }

        AppDeviceType.ANDROID -> {
            AppArtworkBackdropProfile(
                blurRadius = 64.dp,
                lightVeilTopAlpha = 0.68f,
                lightVeilMidAlpha = 0.74f,
                lightVeilBottomAlpha = 0.78f,
                darkVeilTopAlpha = 0.58f,
                darkVeilMidAlpha = 0.66f,
                darkVeilBottomAlpha = 0.74f,
                scrolledTopBarAlpha = 0.64f,
                navigationBarAlpha = 0.58f,
                cardContainerAlpha = 0.68f,
                detailPaneAlpha = 0.46f,
            )
        }

        AppDeviceType.DESKTOP -> {
            AppArtworkBackdropProfile(
                blurRadius = 80.dp,
                lightVeilTopAlpha = 0.66f,
                lightVeilMidAlpha = 0.72f,
                lightVeilBottomAlpha = 0.76f,
                darkVeilTopAlpha = 0.56f,
                darkVeilMidAlpha = 0.64f,
                darkVeilBottomAlpha = 0.72f,
                scrolledTopBarAlpha = 0.60f,
                navigationBarAlpha = 0.52f,
                cardContainerAlpha = 0.64f,
                detailPaneAlpha = 0.40f,
            )
        }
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
    val profile = backdropProfileFor(LocalAppDeviceType.current)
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
    }
}
