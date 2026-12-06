/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

@file:Suppress("FunctionName")

package com.metrolist.shared.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import coil3.BitmapImage
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Scale
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.material3.dynamicColorScheme
import com.materialkolor.score.Score
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.settings.ThemePaletteStyle
import com.metrolist.shared.ui.haptics.MetrolistHapticsProvider
import com.metrolist.shared.ui.settings.IosAppearanceProvider
import com.metrolist.shared.ui.utils.toImageBitmap
import com.metrolist.shared.utils.Logger
import com.metrolist.shared.utils.artworkColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

val DefaultThemeColor = Color(0xFF6750A4)

// Official material-color-utilities Score fallback (Google Blue), used when the artwork has no usable colour.
val ArtworkFallbackSeedColor = Color(0xFF4285F4)

fun parseThemeSeedColor(value: Long): Color {
    if (value == 0L) return DefaultThemeColor
    val ulong = value.toULong()
    return try {
        val color =
            if (value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong() || ulong <= 0xFFFFFFFFUL) {
                Color(color = 0xFF000000L or (value and 0xFFFFFFL))
            } else {
                val c = Color(value = ulong)
                if (c.red.isNaN() || c.green.isNaN() || c.blue.isNaN()) {
                    Color(color = 0xFF000000L or (value and 0xFFFFFFL))
                } else {
                    c
                }
            }
        if (color.red.isNaN() || color.green.isNaN() || color.blue.isNaN()) {
            DefaultThemeColor
        } else {
            color
        }
    } catch (_: Exception) {
        DefaultThemeColor
    }
}

private fun monochromeColorScheme(dark: Boolean): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = Color.White,
            onPrimary = Color.Black,
            primaryContainer = Color(0xFF1C1C1E),
            onPrimaryContainer = Color.White,
            secondary = Color.White,
            onSecondary = Color.Black,
            secondaryContainer = Color(0xFF1C1C1E),
            onSecondaryContainer = Color.White,
            tertiary = Color.White,
            onTertiary = Color.Black,
            tertiaryContainer = Color(0xFF1C1C1E),
            onTertiaryContainer = Color.White,
            background = Color.Black,
            onBackground = Color.White,
            surface = Color.Black,
            onSurface = Color.White,
            surfaceVariant = Color(0xFF1C1C1E),
            onSurfaceVariant = Color(0xFFB4B4B4),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0D0D0D),
            surfaceContainer = Color(0xFF141414),
            surfaceContainerHigh = Color(0xFF1D1D1D),
            surfaceContainerHighest = Color(0xFF262626),
            outline = Color(0xFF3A3A3C),
            outlineVariant = Color(0xFF262628),
            inverseSurface = Color.White,
            inverseOnSurface = Color.Black,
            surfaceBright = Color(0xFF262626),
            surfaceDim = Color.Black,
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = Color.Black,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE9E9E9),
            onPrimaryContainer = Color.Black,
            secondary = Color.Black,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE9E9E9),
            onSecondaryContainer = Color.Black,
            tertiary = Color.Black,
            onTertiary = Color.White,
            tertiaryContainer = Color(0xFFE9E9E9),
            onTertiaryContainer = Color.Black,
            background = Color.White,
            onBackground = Color.Black,
            surface = Color.White,
            onSurface = Color.Black,
            surfaceVariant = Color(0xFFE9E9E9),
            onSurfaceVariant = Color(0xFF4C4C4C),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFFAFAFA),
            surfaceContainer = Color(0xFFF4F4F4),
            surfaceContainerHigh = Color(0xFFEDEDED),
            surfaceContainerHighest = Color(0xFFE6E6E6),
            outline = Color(0xFFC6C6C6),
            outlineVariant = Color(0xFFDEDEDE),
            inverseSurface = Color.Black,
            inverseOnSurface = Color.White,
            surfaceBright = Color.White,
            surfaceDim = Color(0xFFE6E6E6),
            scrim = Color.Black,
        )
    }

fun resolveThemeSeedColor(
    materialYouEnabled: Boolean,
    songArtworkColorsEnabled: Boolean,
    selectedThemeColor: Long,
    artworkSeedColor: Color?,
): Color =
    when {
        !materialYouEnabled -> parseThemeSeedColor(selectedThemeColor)
        songArtworkColorsEnabled && artworkSeedColor != null -> artworkSeedColor
        else -> DefaultThemeColor
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MetrolistTheme(
    seedColor: Color = DefaultThemeColor,
    darkTheme: Boolean = false,
    pureBlack: Boolean = false,
    seedFromArtwork: Boolean = false,
    colorScheme: ColorScheme? = null,
    content: @Composable () -> Unit,
) {
    val baseColorScheme = colorScheme ?: rememberDynamicColorScheme(seedColor, darkTheme, seedFromArtwork)

    // Monochrome mandate: chrome is strictly black/white and the only accent is white (dark)
    // or black (light). Artwork seeds, Material You and palettes no longer tint the interface.
    val colorScheme = remember(darkTheme) { monochromeColorScheme(darkTheme) }

    val motionScheme = remember { MotionScheme.expressive() }
    val animatedColorScheme = animateColorScheme(colorScheme, motionScheme)

    IosAppearanceProvider {
        MaterialExpressiveTheme(
            colorScheme = animatedColorScheme,
            typography = MetrolistTypography(),
            shapes = MetrolistShapes,
            motionScheme = motionScheme,
            content = { MetrolistHapticsProvider(content) },
        )
    }
}

@Composable
fun rememberDynamicColorScheme(
    seedColor: Color,
    isDark: Boolean,
    seedFromArtwork: Boolean = false,
): ColorScheme {
    val paletteStyle = Settings.shared.themePaletteStyle
    return remember(seedColor, isDark, paletteStyle, seedFromArtwork) {
        themeColorScheme(seedColor, isDark, paletteStyle, seedFromArtwork = seedFromArtwork)
    }
}

fun themeColorScheme(
    seedColor: Color,
    isDark: Boolean,
    paletteStyle: ThemePaletteStyle,
    contrastLevel: Double = 0.0,
    seedFromArtwork: Boolean = false,
): ColorScheme {
    val seed = if (seedColor.isOpaqueAndFinite()) seedColor else seedColor.copy(alpha = 1f).takeIf { it.isOpaqueAndFinite() }
    val contrast = contrastLevel.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.0
    val style = resolvePaletteStyle(paletteStyle, seed ?: DefaultThemeColor, seedFromArtwork)
    val scheme = generatedColorScheme(seed ?: DefaultThemeColor, isDark, style, contrast)
    if (seed == DefaultThemeColor || scheme.isLegible(isDark)) return scheme
    Logger.w("Theme", "Generated $paletteStyle palette is illegible; using the default seed")
    return generatedColorScheme(DefaultThemeColor, isDark, style, contrast)
}

fun resolvePaletteStyle(
    paletteStyle: ThemePaletteStyle,
    seedColor: Color,
    seedFromArtwork: Boolean,
): PaletteStyle =
    when (paletteStyle) {
        ThemePaletteStyle.TONAL_SPOT -> {
            PaletteStyle.TonalSpot
        }

        ThemePaletteStyle.VIBRANT -> {
            PaletteStyle.Vibrant
        }

        ThemePaletteStyle.EXPRESSIVE -> {
            PaletteStyle.Expressive
        }

        ThemePaletteStyle.RAINBOW -> {
            PaletteStyle.Rainbow
        }

        ThemePaletteStyle.FRUIT_SALAD -> {
            PaletteStyle.FruitSalad
        }

        ThemePaletteStyle.MONOCHROME -> {
            PaletteStyle.Monochrome
        }

        ThemePaletteStyle.NEUTRAL -> {
            PaletteStyle.Neutral
        }

        ThemePaletteStyle.CONTENT -> {
            PaletteStyle.Content
        }

        ThemePaletteStyle.DYNAMIC -> {
            if (seedFromArtwork) dynamicArtworkPaletteStyle(seedColor) else PaletteStyle.TonalSpot
        }
    }

private fun dynamicArtworkPaletteStyle(seedColor: Color): PaletteStyle {
    if (seedColor == ArtworkFallbackSeedColor) return PaletteStyle.Monochrome
    val chroma = Hct.fromInt(seedColor.toArgb()).chroma
    return when {
        chroma < 24.0 -> PaletteStyle.Neutral
        chroma < 48.0 -> PaletteStyle.TonalSpot
        else -> PaletteStyle.Vibrant
    }
}

fun shouldUseSystemDynamicColors(
    paletteStyle: ThemePaletteStyle,
    seedColor: Color,
): Boolean = resolvePaletteStyle(paletteStyle, seedColor, seedFromArtwork = false) == PaletteStyle.TonalSpot

private fun generatedColorScheme(
    seedColor: Color,
    isDark: Boolean,
    style: PaletteStyle,
    contrastLevel: Double,
): ColorScheme =
    dynamicColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        style = style,
        contrastLevel = contrastLevel,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
    )

fun ColorScheme.pureBlack() =
    copy(
        surface = Color.Black,
        background = Color.Black,
        surfaceDim = Color.Black,
        surfaceBright = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color.Black,
        surfaceContainerHighest = Color.Black,
        surfaceVariant = Color.Black,
    )

expect class ThemeColorExtractor() {
    fun extractSeedColor(image: Any): Color

    fun isArtworkBright(image: Any): Boolean
}

fun Color.toHsv(): FloatArray {
    val r = red
    val g = green
    val b = blue
    val max = maxOf(r, maxOf(g, b))
    val min = minOf(r, minOf(g, b))
    val d = max - min
    val h =
        when (max) {
            min -> 0f
            r -> (g - b) / d + (if (g < b) 6 else 0)
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        }
    val s = if (max == 0f) 0f else d / max

    val normalizedH = (h * 60f + 360f) % 360f
    return floatArrayOf(normalizedH, s, max)
}

fun selectArtworkSeedColor(
    width: Int,
    height: Int,
    pixelAt: (x: Int, y: Int) -> Int,
): Color {
    if (width <= 0 || height <= 0) return DefaultThemeColor
    val sampleWidth = minOf(width, 128)
    val sampleHeight = minOf(height, 128)
    val pixels =
        IntArray(sampleWidth * sampleHeight) { index ->
            pixelAt((index % sampleWidth) * width / sampleWidth, (index / sampleWidth) * height / sampleHeight)
        }.filter { it ushr 24 >= 128 }
    if (pixels.isEmpty()) return ArtworkFallbackSeedColor
    // The sample is bounded; keep its exact colors so sparse accents are not merged into neutrals.
    val colors = pixels.groupingBy { it or 0xFF000000.toInt() }.eachCount()
    return Color(Score.score(colors, fallbackColorArgb = ArtworkFallbackSeedColor.toArgb()).first())
}

internal fun isArtworkBright(argbPixels: List<Int>): Boolean {
    if (argbPixels.isEmpty()) return false
    val opaque = argbPixels.filter { it ushr 24 and 0xFF >= 128 }
    if (opaque.isEmpty()) return false
    return opaque
        .map { pixel ->
            val red = pixel ushr 16 and 0xFF
            val green = pixel ushr 8 and 0xFF
            val blue = pixel and 0xFF
            (red * 299 + green * 587 + blue * 114) / 1_000
        }.average() >= 160.0
}

fun getGradientColors(accentColor: Color): List<Color> {
    val hsv = accentColor.toHsv()
    val c1 = Color.hsv(hsv[0], hsv[1].coerceAtLeast(0.7f), 0.4f)
    val c2 = Color.hsv((hsv[0] + 30f) % 360f, hsv[1].coerceIn(0.4f, 0.6f), 0.2f)
    val c3 = Color.hsv((hsv[0] - 30f + 360f) % 360f, hsv[1].coerceIn(0.3f, 0.5f), 0.1f)
    return listOf(c1, c2, c3, Color.Black)
}

@Composable
fun rememberArtworkSeedColor(url: String?): Color? {
    val context = LocalPlatformContext.current
    var color by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        color =
            url?.let {
                runCatching {
                    val request =
                        ImageRequest
                            .Builder(context)
                            .artworkColors(it)
                            .build()
                    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                    val bitmap = (result?.image as? BitmapImage)?.bitmap
                    withContext(Dispatchers.Default) { bitmap?.let(ThemeColorExtractor()::extractSeedColor) }
                }.getOrNull()
            } ?: url?.let { sampledSeedColor(context, it) }
    }
    return color
}

private val seedFallbackCache = mutableMapOf<String, Color>()

/**
 * Sampled stand-in seed color for devices where the platform artwork-colors pipeline comes back
 * empty - without it the whole app sits on the plain default seed while a song plays.
 */
private suspend fun sampledSeedColor(
    context: PlatformContext,
    url: String,
): Color? =
    withContext(Dispatchers.IO) {
        seedFallbackCache[url]?.let { return@withContext it }
        val picked =
            runCatching {
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(url)
                        .size(64, 64)
                        .scale(Scale.FIT)
                        .build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                val bitmap = result?.image?.toImageBitmap() ?: return@runCatching null
                val pixels = bitmap.toPixelMap()
                if (pixels.width < 4 || pixels.height < 4) return@runCatching null
                val stepX = maxOf(1, pixels.width / 8)
                val stepY = maxOf(1, pixels.height / 8)
                var best: Color? = null
                var bestScore = -1f
                var y = 0
                while (y < pixels.height) {
                    var x = 0
                    while (x < pixels.width) {
                        val c = pixels[x, y]
                        val max = maxOf(c.red, c.green, c.blue)
                        val min = minOf(c.red, c.green, c.blue)
                        val saturation = if (max < 0.001f) 0f else (max - min) / max
                        val score = saturation * c.luminance().coerceIn(0.12f, 0.9f)
                        if (score > bestScore) {
                            bestScore = score
                            best = c
                        }
                        x += stepX
                    }
                    y += stepY
                }
                best
            }.getOrNull()
        picked?.also { seedFallbackCache[url] = it }
    }
