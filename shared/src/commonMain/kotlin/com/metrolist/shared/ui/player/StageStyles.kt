/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.model.LyricsEntry
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** The ten ways the words of a line can arrive on the lyric stage. */
internal enum class StageStyle(
    val id: Int,
) {
    SHIP(0),
    FISHEYE(1),
    VISUAL(2),
    FISHEYE_VISUAL(3),
    CODESTYLE(4),
    CODESTYLE_VISUAL(5),
    BRANCHES(6),
    WEB(7),
    CONSTELLATION(8),
    NATIVE_DESIGN(9),
    ;

    companion object {
        fun fromId(id: Int): StageStyle = entries.firstOrNull { it.id == id } ?: VISUAL
    }
}

/** True while the stage sits on a bright backdrop: chrome and glow flip to dark-on-light. */
internal val LocalStageOnLight = staticCompositionLocalOf { false }

/** One motion grammar for every style: a fluid damped spring family, silky easing, gentle stagger. */
internal val StageWordSpring = spring<Float>(dampingRatio = 0.76f, stiffness = 260f)
internal val StageLineSpringOffset =
    spring<IntOffset>(
        dampingRatio = 0.80f,
        stiffness = 200f,
        visibilityThreshold = IntOffset.VisibilityThreshold,
    )
internal val StageEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
internal const val STAGGER_MS = 32L

/**
 * Entrance fraction of one word: it springs up through an invisible mask window when it is sung.
 * Words that are already lit when the line lands reveal with a small per-word stagger.
 */
@Composable
private fun stageWordArrival(
    state: StageWordState,
    indexInLine: Int,
): Float {
    val arrive = remember { Animatable(0f) }
    val bornLit = remember { state != StageWordState.FUTURE }
    LaunchedEffect(state) {
        if (state == StageWordState.FUTURE) {
            arrive.snapTo(0f)
        } else {
            if (bornLit) delay(indexInLine * STAGGER_MS)
            arrive.animateTo(1f, StageWordSpring)
        }
    }
    return arrive.value
}

/** Gradient fill + coloured glow that replace the flat colour and the black shadow. */
private fun stageWordBrush(
    textColor: Color,
    tint: Color,
    accentColor: Color,
    arrive: Float,
    current: Float,
    alpha: Float,
): Brush =
    Brush.verticalGradient(
        listOf(
            lerp(lerp(textColor, tint, arrive), Color.White, 0.22f * current).copy(alpha = alpha),
            lerp(textColor, accentColor, 0.35f + 0.45f * current).copy(alpha = alpha),
        ),
    )

@Composable
@ReadOnlyComposable
private fun stageWordGlow(
    textShadow: Shadow?,
    accentColor: Color,
    current: Float,
    fontSizePx: Float,
    glyphAlpha: Float,
): Shadow {
    val onLight = LocalStageOnLight.current
    // Static per word-state on purpose: an animated glow would repaint a large blurred shadow
    // for every word on every frame and stall the stage on iPad.
    val glowColor =
        if (onLight) {
            lerp(Color.Transparent, accentColor.copy(alpha = 0.42f), current)
        } else {
            // Alpha ramps with `current`: an unsung word must not project a blurred silhouette.
            lerp(Color.Black.copy(alpha = 0.5f * current), accentColor.copy(alpha = 0.78f), current)
        }
    val glowBlur = fontSizePx * if (onLight) 0.12f else (0.14f + 0.26f * current)
    val base =
        if (textShadow == null) {
            Shadow(color = glowColor, blurRadius = glowBlur)
        } else {
            Shadow(color = lerp(textShadow.color, glowColor, current), blurRadius = maxOf(textShadow.blurRadius, glowBlur))
        }
    // The readability shadow must not outlive its glyph: future words (brush alpha 0) would
    // otherwise render as pure blurred silhouettes - the "jelly words" bug.
    return base.copy(color = base.color.copy(alpha = base.color.alpha * glyphAlpha.coerceIn(0f, 1f)))
}

/** A small glyph shown beside words that have one, for the "visual" style family. */
private fun stageWordSymbol(word: String): String? =
    when (word.lowercase().trimEnd('.', ',', '!', '?', '\u0092', '\'')) {
        "love", "heart", "hearts" -> "\u2665"
        "star", "stars" -> "\u2605"
        "moon" -> "\u263E"
        "sun" -> "\u2600"
        "fire", "burn", "burning" -> "\u2668"
        "rain", "raining" -> "\u2602"
        "music", "song", "sing", "singing" -> "\u266A"
        "lightning", "electric" -> "\u26A1"
        "eye", "eyes" -> "\u25C9"
        "crown" -> "\u265B"
        "diamond", "diamonds" -> "\u25C6"
        "flower", "rose" -> "\u273F"
        else -> null
    }

private fun stageWordProgress(
    word: StageWord,
    positionMs: Long,
): Float =
    when {
        positionMs >= word.endMs -> 1f
        positionMs <= word.startMs -> 0f
        else -> (positionMs - word.startMs).toFloat() / (word.endMs - word.startMs).coerceAtLeast(1L)
    }

private fun stageCurrentWordIndex(
    words: List<StageWord>,
    positionMs: Long,
): Int {
    val current = words.indexOfFirst { positionMs in it.startMs..it.endMs }
    if (current >= 0) return current
    return words.count { positionMs >= it.endMs }.coerceIn(0, (words.size - 1).coerceAtLeast(0))
}

@Composable
internal fun StageStyleContent(
    style: StageStyle,
    lyrics: List<LyricsEntry>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
    showTranslations: Boolean = false,
) {
    val mainIndex by remember(lyrics, positionState) {
        derivedStateOf { stageMainIndex(lyrics, positionState.value) }
    }
    val activeTranslation =
        if (showTranslations) {
            lyrics.getOrNull(mainIndex)?.translatedText?.takeIf { it.isNotBlank() }
        } else {
            null
        }
    val stageContentHeight = if (activeTranslation != null) (maxHeight - 52.dp).coerceAtLeast(80.dp) else maxHeight
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (style == StageStyle.NATIVE_DESIGN) {
                StageNativeThread(
                    lyrics,
                    mainIndex,
                    positionState,
                    textColor,
                    accentColor,
                    onAccentColor,
                    maxWidth,
                    stageContentHeight,
                    textShadow,
                )
            } else {
                AnimatedContent(
                    targetState = mainIndex,
                    transitionSpec = {
                        val forward = targetState >= initialState
                        val enterShift: (Int) -> Int = { if (forward) it / 7 else -it / 7 }
                        val exitShift: (Int) -> Int = { if (forward) -it / 9 else it / 9 }
                        val enter =
                            fadeIn(tween(durationMillis = 360, easing = StageEase)) +
                                slideInVertically(animationSpec = StageLineSpringOffset, initialOffsetY = enterShift) +
                                scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.78f, stiffness = 210f))
                        val exit =
                            fadeOut(tween(durationMillis = 260, easing = StageEase)) +
                                slideOutVertically(
                                    animationSpec = tween(durationMillis = 320, easing = StageEase),
                                    targetOffsetY = exitShift,
                                ) +
                                scaleOut(targetScale = 0.96f, animationSpec = tween(durationMillis = 300, easing = StageEase))
                        enter.togetherWith(exit).using(SizeTransform(clip = false))
                    },
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                    label = "StageLineFlow",
                ) { lineIdx ->
                    val entry = lyrics.getOrNull(lineIdx)
                    val following = lyrics.getOrNull(lineIdx + 1)
                    val words = remember(entry, following) { entry?.let { stageWords(it, following) }.orEmpty() }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        when (style) {
                            StageStyle.SHIP -> {
                                StageShipWall(words, positionState, textColor, accentColor, maxWidth, stageContentHeight, textShadow)
                            }

                            StageStyle.FISHEYE -> {
                                StageFisheye(
                                    words,
                                    positionState,
                                    textColor,
                                    accentColor,
                                    maxWidth,
                                    stageContentHeight,
                                    textShadow,
                                    icons = false,
                                )
                            }

                            StageStyle.VISUAL -> {
                                StageVisualStack(
                                    words,
                                    positionState,
                                    textColor,
                                    accentColor,
                                    maxWidth,
                                    stageContentHeight,
                                    textShadow,
                                    icons = false,
                                )
                            }

                            StageStyle.FISHEYE_VISUAL -> {
                                StageFisheye(
                                    words,
                                    positionState,
                                    textColor,
                                    accentColor,
                                    maxWidth,
                                    stageContentHeight,
                                    textShadow,
                                    icons = true,
                                )
                            }

                            StageStyle.CODESTYLE -> {
                                StageCodestyle(words, positionState, textColor, accentColor, maxWidth, stageContentHeight, icons = false)
                            }

                            StageStyle.CODESTYLE_VISUAL -> {
                                StageCodestyle(words, positionState, textColor, accentColor, maxWidth, stageContentHeight, icons = true)
                            }

                            StageStyle.BRANCHES -> {
                                StageBranches(words, positionState, textColor, accentColor, maxWidth, stageContentHeight, textShadow)
                            }

                            StageStyle.WEB -> {
                                StageWeb(words, positionState, textColor, accentColor, maxWidth, stageContentHeight, textShadow)
                            }

                            StageStyle.CONSTELLATION -> {
                                StageConstellation(words, positionState, textColor, accentColor, maxWidth, stageContentHeight, textShadow)
                            }

                            StageStyle.NATIVE_DESIGN -> Unit
                        }
                    }
                }
            }
        }
        AnimatedContent(
            targetState = activeTranslation,
            transitionSpec = {
                fadeIn(tween(durationMillis = 260, easing = StageEase))
                    .togetherWith(fadeOut(tween(durationMillis = 180, easing = StageEase)))
            },
            contentAlignment = Alignment.Center,
            label = "StageTranslationLine",
        ) { translated ->
            if (!translated.isNullOrBlank()) {
                Text(
                    text = translated,
                    style =
                        TextStyle(
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            shadow = textShadow,
                        ),
                    color = textColor.copy(alpha = 0.80f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** Visual: a centred stack, one word per row, the sung word lifted and tinted. */
@Composable
private fun StageVisualStack(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
    icons: Boolean,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fontSize =
        remember(words, maxWidth, maxHeight, textMeasurer, density) {
            val maxWidthPx = with(density) { maxWidth.toPx() }
            val maxHeightPx = with(density) { maxHeight.toPx() }
            val minPx = with(density) { 26.sp.toPx() }
            var px = minOf(maxHeightPx / (words.size.coerceAtLeast(1) * 1.34f), maxWidthPx / 5f, with(density) { 104.sp.toPx() })
            px = px.coerceAtLeast(minPx)
            val stackSp = with(density) { px.toSp() }
            var style =
                TextStyle(fontSize = stackSp, lineHeight = stackSp * 1.18f, fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
            while (px > minPx &&
                words.any { word ->
                    textMeasurer.measure(word.text, style, maxLines = 1, softWrap = false).size.width > maxWidthPx
                }
            ) {
                px = (px * 0.9f).coerceAtLeast(minPx)
                val shrunkSp = with(density) { px.toSp() }
                style = style.copy(fontSize = shrunkSp, lineHeight = shrunkSp * 1.18f)
            }
            with(density) { px.toSp() }
        }
    val tint = remember(accentColor) { lerp(accentColor, Color.White, 0.38f) }
    val rowGap = with(density) { fontSize.toDp() } * 0.10f
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(rowGap)) {
        words.forEachIndexed { index, word ->
            StageVisualWord(word, index, positionState, textColor, tint, accentColor, fontSize, textShadow, icons)
        }
    }
}

@Composable
private fun StageVisualWord(
    word: StageWord,
    indexInLine: Int,
    positionState: State<Long>,
    textColor: Color,
    tint: Color,
    accentColor: Color,
    fontSize: TextUnit,
    textShadow: Shadow?,
    icons: Boolean,
) {
    val state by remember(word, positionState) { derivedStateOf { stageWordState(word, positionState.value) } }
    val arrive = stageWordArrival(state, indexInLine)
    val current by animateFloatAsState(
        targetValue = if (state == StageWordState.CURRENT) 1f else 0f,
        animationSpec = StageWordSpring,
        label = "VisualWordCurrent",
    )
    val density = LocalDensity.current
    val alpha = 0.30f + 0.70f * arrive - 0.26f * (arrive - current).coerceAtLeast(0f)
    val fontSizePx = with(density) { fontSize.toPx() }
    val style =
        TextStyle(
            brush = stageWordBrush(textColor, tint, accentColor, arrive, current, alpha),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Italic,
            letterSpacing = (-0.02).sp,
            shadow = stageWordGlow(textShadow, accentColor, current, fontSizePx, alpha),
        )
    val wordGap = with(density) { fontSize.toDp() } * 0.18f
    // Words rise a fraction of an em and fade in. The old masked slide (clipToBounds plus a
    // 1.6em translation) read as a hard guillotine cut across the glyphs mid-arrival.
    val risePx = fontSizePx * 0.3f
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(wordGap)) {
        Text(
            text = word.text,
            style = style,
            color = Color.Unspecified,
            maxLines = 1,
            softWrap = false,
            modifier =
                Modifier.graphicsLayer {
                    val scale = 0.92f + 0.08f * arrive + 0.10f * current
                    scaleX = scale
                    scaleY = scale
                    translationY = (1f - arrive) * risePx
                },
        )
        if (icons) {
            stageWordSymbol(word.text)?.let { symbol ->
                Text(
                    text = symbol,
                    style = style.copy(fontSize = fontSize * 0.72f),
                    color = Color.Unspecified,
                    modifier =
                        Modifier.graphicsLayer {
                            translationY = (1f - arrive) * risePx * 0.8f
                        },
                )
            }
        }
    }
}

/** Fisheye: a fixed five-slot lens; the words slide through it as they are sung. */
@Composable
private fun StageFisheye(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
    icons: Boolean,
) {
    val density = LocalDensity.current
    val currentIndex by remember(words, positionState) {
        derivedStateOf { stageCurrentWordIndex(words, positionState.value) }
    }
    val basePx = min(with(density) { maxHeight.toPx() } * 0.30f, with(density) { maxWidth.toPx() } / 5.2f)
    val baseSize = with(density) { basePx.coerceAtLeast(with(density) { 24.sp.toPx() }).toSp() }
    val slotGap = with(density) { baseSize.toDp() } * 0.16f
    val iconGap = with(density) { baseSize.toDp() } * 0.12f
    AnimatedContent(
        targetState = currentIndex,
        transitionSpec = {
            val forward = targetState >= initialState
            val enter =
                fadeIn(tween(durationMillis = 240, easing = StageEase)) +
                    slideInHorizontally(StageLineSpringOffset) { if (forward) it / 8 else -it / 8 }
            val exit =
                fadeOut(tween(durationMillis = 190, easing = StageEase)) +
                    slideOutHorizontally(tween(durationMillis = 220, easing = StageEase)) { if (forward) -it / 10 else it / 10 }
            enter.togetherWith(exit).using(SizeTransform(clip = false))
        },
        label = "FisheyeLens",
    ) { index ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(slotGap)) {
            for (distance in -2..2) {
                val word = words.getOrNull(index + distance)
                val weight =
                    when (kotlin.math.abs(distance)) {
                        0 -> 1f
                        1 -> 0.62f
                        else -> 0.40f
                    }
                val alpha =
                    when (kotlin.math.abs(distance)) {
                        0 -> 1f
                        1 -> 0.72f
                        else -> 0.42f
                    }
                val color = if (distance == 0) lerp(textColor, accentColor, 0.85f) else textColor
                val centerBrush =
                    if (distance == 0) {
                        Brush.verticalGradient(listOf(lerp(textColor, Color.White, 0.55f), lerp(textColor, accentColor, 0.8f)))
                    } else {
                        null
                    }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(iconGap)) {
                    Text(
                        text = word?.text.orEmpty(),
                        style =
                            TextStyle(
                                brush = centerBrush,
                                fontSize = baseSize * weight,
                                fontWeight = FontWeight.Black,
                                letterSpacing = (-0.02).sp,
                                shadow =
                                    if (distance == 0) {
                                        Shadow(color = accentColor.copy(alpha = 0.65f * alpha), blurRadius = 18f)
                                    } else {
                                        textShadow
                                    },
                            ),
                        color = if (centerBrush == null) color.copy(alpha = if (word == null) 0f else alpha) else Color.Unspecified,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (icons && word != null && distance == 0) {
                        stageWordSymbol(word.text)?.let { symbol ->
                            Text(text = symbol, style = TextStyle(fontSize = baseSize * 0.5f), color = accentColor)
                        }
                    }
                }
            }
        }
    }
}

/** Ship: the words of the line land one by one on a wall that drifts in 3D. */
@Composable
private fun StageShipWall(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layout =
        remember(words, maxWidth, maxHeight, textMeasurer, density) {
            buildStageLayout(
                words = words,
                maxWidthPx = with(density) { maxWidth.toPx() },
                maxHeightPx = with(density) { maxHeight.toPx() } * 0.92f,
                textMeasurer = textMeasurer,
                density = density,
            )
        }
    val drift = rememberInfiniteTransition(label = "ShipDrift")
    val yaw by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(durationMillis = 9000), RepeatMode.Reverse), label = "ShipYaw")
    val pitch by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(durationMillis = 6500), RepeatMode.Reverse), label = "ShipPitch")
    val driftXPx = with(density) { 7.dp.toPx() }
    val driftYPx = with(density) { 4.dp.toPx() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(layout.rowGap),
        // Plain 2D drift: a perspective-rotated layer rasterises soft on Skiko/iOS and turned
        // the whole wall into mush.
        modifier =
            Modifier.graphicsLayer {
                translationX = (yaw - 0.5f) * 2f * driftXPx
                translationY = (pitch - 0.5f) * 2f * driftYPx
            },
    ) {
        layout.rows.forEach { row ->
            // Apple-style depth of field: only the singing line stays sharp, the rest blurs softly.
            val rowStart = row.words.firstOrNull()?.startMs ?: 0L
            val rowEnd = row.words.lastOrNull()?.endMs ?: 0L
            val rowActive = positionState.value in rowStart..(rowEnd + 500L)
            val rowBlur by animateDpAsState(
                targetValue = if (rowActive) 0.dp else 5.5.dp,
                animationSpec = tween(durationMillis = 440, easing = StageEase),
                label = "ShipRowBlur",
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(layout.wordGap),
                modifier = if (rowBlur > 0.1.dp) Modifier.blur(rowBlur) else Modifier,
            ) {
                row.words.forEachIndexed { index, word ->
                    StageShipWord(word, index, positionState, textColor, accentColor, layout.fontSize, density, textShadow)
                }
            }
        }
    }
}

@Composable
private fun StageShipWord(
    word: StageWord,
    indexInLine: Int,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    fontSize: TextUnit,
    density: Density,
    textShadow: Shadow?,
) {
    val state by remember(word, positionState) { derivedStateOf { stageWordState(word, positionState.value) } }
    val arrive = stageWordArrival(state, indexInLine)
    val current by animateFloatAsState(
        targetValue = if (state == StageWordState.CURRENT) 1f else 0f,
        animationSpec = StageWordSpring,
        label = "ShipWordCurrent",
    )
    val fontSizePx = with(density) { fontSize.toPx() }
    Text(
        text = word.text,
        style =
            stageWordStyle(fontSize, textShadow).copy(
                brush = stageWordBrush(textColor, lerp(accentColor, Color.White, 0.3f), accentColor, arrive, current, arrive),
                shadow = stageWordGlow(textShadow, accentColor, current, fontSizePx, arrive),
            ),
        color = Color.Unspecified,
        maxLines = 1,
        softWrap = false,
        modifier =
            Modifier.graphicsLayer {
                val lift = 1.02f + 0.08f * current
                scaleX = lift
                scaleY = lift
                translationY = (1f - arrive) * fontSizePx * 0.3f
            },
    )
}

private val CodeStringGreen = Color(0xFF7EE787)
private val CodeCursorRed = Color(0xFFFF5F56)
private val CodeGutterGrey = Color(0xFF8B949E)

/** Codestyle: the line typed out as code under a blinking red cursor. */
@Composable
private fun StageCodestyle(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    icons: Boolean,
) {
    val density = LocalDensity.current
    val fontSize =
        with(density) {
            min(with(density) { maxWidth.toPx() } / 26f, with(density) { 22.sp.toPx() })
                .coerceAtLeast(with(density) { 12.sp.toPx() })
                .toSp()
        }
    val position = positionState.value
    val typed =
        remember(words, position, icons) {
            buildAnnotatedString {
                words.forEach { word ->
                    val visible =
                        when {
                            position >= word.endMs -> word.text.length
                            position >= word.startMs -> (stageWordProgress(word, position) * word.text.length).toInt()
                            else -> 0
                        }
                    if (visible > 0) {
                        val singing = position < word.endMs
                        withStyle(SpanStyle(color = if (singing) accentColor else CodeStringGreen)) {
                            append("\"" + word.text.take(visible) + "\"")
                        }
                        if (icons && position >= word.endMs) {
                            stageWordSymbol(word.text)?.let { symbol ->
                                withStyle(SpanStyle(color = accentColor)) { append(" " + symbol) }
                            }
                        }
                        append(" ")
                    }
                }
            }
        }
    val blink by rememberInfiniteTransition(label = "CodeCursor").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 450), RepeatMode.Reverse),
        label = "CodeCursorBlink",
    )
    val code =
        buildAnnotatedString {
            append(typed)
            withStyle(SpanStyle(color = CodeCursorRed.copy(alpha = blink))) { append("\u258D") }
        }
    val dotSize = with(density) { fontSize.toDp() } * 0.55f
    val gutterGap = with(density) { fontSize.toDp() } * 0.8f
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(dotSize)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Color(0xFFFF5F56), Color(0xFFFEBC2E), Color(0xFF28C840)).forEach { dot ->
                Box(modifier = Modifier.size(dotSize).background(dot, RoundedCornerShape(50)))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gutterGap)) {
            Text(text = "01", style = TextStyle(fontSize = fontSize, fontFamily = FontFamily.Monospace), color = CodeGutterGrey)
            Text(
                text = code,
                style = TextStyle(fontSize = fontSize, fontFamily = FontFamily.Monospace),
                color = textColor,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Branches: a line draws itself across the stage and every word lights a node on it. */
@Composable
private fun StageBranches(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
) {
    val density = LocalDensity.current
    val widthPx = with(density) { maxWidth.toPx() }
    val heightPx = with(density) { maxHeight.toPx() }
    val nodes =
        remember(words, widthPx, heightPx) {
            words.mapIndexed { index, _ ->
                val t = (index + 0.5f) / words.size.coerceAtLeast(1)
                Offset(widthPx * t, heightPx * 0.5f + sin(index * 1.9f + 0.6f) * heightPx * 0.16f)
            }
        }
    val path =
        remember(nodes) {
            Path().apply {
                if (nodes.isNotEmpty()) {
                    moveTo(nodes.first().x, nodes.first().y)
                    for (i in 1 until nodes.size) {
                        val mid = Offset((nodes[i - 1].x + nodes[i].x) / 2f, (nodes[i - 1].y + nodes[i].y) / 2f)
                        quadraticBezierTo(nodes[i - 1].x, nodes[i - 1].y, mid.x, mid.y)
                    }
                    lineTo(nodes.last().x, nodes.last().y)
                }
            }
        }
    val position = positionState.value
    val currentIndex = stageCurrentWordIndex(words, position)
    val fraction = words.getOrNull(currentIndex)?.let { stageWordProgress(it, position) } ?: 0f
    val litFraction = ((currentIndex + fraction) / words.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val measure = remember { PathMeasure() }
    val litPath = remember { Path() }
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 2f.dp.toPx(), cap = StrokeCap.Round)
            drawPath(path, textColor.copy(alpha = 0.22f), style = stroke)
            measure.setPath(path, false)
            val length = measure.length
            if (length > 0f && litFraction > 0f) {
                litPath.rewind()
                measure.getSegment(0f, length * litFraction, litPath, true)
                drawPath(litPath, accentColor, style = Stroke(width = 3f.dp.toPx(), cap = StrokeCap.Round))
            }
            nodes.forEachIndexed { index, node ->
                when {
                    index == currentIndex -> {
                        drawCircle(accentColor.copy(alpha = 0.25f), radius = 14f.dp.toPx(), center = node)
                        drawCircle(accentColor, radius = 6f.dp.toPx(), center = node)
                    }

                    index < currentIndex -> {
                        drawCircle(accentColor.copy(alpha = 0.8f), radius = 4f.dp.toPx(), center = node)
                    }

                    else -> {
                        drawCircle(textColor.copy(alpha = 0.25f), radius = 3f.dp.toPx(), center = node)
                    }
                }
            }
        }
        nodes.forEachIndexed { index, node ->
            val word = words.getOrNull(index) ?: return@forEachIndexed
            val isCurrent = index == currentIndex
            val xDp = with(density) { node.x.toDp() }
            val yDp = with(density) { node.y.toDp() }
            Box(
                modifier = Modifier.offset(xDp - 70.dp, if (isCurrent) yDp - 46.dp else yDp + 12.dp).width(140.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = word.text,
                    style =
                        TextStyle(
                            fontSize = if (isCurrent) 22.sp else 13.sp,
                            fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Medium,
                            shadow = textShadow,
                        ),
                    color =
                        when {
                            isCurrent -> accentColor
                            index < currentIndex -> textColor.copy(alpha = 0.55f)
                            else -> textColor.copy(alpha = 0.22f)
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Web: the line spun into a spider's web, a strand for every word. */
@Composable
private fun StageWeb(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
) {
    val density = LocalDensity.current
    val widthPx = with(density) { maxWidth.toPx() }
    val heightPx = with(density) { maxHeight.toPx() }
    val center = Offset(widthPx / 2f, heightPx * 0.52f)
    val radius = min(widthPx, heightPx) * 0.34f
    val count = words.size.coerceAtLeast(3)
    val tips =
        remember(count, center, radius) {
            (0 until count).map { i ->
                val angle = -PI.toFloat() / 2f + i * 2f * PI.toFloat() / count
                Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)
            }
        }
    val position = positionState.value
    val currentIndex = stageCurrentWordIndex(words, position)
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            listOf(0.45f, 0.72f, 1f).forEach { ring ->
                drawCircle(
                    color = textColor.copy(alpha = 0.16f),
                    radius = radius * ring,
                    center = center,
                    style = Stroke(width = 1f.dp.toPx()),
                )
            }
            for (i in 0 until count) {
                drawLine(textColor.copy(alpha = 0.16f), tips[i], tips[(i + 1) % count], strokeWidth = 1f.dp.toPx())
            }
            for (i in 0 until count) {
                val lit = i <= currentIndex && i < words.size
                drawLine(
                    color = if (lit) accentColor.copy(alpha = 0.85f) else textColor.copy(alpha = 0.20f),
                    start = center,
                    end = tips[i],
                    strokeWidth = if (i == currentIndex) 3f.dp.toPx() else 1.5f.dp.toPx(),
                )
                if (i < words.size) {
                    drawCircle(
                        color = if (lit) accentColor else textColor.copy(alpha = 0.3f),
                        radius = if (i == currentIndex) 5f.dp.toPx() else 3f.dp.toPx(),
                        center = tips[i],
                    )
                }
            }
        }
        words.forEachIndexed { index, word ->
            val tip = tips.getOrNull(index) ?: return@forEachIndexed
            val isCurrent = index == currentIndex
            val labelRadius = radius * 1.16f
            val angle = -PI.toFloat() / 2f + index * 2f * PI.toFloat() / count
            val x = center.x + cos(angle) * labelRadius
            val y = center.y + sin(angle) * labelRadius
            Box(
                modifier = Modifier.offset(with(density) { x.toDp() } - 60.dp, with(density) { y.toDp() } - 12.dp).width(120.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = word.text,
                    style =
                        TextStyle(
                            fontSize = if (isCurrent) 18.sp else 12.sp,
                            fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Medium,
                            shadow = textShadow,
                        ),
                    color =
                        when {
                            isCurrent -> accentColor
                            index < currentIndex -> textColor.copy(alpha = 0.6f)
                            else -> textColor.copy(alpha = 0.25f)
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Constellation: the line traced as a constellation, star by star. */
@Composable
private fun StageConstellation(
    words: List<StageWord>,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
) {
    val density = LocalDensity.current
    val widthPx = with(density) { maxWidth.toPx() }
    val heightPx = with(density) { maxHeight.toPx() }
    val stars =
        remember(words, widthPx, heightPx) {
            val random = Random(words.hashCode().toLong())
            words.map {
                Offset(
                    widthPx * (0.08f + random.nextFloat() * 0.84f),
                    heightPx * (0.10f + random.nextFloat() * 0.80f),
                )
            }
        }
    val position = positionState.value
    val currentIndex = stageCurrentWordIndex(words, position)
    val twinkle by rememberInfiniteTransition(label = "StarTwinkle").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1200), RepeatMode.Reverse),
        label = "StarTwinkleAlpha",
    )
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (i in 1..currentIndex.coerceAtMost(stars.size - 1)) {
                drawLine(accentColor.copy(alpha = 0.45f), stars[i - 1], stars[i], strokeWidth = 1.5f.dp.toPx())
            }
            stars.forEachIndexed { index, star ->
                when {
                    index == currentIndex -> {
                        drawCircle(accentColor.copy(alpha = 0.22f * twinkle), radius = 13f.dp.toPx(), center = star)
                        drawCircle(accentColor, radius = 4.5f.dp.toPx(), center = star)
                        val spark = 10f.dp.toPx() * twinkle
                        listOf(Offset(1f, 0f), Offset(0f, 1f), Offset(0.7f, 0.7f), Offset(-0.7f, 0.7f)).forEach { dir ->
                            drawLine(
                                color = accentColor.copy(alpha = 0.8f * twinkle),
                                start = star - dir * spark,
                                end = star + dir * spark,
                                strokeWidth = 1.2f.dp.toPx(),
                            )
                        }
                    }

                    index < currentIndex -> {
                        drawCircle(textColor.copy(alpha = 0.75f), radius = 3f.dp.toPx(), center = star)
                    }

                    else -> {
                        drawCircle(textColor.copy(alpha = 0.22f), radius = 1.6f.dp.toPx(), center = star)
                    }
                }
            }
        }
        words.forEachIndexed { index, word ->
            val star = stars.getOrNull(index) ?: return@forEachIndexed
            val isCurrent = index == currentIndex
            if (isCurrent || index < currentIndex) {
                Box(
                    modifier =
                        Modifier
                            .offset(with(density) { star.x.toDp() } + 10.dp, with(density) { star.y.toDp() } - 12.dp)
                            .width(130.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = word.text,
                        style =
                            TextStyle(
                                fontSize = if (isCurrent) 20.sp else 11.sp,
                                fontWeight = if (isCurrent) FontWeight.Black else FontWeight.Medium,
                                shadow = textShadow,
                            ),
                        color = if (isCurrent) accentColor else textColor.copy(alpha = 0.35f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Native Design: the song as a message thread, a bubble for every line. */
@Composable
private fun StageNativeThread(
    lyrics: List<LyricsEntry>,
    mainIndex: Int,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    maxWidth: Dp,
    maxHeight: Dp,
    textShadow: Shadow?,
) {
    AnimatedContent(
        targetState = mainIndex,
        transitionSpec = {
            val forward = targetState >= initialState
            val enter =
                fadeIn(tween(durationMillis = 340, easing = StageEase)) +
                    slideInVertically(StageLineSpringOffset) { if (forward) it / 6 else -it / 6 }
            val exit =
                fadeOut(tween(durationMillis = 240, easing = StageEase)) +
                    slideOutVertically(tween(durationMillis = 280, easing = StageEase)) { if (forward) -it / 10 else it / 10 }
            enter.togetherWith(exit).using(SizeTransform(clip = false))
        },
        label = "NativeThread",
    ) { index ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            for (i in (index - 3).coerceAtLeast(0)..index) {
                StageThreadBubble(
                    entry = lyrics.getOrNull(i),
                    following = lyrics.getOrNull(i + 1),
                    isCurrent = i == index,
                    positionState = positionState,
                    textColor = textColor,
                    accentColor = accentColor,
                    onAccentColor = onAccentColor,
                    maxWidth = maxWidth,
                    textShadow = textShadow,
                )
            }
        }
    }
}

@Composable
private fun StageThreadBubble(
    entry: LyricsEntry?,
    following: LyricsEntry?,
    isCurrent: Boolean,
    positionState: State<Long>,
    textColor: Color,
    accentColor: Color,
    onAccentColor: Color,
    maxWidth: Dp,
    textShadow: Shadow?,
) {
    val shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    if (isCurrent && entry != null) {
        val words = remember(entry, following) { stageWords(entry, following) }
        val position = positionState.value
        val annotated =
            buildAnnotatedString {
                words.forEach { word ->
                    val singing = position in word.startMs..word.endMs
                    val color =
                        when {
                            singing -> Color.White
                            position >= word.endMs -> Color.White.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.45f)
                        }
                    withStyle(SpanStyle(color = color, fontWeight = if (singing) FontWeight.ExtraBold else FontWeight.Bold)) {
                        append(word.text)
                        append(" ")
                    }
                }
            }
        Box(
            modifier =
                Modifier
                    .background(Color.White.copy(alpha = 0.22f), shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .fillMaxWidth(0.86f),
        ) {
            Text(text = annotated, style = TextStyle(fontSize = 18.sp, shadow = textShadow))
        }
    } else {
        Box(
            modifier =
                Modifier
                    .background(textColor.copy(alpha = 0.14f), shape)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .fillMaxWidth(0.72f),
        ) {
            Text(
                text = entry?.text.orEmpty(),
                style = TextStyle(fontSize = 15.sp),
                color = textColor.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ==== shared stage helpers ====

internal enum class StageWordState { FUTURE, CURRENT, PAST }

internal data class StageWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
)

internal data class StageRow(
    val words: List<StageWord>,
    val widthPx: Float,
)

internal data class StageLayout(
    val rows: List<StageRow>,
    val fontSize: TextUnit,
    val rowGap: Dp,
    val wordGap: Dp,
)

internal fun stageIsSingable(entry: LyricsEntry?): Boolean = entry != null && !entry.isBackground && entry.text.isNotBlank()

internal fun stageMainIndex(
    lyrics: List<LyricsEntry>,
    positionMs: Long,
): Int {
    if (lyrics.isEmpty()) return -1
    val current = LyricsUtils.findCurrentLineIndex(lyrics, positionMs)
    if (stageIsSingable(lyrics.getOrNull(current))) return current
    for (index in (current + 1).coerceAtLeast(0) until lyrics.size) {
        if (stageIsSingable(lyrics[index])) return index
    }
    for (index in (current - 1).coerceAtLeast(0) downTo 0) {
        if (stageIsSingable(lyrics[index])) return index
    }
    return -1
}

internal fun stageNextIndex(
    lyrics: List<LyricsEntry>,
    mainIndex: Int,
): Int {
    for (index in (mainIndex + 1).coerceAtLeast(0) until lyrics.size) {
        if (stageIsSingable(lyrics[index])) return index
    }
    return -1
}

/** Word timings when the provider has them, otherwise an even spread across the line. */
internal fun stageWords(
    entry: LyricsEntry,
    followingEntry: LyricsEntry?,
): List<StageWord> {
    val timed =
        entry.words
            ?.filter { !it.isBackground && !it.isLineTimed && it.endTime > it.startTime }
            ?.takeIf { it.isNotEmpty() }
    if (timed != null) {
        return timed
            .map { word ->
                StageWord(
                    text = word.text.trim(),
                    startMs = (word.startTime * 1000).toLong(),
                    endMs = (word.endTime * 1000).toLong(),
                )
            }.filter { it.text.isNotEmpty() }
    }
    val tokens =
        entry.text
            .split(' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()
    val lineEnd = LyricsUtils.getLineEndTime(entry, followingEntry, LyricsUtils.FINAL_DYNAMIC_LINE_DURATION_MS)
    val span = (lineEnd - entry.time).coerceIn(300L, 8000L)
    val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
    var elapsedChars = 0
    return tokens.map { token ->
        val start = entry.time + span * elapsedChars / totalChars
        elapsedChars += token.length
        val end = entry.time + span * elapsedChars / totalChars
        StageWord(text = token, startMs = start, endMs = end)
    }
}

internal fun stageWordState(
    word: StageWord,
    positionMs: Long,
): StageWordState =
    when {
        positionMs >= word.endMs -> StageWordState.PAST
        positionMs >= word.startMs -> StageWordState.CURRENT
        else -> StageWordState.FUTURE
    }

internal fun stageWordStyle(
    fontSize: TextUnit,
    shadow: Shadow? = null,
): TextStyle =
    TextStyle(
        fontSize = fontSize,
        // Explicit line height: the row-pitch maths in stageLayoutFits() assumes it, and
        // platform-default leading differs between iOS and Android.
        lineHeight = fontSize * 1.18f,
        fontWeight = FontWeight.Black,
        letterSpacing = (-0.02).sp,
        shadow = shadow,
    )

/** Largest font size at which the words fit the stage, wrapped into rows. */
internal fun buildStageLayout(
    words: List<StageWord>,
    maxWidthPx: Float,
    maxHeightPx: Float,
    textMeasurer: TextMeasurer,
    density: Density,
): StageLayout {
    if (words.isEmpty()) return StageLayout(emptyList(), 48.sp, 0.dp, 0.dp)
    val maxFontPx = minOf(maxWidthPx / 4.4f, maxHeightPx / 3.4f, with(density) { 132.sp.toPx() })
    val minFontPx = with(density) { 28.sp.toPx() }
    var fontPx = maxFontPx.coerceAtLeast(minFontPx)
    var rows = wrapStageWords(words, fontPx, maxWidthPx, textMeasurer, density)
    while (fontPx > minFontPx && !stageLayoutFits(rows, fontPx, maxWidthPx, maxHeightPx)) {
        fontPx = (fontPx * 0.9f).coerceAtLeast(minFontPx)
        rows = wrapStageWords(words, fontPx, maxWidthPx, textMeasurer, density)
    }
    val hardCapPx = minOf(with(density) { 132.sp.toPx() }, maxHeightPx / 1.6f)
    val targetWidth = maxWidthPx * 0.88f
    while (fontPx < hardCapPx && rows.maxOf { it.widthPx } < targetWidth) {
        val next = (fontPx * 1.08f).coerceAtMost(hardCapPx)
        val nextRows = wrapStageWords(words, next, maxWidthPx, textMeasurer, density)
        if (!stageLayoutFits(nextRows, next, maxWidthPx, maxHeightPx)) break
        fontPx = next
        rows = nextRows
    }
    return StageLayout(
        rows = rows,
        fontSize = with(density) { fontPx.toSp() },
        rowGap = with(density) { (fontPx * 0.06f).toDp() },
        wordGap = with(density) { (fontPx * 0.26f).toDp() },
    )
}

internal fun stageLayoutFits(
    rows: List<StageRow>,
    fontPx: Float,
    maxWidthPx: Float,
    maxHeightPx: Float,
): Boolean = rows.all { it.widthPx <= maxWidthPx } && rows.size * fontPx * 1.3f <= maxHeightPx

internal fun wrapStageWords(
    words: List<StageWord>,
    fontPx: Float,
    maxWidthPx: Float,
    textMeasurer: TextMeasurer,
    density: Density,
): List<StageRow> {
    val style = stageWordStyle(with(density) { fontPx.toSp() })
    val gapPx = fontPx * 0.26f
    val rows = mutableListOf<StageRow>()
    var current = mutableListOf<StageWord>()
    var width = 0f
    words.forEach { word ->
        val wordWidth =
            textMeasurer
                .measure(text = word.text, style = style, maxLines = 1, softWrap = false)
                .size.width
                .toFloat()
        val nextWidth = if (current.isEmpty()) wordWidth else width + gapPx + wordWidth
        if (current.isNotEmpty() && nextWidth > maxWidthPx) {
            rows += StageRow(current, width)
            current = mutableListOf(word)
            width = wordWidth
        } else {
            current.add(word)
            width = nextWidth
        }
    }
    if (current.isNotEmpty()) rows += StageRow(current, width)
    return rows
}

/**
 * Apple Music-style backdrop: a soft vertical wash mixed from the album palette instead of the
 * album photo. Stops are tamed to stay dark enough for white lyrics and chrome to sit on.
 */
@Composable
internal fun AlbumColorWashBackground(
    colors: List<Color>,
    modifier: Modifier = Modifier,
) {
    val stops =
        remember(colors) {
            val base =
                colors
                    .ifEmpty { listOf(Color(0xFF24222B), Color(0xFF1B1A20), Color(0xFF141318)) }
                    .map { c ->
                        val l = c.luminance()
                        lerp(c, Color(l, l, l), 0.25f)
                    }

            fun Color.tamed(target: Float): Color {
                val l = luminance()
                if (l <= target || l < 0.001f) return this
                val k = (target / l).coerceIn(0.2f, 1f)
                return Color(red = red * k, green = green * k, blue = blue * k, alpha = 1f)
            }
            listOf(
                base.first().tamed(0.26f),
                base[(base.size - 1) / 2].tamed(0.19f),
                base.last().tamed(0.13f),
            )
        }
    Box(
        modifier =
            modifier
                .background(Brush.verticalGradient(stops))
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.08f), Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.30f),
                            radius = maxOf(size.width, size.height) * 0.8f,
                        ),
                    )
                },
    )
}
