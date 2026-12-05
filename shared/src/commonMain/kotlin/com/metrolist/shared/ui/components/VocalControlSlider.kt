/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.vocal_control
import com.metrolist.shared.generated.resources.vocal_control_karaoke
import com.metrolist.shared.generated.resources.vocal_control_original
import com.metrolist.shared.generated.resources.vocal_control_percent
import com.metrolist.shared.playback.LocalPlayerSession
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.haptics.HapticEvent
import com.metrolist.shared.ui.haptics.rememberMetrolistHaptics
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

private const val AUTO_COLLAPSE_DELAY_MS = 3_500L

private val CollapsedPillSize = 46.dp
private val ExpandedPillWidth = 52.dp
private val ExpandedPillHeight = 192.dp

/**
 * Floating Apple Music Sing-inspired vocal control pill.
 *
 * - Collapsed: compact translucent frosted glass circle with a microphone + sparkles icon and an
 *   active vocal-level progress ring when karaoke attenuation is engaged.
 * - Expanded: vertical frosted glass pill (`52dp x 192dp`) with liquid bottom-up fill reflecting
 *   the live vocal volume (`0%` Karaoke at bottom -> `100%` Original at top).
 *
 * Interaction:
 * - Tap collapsed while inactive: engages Karaoke mode immediately (`15%` or last used level) and
 *   expands the vertical slider for fine-tuning.
 * - Tap collapsed while active: expands the vertical slider.
 * - Long-press collapsed while active: instant reset back to `100%` original vocals.
 * - Drag vertically on expanded pill (or tap anywhere along the track): smoothly adjusts vocals
 *   with subtle haptic detents.
 * - Tap the bottom mic icon inside the expanded pill: toggles between Karaoke and Original vocals.
 */
@Composable
fun FloatingVocalControlPill(
    textColor: Color,
    visible: Boolean,
    modifier: Modifier = Modifier,
    collapsedSize: Dp = CollapsedPillSize,
    keepVisibleWhenActive: Boolean = true,
) {
    val playerSession = LocalPlayerSession.current ?: return
    val isAvailable by playerSession.isVocalControlAvailable.collectAsState()
    val vocalLevel by playerSession.vocalLevel.collectAsState()
    val vocalControlEnabled = Settings.shared.vocalControlEnabled
    val defaultKaraokeLevel = Settings.shared.vocalControlDefaultLevel.coerceIn(0f, 0.75f)

    LaunchedEffect(vocalControlEnabled) {
        if (!vocalControlEnabled && vocalLevel < 0.998f) {
            playerSession.setVocalLevel(1f)
        }
    }

    val shouldShow = vocalControlEnabled && (visible || (keepVisibleWhenActive && vocalLevel < 0.98f)) && isAvailable
    AnimatedVisibility(
        visible = shouldShow,
        enter = fadeIn(tween(220)) + scaleIn(tween(240), initialScale = 0.86f),
        exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.86f),
        modifier = modifier,
    ) {
        VocalControlPillContent(
            vocalLevel = vocalLevel,
            defaultKaraokeLevel = defaultKaraokeLevel,
            onVocalLevelChange = playerSession::setVocalLevel,
            textColor = textColor,
            collapsedSize = collapsedSize,
        )
    }
}

@Composable
private fun VocalControlPillContent(
    vocalLevel: Float,
    defaultKaraokeLevel: Float,
    onVocalLevelChange: (Float) -> Unit,
    textColor: Color,
    collapsedSize: Dp,
) {
    val haptics = rememberMetrolistHaptics()
    val density = LocalDensity.current

    var expanded by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var interactionNonce by remember { mutableIntStateOf(0) }
    var lastKaraokeLevel by remember { mutableFloatStateOf(defaultKaraokeLevel) }
    var lastDetentBucket by remember { mutableIntStateOf(-1) }

    val currentVocalLevel by rememberUpdatedState(vocalLevel.coerceIn(0f, 1f))
    val currentOnVocalLevelChange by rememberUpdatedState(onVocalLevelChange)
    val isKaraokeActive = vocalLevel < 0.98f

    LaunchedEffect(defaultKaraokeLevel) {
        lastKaraokeLevel = defaultKaraokeLevel
    }

    LaunchedEffect(vocalLevel) {
        if (vocalLevel < 0.92f) {
            lastKaraokeLevel = vocalLevel.coerceIn(0f, 0.85f)
        }
    }

    LaunchedEffect(expanded, isDragging, interactionNonce) {
        if (expanded && !isDragging) {
            delay(AUTO_COLLAPSE_DELAY_MS)
            expanded = false
        }
    }

    val pillWidth by animateDpAsState(
        targetValue = if (expanded) ExpandedPillWidth else collapsedSize,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "vocalPillWidth",
    )
    val pillHeight by animateDpAsState(
        targetValue = if (expanded) ExpandedPillHeight else collapsedSize,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "vocalPillHeight",
    )
    val visualLevel by animateFloatAsState(
        targetValue = vocalLevel.coerceIn(0f, 1f),
        animationSpec =
            if (isDragging) {
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
            } else {
                spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
            },
        label = "vocalVisualLevel",
    )

    // Adapt glass palette to both dark backdrops and light pastel frosted backdrops (e.g. light covers).
    val isLightBackdrop = textColor.luminance() < 0.5f
    val glassTrackColor by animateColorAsState(
        targetValue =
            when {
                expanded && isLightBackdrop -> Color(0xFF1A1B20).copy(alpha = 0.42f)
                expanded -> Color(0xFF0E1016).copy(alpha = 0.48f)
                isKaraokeActive && isLightBackdrop -> Color(0xFF1A1B20).copy(alpha = 0.84f)
                isKaraokeActive -> Color.White.copy(alpha = 0.90f)
                isLightBackdrop -> Color(0xFF1A1B20).copy(alpha = 0.16f)
                else -> Color.White.copy(alpha = 0.18f)
            },
        animationSpec = tween(220),
        label = "vocalGlassTrack",
    )
    val glassBorderColor by animateColorAsState(
        targetValue =
            when {
                expanded -> Color.White.copy(alpha = if (isLightBackdrop) 0.34f else 0.26f)
                isKaraokeActive && isLightBackdrop -> Color.Black.copy(alpha = 0.22f)
                isKaraokeActive -> Color.White.copy(alpha = 0.95f)
                isLightBackdrop -> Color.Black.copy(alpha = 0.14f)
                else -> Color.White.copy(alpha = 0.28f)
            },
        animationSpec = tween(220),
        label = "vocalGlassBorder",
    )
    val fillColor = Color.White.copy(alpha = 0.92f)
    val expandedBottomIconCovered = visualLevel > 0.16f
    val iconColor by animateColorAsState(
        targetValue =
            when {
                expanded && expandedBottomIconCovered -> Color(0xFF111216).copy(alpha = 0.86f)
                expanded -> Color.White.copy(alpha = 0.94f)
                isKaraokeActive && isLightBackdrop -> Color.White
                isKaraokeActive -> Color(0xFF111216)
                isLightBackdrop -> Color(0xFF121318).copy(alpha = 0.86f)
                else -> Color.White.copy(alpha = 0.94f)
            },
        animationSpec = tween(160),
        label = "vocalIconColor",
    )

    val pillShape = RoundedCornerShape(pillWidth / 2f)
    val expandedHeightPx = with(density) { ExpandedPillHeight.toPx() }
    val bottomToggleZonePx = with(density) { 48.dp.toPx() }

    fun updateLevelFromY(
        yPx: Float,
        heightPx: Float,
    ) {
        val usableHeight = heightPx.coerceAtLeast(1f)
        val raw = (1f - (yPx / usableHeight)).coerceIn(0f, 1f)
        // Magnetic snap near 0% (pure karaoke) and 100% (bypass) for clean endpoints.
        val snapped =
            when {
                raw < 0.03f -> 0f
                raw > 0.97f -> 1f
                else -> raw
            }
        val bucket =
            when {
                snapped <= 0.01f -> 0
                abs(snapped - defaultKaraokeLevel) < 0.03f -> 1
                abs(snapped - 0.50f) < 0.03f -> 2
                snapped >= 0.99f -> 3
                else -> -1
            }
        if (bucket != -1 && bucket != lastDetentBucket) {
            haptics.perform(if (bucket == 0 || bucket == 3) HapticEvent.DRAG_SNAP else HapticEvent.SEGMENT_TICK)
            lastDetentBucket = bucket
        } else if (bucket == -1) {
            lastDetentBucket = -1
        }
        currentOnVocalLevelChange(snapped)
        interactionNonce++
    }

    val percent = (vocalLevel * 100f).roundToInt().coerceIn(0, 100)
    val vocalControlLabel = stringResource(Res.string.vocal_control)
    val badgeText =
        when {
            percent <= 2 -> stringResource(Res.string.vocal_control_karaoke)
            percent >= 98 -> stringResource(Res.string.vocal_control_original)
            else -> stringResource(Res.string.vocal_control_percent, percent)
        }

    Row(
        verticalAlignment = Alignment.Bottom,
    ) {
        // Subtle floating status pill beside the slider ONLY while actively dragging.
        AnimatedVisibility(
            visible = expanded && isDragging,
            enter = fadeIn(tween(120)) + scaleIn(tween(140), initialScale = 0.92f),
            exit = fadeOut(tween(160)) + scaleOut(tween(140), targetScale = 0.92f),
            modifier = Modifier.padding(bottom = 14.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF101218).copy(alpha = 0.74f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }

        if (expanded && isDragging) {
            Spacer(modifier = Modifier.width(8.dp))
        }

        Box(
            modifier =
                Modifier
                    .width(pillWidth)
                    .height(pillHeight)
                    .shadow(
                        elevation = if (expanded) 12.dp else 4.dp,
                        shape = pillShape,
                        ambientColor = Color.Black.copy(alpha = 0.28f),
                        spotColor = Color.Black.copy(alpha = 0.32f),
                    ).clip(pillShape)
                    .background(glassTrackColor)
                    .border(width = 1.dp, color = glassBorderColor, shape = pillShape)
                    .semantics {
                        role = Role.Button
                        contentDescription = vocalControlLabel
                        stateDescription = badgeText
                    }.pointerInput(expanded) {
                        detectTapGestures(
                            onTap = { offset ->
                                if (!expanded) {
                                    if (currentVocalLevel >= 0.98f) {
                                        currentOnVocalLevelChange(lastKaraokeLevel)
                                        haptics.perform(HapticEvent.TOGGLE_ON)
                                    } else {
                                        haptics.perform(HapticEvent.PRESS)
                                    }
                                    expanded = true
                                    interactionNonce++
                                } else {
                                    // Tapping the bottom mic icon toggles Karaoke <-> Original;
                                    // tapping anywhere higher along the track jumps to that vocal level.
                                    if (offset.y >= size.height - bottomToggleZonePx) {
                                        if (currentVocalLevel < 0.98f) {
                                            currentOnVocalLevelChange(1f)
                                            haptics.perform(HapticEvent.TOGGLE_OFF)
                                        } else {
                                            currentOnVocalLevelChange(lastKaraokeLevel)
                                            haptics.perform(HapticEvent.TOGGLE_ON)
                                        }
                                        interactionNonce++
                                    } else {
                                        updateLevelFromY(offset.y, size.height.toFloat())
                                    }
                                }
                            },
                            onLongPress = {
                                if (!expanded && currentVocalLevel < 0.98f) {
                                    currentOnVocalLevelChange(1f)
                                    haptics.perform(HapticEvent.LONG_PRESS)
                                } else if (!expanded) {
                                    expanded = true
                                    interactionNonce++
                                    haptics.perform(HapticEvent.DRAG_START)
                                }
                            },
                        )
                    }.pointerInput(expanded) {
                        detectVerticalDragGestures(
                            onDragStart = { startOffset ->
                                isDragging = true
                                haptics.perform(HapticEvent.DRAG_START)
                                if (!expanded) {
                                    expanded = true
                                } else {
                                    updateLevelFromY(startOffset.y, size.height.toFloat())
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                if (expanded && size.height >= expandedHeightPx * 0.7f) {
                                    updateLevelFromY(change.position.y, size.height.toFloat())
                                } else {
                                    // Smooth relative drag while the pill is mid-expansion.
                                    val delta = -dragAmount / expandedHeightPx
                                    val next = (currentVocalLevel + delta).coerceIn(0f, 1f)
                                    currentOnVocalLevelChange(next)
                                    interactionNonce++
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                interactionNonce++
                            },
                            onDragCancel = {
                                isDragging = false
                                interactionNonce++
                            },
                        )
                    },
            contentAlignment = Alignment.BottomCenter,
        ) {
            // Subtle glass sheen + liquid level fill (expanded) or radial active ring (collapsed).
            Canvas(modifier = Modifier.matchParentSize()) {
                // Soft vertical glass sheen
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    Color.White.copy(alpha = if (expanded) 0.14f else 0.10f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.08f),
                                ),
                        ),
                )

                if (expanded) {
                    val fillHeight = size.height * visualLevel.coerceIn(0f, 1f)
                    if (fillHeight > 0.5f) {
                        val topY = size.height - fillHeight
                        drawRect(
                            color = fillColor,
                            topLeft = Offset(0f, topY),
                            size = Size(size.width, fillHeight),
                        )
                        // Subtle top meniscus highlight line
                        if (visualLevel in 0.02f..0.98f) {
                            drawLine(
                                color = Color.White.copy(alpha = 0.65f),
                                start = Offset(0f, topY + 0.5f),
                                end = Offset(size.width, topY + 0.5f),
                                strokeWidth = 1.5f,
                            )
                        }
                    }
                } else if (isKaraokeActive) {
                    // Active karaoke indicator ring showing remaining vocal level around the compact pill.
                    val strokePx = 2.5.dp.toPx()
                    val inset = strokePx * 1.15f
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val trackRingColor =
                        if (isLightBackdrop) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.16f)
                    val activeRingColor =
                        if (isLightBackdrop) Color.White.copy(alpha = 0.95f) else Color(0xFF111216).copy(alpha = 0.72f)
                    drawArc(
                        color = trackRingColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                    // Sweep reflects vocal attenuation intensity (more sweep = deeper karaoke).
                    val sweep = ((1f - visualLevel).coerceIn(0.08f, 1f)) * 360f
                    drawArc(
                        color = activeRingColor,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }

            // Custom Apple Music Sing-style Microphone + Sparkles glyph anchored at the bottom.
            Box(
                modifier =
                    Modifier
                        .size(collapsedSize)
                        .padding(bottom = if (expanded) 3.dp else 0.dp),
                contentAlignment = Alignment.Center,
            ) {
                VocalMicSparklesGlyph(
                    color = iconColor,
                    showSparkles = true,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/**
 * Crisp vector-drawn Microphone + Sparkles glyph matching Apple Music Sing's vocal icon.
 */
@Composable
private fun VocalMicSparklesGlyph(
    color: Color,
    showSparkles: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.088f

        // Mic capsule shifted slightly left-down so the top-right sparkles breathe cleanly.
        val cx = w * 0.44f
        val capsuleW = w * 0.30f
        val capsuleH = h * 0.44f
        val capsuleTop = h * 0.17f
        val capsuleLeft = cx - capsuleW * 0.5f

        drawRoundRect(
            color = color,
            topLeft = Offset(capsuleLeft, capsuleTop),
            size = Size(capsuleW, capsuleH),
            cornerRadius = CornerRadius(capsuleW * 0.5f, capsuleW * 0.5f),
        )

        // U-shaped cradle around lower half of capsule
        val cradleW = w * 0.50f
        val cradleH = h * 0.38f
        val cradleTop = h * 0.33f
        val cradleRect =
            Rect(
                left = cx - cradleW * 0.5f,
                top = cradleTop,
                right = cx + cradleW * 0.5f,
                bottom = cradleTop + cradleH,
            )
        drawArc(
            color = color,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = cradleRect.topLeft,
            size = cradleRect.size,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )

        // Stand stem + base
        val stemTop = cradleRect.bottom
        val stemBottom = h * 0.87f
        drawLine(
            color = color,
            start = Offset(cx, stemTop),
            end = Offset(cx, stemBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(cx - w * 0.16f, stemBottom),
            end = Offset(cx + w * 0.16f, stemBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )

        if (showSparkles) {
            // Primary 4-point sparkle (upper-right)
            drawFourPointSparkle(
                center = Offset(w * 0.79f, h * 0.24f),
                radius = w * 0.145f,
                color = color,
            )
            // Secondary delicate sparkle (mid-right)
            drawFourPointSparkle(
                center = Offset(w * 0.84f, h * 0.45f),
                radius = w * 0.085f,
                color = color,
            )
            // Tiny accent sparkle (upper-left)
            drawFourPointSparkle(
                center = Offset(w * 0.17f, h * 0.24f),
                radius = w * 0.075f,
                color = color,
            )
        }
    }
}

private fun DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val inner = radius * 0.26f
    val path =
        Path().apply {
            moveTo(center.x, center.y - radius)
            quadraticTo(center.x + inner * 0.35f, center.y - inner * 0.35f, center.x + radius, center.y)
            quadraticTo(center.x + inner * 0.35f, center.y + inner * 0.35f, center.x, center.y + radius)
            quadraticTo(center.x - inner * 0.35f, center.y + inner * 0.35f, center.x - radius, center.y)
            quadraticTo(center.x - inner * 0.35f, center.y - inner * 0.35f, center.x, center.y - radius)
            close()
        }
    drawPath(path = path, color = color)
}
