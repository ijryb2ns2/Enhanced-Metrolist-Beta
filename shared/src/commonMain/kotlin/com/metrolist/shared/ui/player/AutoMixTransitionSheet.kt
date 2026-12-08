@file:OptIn(ExperimentalMaterial3Api::class)
@file:Suppress("FunctionName")

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.automix_badge
import com.metrolist.shared.generated.resources.automix_bars
import com.metrolist.shared.generated.resources.automix_bpm
import com.metrolist.shared.generated.resources.automix_drag_hint
import com.metrolist.shared.generated.resources.automix_edit_transition
import com.metrolist.shared.generated.resources.automix_effect_filter_sweep
import com.metrolist.shared.generated.resources.automix_effect_high_pass
import com.metrolist.shared.generated.resources.automix_effect_low_pass
import com.metrolist.shared.generated.resources.automix_effect_none
import com.metrolist.shared.generated.resources.automix_effects
import com.metrolist.shared.generated.resources.automix_eq
import com.metrolist.shared.generated.resources.automix_eq_center_bass_swap
import com.metrolist.shared.generated.resources.automix_eq_end_bass_swap
import com.metrolist.shared.generated.resources.automix_eq_none
import com.metrolist.shared.generated.resources.automix_eq_start_bass_swap
import com.metrolist.shared.generated.resources.automix_n_bars
import com.metrolist.shared.generated.resources.automix_next_track_placeholder
import com.metrolist.shared.generated.resources.automix_preset_auto
import com.metrolist.shared.generated.resources.automix_preset_blend
import com.metrolist.shared.generated.resources.automix_preset_cut
import com.metrolist.shared.generated.resources.automix_preset_fade
import com.metrolist.shared.generated.resources.automix_preset_rise
import com.metrolist.shared.generated.resources.automix_preview_loading
import com.metrolist.shared.generated.resources.automix_preview_no_next
import com.metrolist.shared.generated.resources.automix_status_beat_matched
import com.metrolist.shared.generated.resources.automix_status_harmonic
import com.metrolist.shared.generated.resources.automix_status_key_clash
import com.metrolist.shared.generated.resources.automix_status_phrase_aligned
import com.metrolist.shared.generated.resources.automix_volume
import com.metrolist.shared.generated.resources.automix_volume_cut
import com.metrolist.shared.generated.resources.automix_volume_overlap
import com.metrolist.shared.generated.resources.automix_volume_scurve
import com.metrolist.shared.generated.resources.automix_volume_smooth
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.save
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playback.AutoMixBarOptions
import com.metrolist.shared.playback.AutoMixEffect
import com.metrolist.shared.playback.AutoMixEqMode
import com.metrolist.shared.playback.AutoMixPlan
import com.metrolist.shared.playback.AutoMixPreset
import com.metrolist.shared.playback.AutoMixTrackAnalysis
import com.metrolist.shared.playback.AutoMixTransitionConfig
import com.metrolist.shared.playback.AutoMixTransitionStore
import com.metrolist.shared.playback.AutoMixVolumeCurve
import com.metrolist.shared.playback.evaluateAutoMixFrame
import com.metrolist.shared.playback.evaluateVolumeCurve
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.ModalBottomSheet
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val DeckBg = Color(0xFF121212)
private val DeckSurface = Color(0xFF1E1E1E)
private val DeckMixZoneBg = Color(0xFF272727)
private val MixAccentGreen = Color(0xFF1ED760)
private val MixVolumeBlue = Color(0xFF4DA6FF)
private val MixEqYellow = Color(0xFFF2C94C)
private val MixEffectPurple = Color(0xFFC084FC)
private val WaveTrebleBlue = Color(0xFF2D6BFF)
private val WaveBassAmber = Color(0xFFE08A2E)
private val WaveCoreCream = Color(0xFFFFF2DB)

private enum class AutoMixPickerSection {
    BARS,
    VOLUME,
    EQ,
    EFFECTS,
}

@Composable
fun AutoMixTransitionSheet(
    outgoingSong: SongItem,
    incomingSong: SongItem?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {},
    livePreviewProgress: Float? = null,
    livePreviewProgressFlow: StateFlow<Float?>? = null,
    isPreviewLoading: Boolean = false,
    onStartAudioPreview: ((AutoMixTransitionConfig) -> Unit)? = null,
    onStopAudioPreview: (() -> Unit)? = null,
) {
    val effectiveIncoming =
        incomingSong ?: remember(outgoingSong.id) {
            SongItem(
                id = "${outgoingSong.id}_next_preview",
                title = "",
                thumbnail = outgoingSong.thumbnail,
                artists = emptyList(),
                album = null,
                duration = outgoingSong.duration ?: 180L,
            )
        }

    val initialConfig =
        remember(outgoingSong.id, incomingSong?.id) {
            if (incomingSong != null) {
                AutoMixTransitionStore.resolveConfig(outgoingSong, incomingSong)
            } else {
                AutoMixTransitionStore.defaultConfig()
            }
        }

    var config by remember(outgoingSong.id, incomingSong?.id) { mutableStateOf(initialConfig) }
    var activePicker by remember { mutableStateOf<AutoMixPickerSection?>(null) }
    var isSimulatedPreviewing by remember { mutableStateOf(false) }
    var simulatedPreviewProgress by remember { mutableFloatStateOf(0.50f) }
    var showNoNextTrackHint by remember { mutableStateOf(false) }

    val hasAudioPreview = onStartAudioPreview != null && incomingSong != null
    val livePreviewActiveFlow =
        remember(livePreviewProgressFlow) {
            livePreviewProgressFlow?.map { it != null }?.distinctUntilChanged()
        }
    val liveFlowActive by
        livePreviewActiveFlow?.collectAsState(initial = livePreviewProgressFlow?.value != null)
            ?: remember { mutableStateOf(false) }
    val isPreviewing =
        if (hasAudioPreview) {
            if (livePreviewProgressFlow != null) liveFlowActive else livePreviewProgress != null
        } else {
            isSimulatedPreviewing
        }
    val fallbackPreviewProgress = if (hasAudioPreview) (livePreviewProgress ?: 0.50f) else simulatedPreviewProgress

    DisposableEffect(Unit) {
        onDispose {
            onStopAudioPreview?.invoke()
        }
    }

    val plan =
        remember(outgoingSong.id, effectiveIncoming.id, config) {
            AutoMixTransitionStore.planTransition(
                outgoing = outgoingSong,
                incoming = effectiveIncoming,
                outgoingDurationMs = (outgoingSong.duration ?: 180L) * 1_000L,
                incomingDurationMs = (effectiveIncoming.duration ?: 180L) * 1_000L,
                overrideConfig = config,
            )
        }

    LaunchedEffect(isSimulatedPreviewing, plan.fadeDurationMs) {
        if (!isSimulatedPreviewing) return@LaunchedEffect
        val leadInMs = 1_500L
        val leadOutMs = 1_500L
        val mixMs = plan.fadeDurationMs.coerceIn(2_500L, 12_000L)
        val totalMs = leadInMs + mixMs + leadOutMs
        val stepMs = 16L
        val steps = (totalMs / stepMs).coerceAtLeast(30L)
        simulatedPreviewProgress = 0f
        for (i in 1..steps) {
            delay(stepMs)
            val elapsedMs = i * stepMs
            simulatedPreviewProgress =
                when {
                    elapsedMs < leadInMs -> (elapsedMs.toFloat() / leadInMs.toFloat()) * 0.14f
                    elapsedMs < leadInMs + mixMs ->
                        0.14f + ((elapsedMs - leadInMs).toFloat() / mixMs.toFloat()) * (0.86f - 0.14f)
                    else ->
                        0.86f + ((elapsedMs - leadInMs - mixMs).toFloat() / leadOutMs.toFloat()).coerceIn(0f, 1f) * 0.14f
                }
        }
        isSimulatedPreviewing = false
    }

    ModalBottomSheet(
        onDismissRequest = {
            onStopAudioPreview?.invoke()
            onDismiss()
        },
        containerColor = DeckBg,
        contentColor = Color.White,
        sheetMaxWidth = 560.dp,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar: Cancel | Edit transition + AutoMix pill | Save
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.cancel),
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onStopAudioPreview?.invoke()
                                onDismiss()
                            }.padding(horizontal = 8.dp, vertical = 6.dp),
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(Res.string.automix_edit_transition),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MixAccentGreen)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.automix_badge),
                            color = Color.Black,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(MixAccentGreen)
                            .clickable {
                                Settings.shared.autoMixEnabled = true
                                if (incomingSong != null) {
                                    if (config.preset == AutoMixPreset.AUTO && !config.isCustomized) {
                                        AutoMixTransitionStore.clearOverride(outgoingSong.id, incomingSong.id)
                                    } else {
                                        AutoMixTransitionStore.saveOverride(outgoingSong.id, incomingSong.id, config)
                                    }
                                }
                                AutoMixTransitionStore.saveDefaultConfig(config)
                                onStopAudioPreview?.invoke()
                                onSaved()
                                onDismiss()
                            }.padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.save),
                        color = Color.Black,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Outgoing song row
            AutoMixTrackRow(
                song = outgoingSong,
                fallbackTitle = outgoingSong.title,
                analysis = plan.outgoingAnalysis,
            )

            // amandev11/music_ios Beat-Match / Phrase / Harmonic status chips
            AutoMixPlanStatusStrip(plan = plan)

            // Dual-track Spotify-style multi-band waveform & interactive mix zone
            AutoMixWaveformDeck(
                plan = plan,
                previewProgress = fallbackPreviewProgress,
                livePreviewProgressFlow = livePreviewProgressFlow.takeIf { hasAudioPreview },
                isPreviewing = isPreviewing,
                isPreviewLoading = isPreviewLoading,
                onTogglePreview = {
                    if (onStartAudioPreview != null) {
                        if (incomingSong == null) {
                            showNoNextTrackHint = true
                        } else {
                            showNoNextTrackHint = false
                            if (isPreviewing || isPreviewLoading) {
                                onStopAudioPreview?.invoke()
                            } else {
                                onStartAudioPreview(config)
                            }
                        }
                    } else {
                        isSimulatedPreviewing = !isSimulatedPreviewing
                    }
                },
                onShiftOutgoingMs = { deltaMs ->
                    config =
                        config.copy(
                            outgoingCueOffsetMs = (config.outgoingCueOffsetMs + deltaMs).coerceIn(-12_000L, 8_000L),
                            isCustomized = true,
                        )
                },
                onShiftIncomingMs = { deltaMs ->
                    config =
                        config.copy(
                            incomingCueOffsetMs = (config.incomingCueOffsetMs + deltaMs).coerceIn(-8_000L, 12_000L),
                            isCustomized = true,
                        )
                },
                onOpenBarsPicker = {
                    activePicker = if (activePicker == AutoMixPickerSection.BARS) null else AutoMixPickerSection.BARS
                },
            )

            val previewStatusText =
                when {
                    isPreviewLoading -> stringResource(Res.string.automix_preview_loading)
                    showNoNextTrackHint -> stringResource(Res.string.automix_preview_no_next)
                    else -> stringResource(Res.string.automix_drag_hint)
                }
            Text(
                text = previewStatusText,
                color = if (isPreviewLoading || showNoNextTrackHint) MixAccentGreen else Color.White.copy(alpha = 0.52f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )

            // Incoming song row
            AutoMixTrackRow(
                song = effectiveIncoming,
                fallbackTitle = stringResource(Res.string.automix_next_track_placeholder),
                analysis = plan.incomingAnalysis,
            )

            // 3-Column controls card (Volume | EQ | Effects)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DeckSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    AutoMixControlColumn(
                        label = stringResource(Res.string.automix_volume),
                        labelColor = MixVolumeBlue,
                        value = volumeCurveLabel(plan.config.volumeCurve),
                        selected = activePicker == AutoMixPickerSection.VOLUME,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            activePicker =
                                if (activePicker == AutoMixPickerSection.VOLUME) null else AutoMixPickerSection.VOLUME
                        },
                    )
                    AutoMixControlColumn(
                        label = stringResource(Res.string.automix_eq),
                        labelColor = MixEqYellow,
                        value = eqModeLabel(plan.config.eqMode),
                        selected = activePicker == AutoMixPickerSection.EQ,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            activePicker =
                                if (activePicker == AutoMixPickerSection.EQ) null else AutoMixPickerSection.EQ
                        },
                    )
                    AutoMixControlColumn(
                        label = stringResource(Res.string.automix_effects),
                        labelColor = MixEffectPurple,
                        value = effectLabel(plan.config.effect),
                        selected = activePicker == AutoMixPickerSection.EFFECTS,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            activePicker =
                                if (activePicker == AutoMixPickerSection.EFFECTS) null else AutoMixPickerSection.EFFECTS
                        },
                    )
                }
            }

            // Expandable inline option picker (styled like Spotify's EQ selector sheet)
            AnimatedVisibility(visible = activePicker != null) {
                activePicker?.let { section ->
                    AutoMixOptionPickerCard(
                        section = section,
                        currentConfig = plan.config,
                        onSelectBars = { bars ->
                            config = config.copy(bars = bars, isCustomized = true)
                            activePicker = null
                        },
                        onSelectVolume = { curve ->
                            config = config.copy(volumeCurve = curve, isCustomized = true)
                            activePicker = null
                        },
                        onSelectEq = { eq ->
                            config = config.copy(eqMode = eq, isCustomized = true)
                            activePicker = null
                        },
                        onSelectEffect = { effect ->
                            config = config.copy(effect = effect, isCustomized = true)
                            activePicker = null
                        },
                    )
                }
            }

            // Bottom preset strip: Auto | Fade | Rise | Blend | Cut
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AutoMixPreset.entries.forEach { preset ->
                    val selected = config.preset == preset
                    val container = if (selected) Color.White else DeckSurface
                    val contentColor = if (selected) Color.Black else Color.White
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = container,
                        modifier =
                            Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    config = config.withPreset(preset)
                                    activePicker = null
                                },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (preset == AutoMixPreset.AUTO) {
                                Icon(
                                    imageVector = MetrolistIcons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = presetLabel(preset),
                                color = contentColor,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AutoMixPlanStatusStrip(plan: AutoMixPlan) {
    val speedPercent = ((plan.incomingStartSpeed - 1f) * 100f).roundToInt()
    val speedTag =
        if (plan.beatMatched && speedPercent != 0) {
            val sign = if (speedPercent > 0) "+" else ""
            " ($sign$speedPercent%)"
        } else {
            ""
        }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (plan.beatMatched) {
            AutoMixStatusPill(
                text = stringResource(Res.string.automix_status_beat_matched) + speedTag,
                color = MixAccentGreen,
            )
        }
        if (plan.phraseAligned) {
            AutoMixStatusPill(
                text = stringResource(Res.string.automix_status_phrase_aligned),
                color = MixVolumeBlue,
            )
        }
        AutoMixStatusPill(
            text =
                stringResource(
                    if (plan.harmonicCompatible) Res.string.automix_status_harmonic else Res.string.automix_status_key_clash,
                ),
            color = if (plan.harmonicCompatible) MixEqYellow else MixEffectPurple,
        )
        AutoMixStatusPill(
            text = "${(plan.fadeDurationMs / 100L) / 10.0}s",
            color = Color.White.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun AutoMixStatusPill(
    text: String,
    color: Color,
) {
    Box(
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(color.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun AutoMixTrackRow(
    song: SongItem,
    fallbackTitle: String,
    analysis: AutoMixTrackAnalysis,
) {
    val displayTitle = song.title.ifBlank { fallbackTitle }
    val artistText = song.artists.joinToString(", ") { it.name }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            url = song.thumbnail,
            contentDescription = displayTitle,
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.size(44.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayTitle,
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artistText.isNotBlank()) {
                Text(
                    text = artistText,
                    color = Color.White.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = stringResource(Res.string.automix_bpm, analysis.bpm.roundToInt()),
                color = Color.White.copy(alpha = 0.82f),
                style = MaterialTheme.typography.labelMedium,
            )
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(camelotBadgeColor(analysis.camelotKey))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = analysis.camelotKey,
                        color = Color.Black,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = formatMmSs(analysis.durationMs),
                    color = Color.White.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun AutoMixPlayheadOverlay(
    livePreviewProgressFlow: StateFlow<Float?>?,
    fallbackProgress: Float,
    isPreviewing: Boolean,
    modifier: Modifier = Modifier,
) {
    val liveValueState = livePreviewProgressFlow?.collectAsState()
    val rawProgress = (liveValueState?.value ?: fallbackProgress).coerceIn(0f, 1f)
    val restingPlayhead by animateFloatAsState(
        targetValue = if (isPreviewing) rawProgress else 0.50f,
        animationSpec = tween(durationMillis = 160, easing = LinearEasing),
        label = "autoMixPlayhead",
    )
    // During live audio preview, drive the green playhead directly from the real audio clock (zero tween lag).
    val activePlayhead = if (isPreviewing) rawProgress else restingPlayhead
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val edge = 2.dp.toPx()
        val playheadX = (w * activePlayhead).coerceIn(edge, (w - edge).coerceAtLeast(edge))
        drawLine(
            color = MixAccentGreen,
            start = Offset(playheadX, 4.dp.toPx()),
            end = Offset(playheadX, h - 4.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun AutoMixWaveformDeck(
    plan: AutoMixPlan,
    previewProgress: Float,
    livePreviewProgressFlow: StateFlow<Float?>?,
    isPreviewing: Boolean,
    isPreviewLoading: Boolean,
    onTogglePreview: () -> Unit,
    onShiftOutgoingMs: (Long) -> Unit,
    onShiftIncomingMs: (Long) -> Unit,
    onOpenBarsPicker: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(250.dp),
    ) {
        // Static multi-band waveforms & automation curves: only redraw when the mix plan changes,
        // never on live preview playhead ticks.
        Canvas(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(bottom = 16.dp)
                    .pointerInput(plan.outgoingAnalysis.songId, plan.incomingAnalysis.songId) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaMs = (-dragAmount * 35f).roundToLong()
                            if (change.position.y < size.height * 0.5f) {
                                onShiftOutgoingMs(deltaMs)
                            } else {
                                onShiftIncomingMs(deltaMs)
                            }
                        }
                    },
        ) {
            val w = size.width
            val h = size.height
            val zoneLeft = w * 0.14f
            val zoneRight = w * 0.86f
            val zoneWidth = zoneRight - zoneLeft

            // Highlighted active mix zone backdrop card
            drawRoundRect(
                color = DeckMixZoneBg,
                topLeft = Offset(zoneLeft, 0f),
                size = Size(zoneWidth, h),
                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
            )

            // Draw outgoing multi-band Spotify-style waveform (top half)
            val topCenterY = h * 0.27f
            val laneHalfHeight = h * 0.19f
            drawMultiBandWaveform(
                analysis = plan.outgoingAnalysis,
                centerY = topCenterY,
                halfHeight = laneHalfHeight,
                zoneLeft = zoneLeft,
                zoneRight = zoneRight,
                cueOffsetMs = plan.config.outgoingCueOffsetMs,
                alignToEnd = true,
            )

            // Draw incoming multi-band Spotify-style waveform (bottom half)
            val bottomCenterY = h * 0.73f
            drawMultiBandWaveform(
                analysis = plan.incomingAnalysis,
                centerY = bottomCenterY,
                halfHeight = laneHalfHeight,
                zoneLeft = zoneLeft,
                zoneRight = zoneRight,
                cueOffsetMs = plan.config.incomingCueOffsetMs,
                alignToEnd = false,
            )

            // Draw live automation curves inside the mix zone
            drawTransitionCurves(
                config = plan.config,
                zoneLeft = zoneLeft,
                zoneRight = zoneRight,
                topLaneTop = topCenterY - laneHalfHeight,
                topLaneBottom = topCenterY + laneHalfHeight,
                bottomLaneTop = bottomCenterY - laneHalfHeight,
                bottomLaneBottom = bottomCenterY + laneHalfHeight,
            )
        }

        // Isolated playhead overlay: redraws only the single green vertical line during audio preview.
        AutoMixPlayheadOverlay(
            livePreviewProgressFlow = livePreviewProgressFlow,
            fallbackProgress = previewProgress,
            isPreviewing = isPreviewing,
            modifier = Modifier.fillMaxSize().padding(bottom = 16.dp),
        )

        // Center preview play/pause pill (matching Spotify's floating black pill between waveforms)
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.88f),
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 16.dp)
                    .width(46.dp)
                    .height(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePreview),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isPreviewLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Icon(
                        imageVector = if (isPreviewing) MetrolistIcons.Filled.Pause else MetrolistIcons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Bars pill anchored at bottom center of mix zone ("4 bars v")
        Surface(
            shape = CircleShape,
            color = Color(0xFF343434),
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenBarsPicker),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(Res.string.automix_n_bars, plan.config.bars),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    imageVector = MetrolistIcons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun DrawScope.drawMultiBandWaveform(
    analysis: AutoMixTrackAnalysis,
    centerY: Float,
    halfHeight: Float,
    zoneLeft: Float,
    zoneRight: Float,
    cueOffsetMs: Long,
    alignToEnd: Boolean,
) {
    val barCount = 84
    val spacing = size.width / barCount
    val strokeW = (spacing * 0.62f).coerceAtLeast(1.5f)
    val bins = analysis.waveform.size.coerceAtLeast(1)
    val shiftBins = ((cueOffsetMs / 1000f) * 1.4f).roundToInt()

    for (i in 0 until barCount) {
        val x = i * spacing + spacing * 0.5f
        val inZone = x in zoneLeft..zoneRight
        val alpha = if (inZone) 1f else 0.28f

        val rawIndex =
            if (alignToEnd) {
                (bins - barCount + i + shiftBins).coerceIn(0, bins - 1)
            } else {
                (i + shiftBins).coerceIn(0, bins - 1)
            }

        val fullAmp = analysis.waveform[rawIndex]
        val bassAmp = analysis.bassEnvelope[rawIndex]
        val highAmp = analysis.highEnvelope[rawIndex]

        val trebleH = (maxOf(fullAmp, highAmp) * halfHeight).coerceAtLeast(2.dp.toPx())
        val bassH = (bassAmp * halfHeight * 0.78f).coerceAtLeast(1.5.dp.toPx())
        val coreH = (fullAmp * halfHeight * 0.24f).coerceAtLeast(1.dp.toPx())

        // Outer electric-blue treble spikes
        drawLine(
            color = WaveTrebleBlue.copy(alpha = alpha * 0.92f),
            start = Offset(x, centerY - trebleH),
            end = Offset(x, centerY + trebleH),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
        // Warm amber-orange bass body
        drawLine(
            color = WaveBassAmber.copy(alpha = alpha),
            start = Offset(x, centerY - bassH),
            end = Offset(x, centerY + bassH),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
        // Crisp center transient spine
        drawLine(
            color = WaveCoreCream.copy(alpha = alpha * 0.95f),
            start = Offset(x, centerY - coreH),
            end = Offset(x, centerY + coreH),
            strokeWidth = strokeW * 0.85f,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawTransitionCurves(
    config: AutoMixTransitionConfig,
    zoneLeft: Float,
    zoneRight: Float,
    topLaneTop: Float,
    topLaneBottom: Float,
    bottomLaneTop: Float,
    bottomLaneBottom: Float,
) {
    val zoneWidth = zoneRight - zoneLeft
    val steps = 40
    val curveStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)

    // 1. Volume curves (Cyan/Blue)
    val outVolPath = Path()
    val inVolPath = Path()
    for (s in 0..steps) {
        val t = s.toFloat() / steps.toFloat()
        val x = zoneLeft + zoneWidth * t
        val (outG, inG) = evaluateVolumeCurve(t, config.volumeCurve)
        val outY = topLaneBottom - (topLaneBottom - topLaneTop) * outG
        val inY = bottomLaneBottom - (bottomLaneBottom - bottomLaneTop) * inG
        if (s == 0) {
            outVolPath.moveTo(x, outY)
            inVolPath.moveTo(x, inY)
        } else {
            outVolPath.lineTo(x, outY)
            inVolPath.lineTo(x, inY)
        }
    }
    drawPath(outVolPath, color = MixVolumeBlue, style = curveStroke)
    drawPath(inVolPath, color = MixVolumeBlue, style = curveStroke)

    // 2. EQ Bass-Swap curves (Yellow + circular node markers)
    if (config.eqMode != AutoMixEqMode.NONE) {
        val outEqPath = Path()
        val inEqPath = Path()
        for (s in 0..steps) {
            val t = s.toFloat() / steps.toFloat()
            val x = zoneLeft + zoneWidth * t
            val frame = evaluateAutoMixFrame(t, config)
            val outNorm = ((frame.outgoingDsp.bassGainDb + 16f) / 16f).coerceIn(0f, 1f)
            val inNorm = ((frame.incomingDsp.bassGainDb + 16f) / 16f).coerceIn(0f, 1f)
            val outY = topLaneBottom - (topLaneBottom - topLaneTop) * (0.15f + 0.72f * outNorm)
            val inY = bottomLaneBottom - (bottomLaneBottom - bottomLaneTop) * (0.15f + 0.72f * inNorm)
            if (s == 0) {
                outEqPath.moveTo(x, outY)
                inEqPath.moveTo(x, inY)
            } else {
                outEqPath.lineTo(x, outY)
                inEqPath.lineTo(x, inY)
            }
        }
        drawPath(outEqPath, color = MixEqYellow, style = curveStroke)
        drawPath(inEqPath, color = MixEqYellow, style = curveStroke)

        val swapCenterT =
            when (config.eqMode) {
                AutoMixEqMode.START_BASS_SWAP -> 0.26f
                AutoMixEqMode.CENTER_BASS_SWAP -> 0.52f
                AutoMixEqMode.END_BASS_SWAP -> 0.76f
                AutoMixEqMode.NONE -> 0.5f
            }
        val swapX = zoneLeft + zoneWidth * swapCenterT
        val nodeRadius = 4.dp.toPx()
        drawCircle(color = DeckBg, radius = nodeRadius + 1.5.dp.toPx(), center = Offset(swapX, (topLaneTop + topLaneBottom) * 0.5f))
        drawCircle(color = MixEqYellow, radius = nodeRadius, center = Offset(swapX, (topLaneTop + topLaneBottom) * 0.5f))
        drawCircle(color = DeckBg, radius = nodeRadius + 1.5.dp.toPx(), center = Offset(swapX, (bottomLaneTop + bottomLaneBottom) * 0.5f))
        drawCircle(color = MixEqYellow, radius = nodeRadius, center = Offset(swapX, (bottomLaneTop + bottomLaneBottom) * 0.5f))
    }

    // 3. Filter Effects curve (Lavender/Purple)
    if (config.effect != AutoMixEffect.NONE) {
        val effectPath = Path()
        for (s in 0..steps) {
            val t = s.toFloat() / steps.toFloat()
            val x = zoneLeft + zoneWidth * t
            val norm =
                when (config.effect) {
                    AutoMixEffect.LOW_PASS_FILTER -> 1f - t * 0.85f
                    AutoMixEffect.HIGH_PASS_FILTER -> 0.15f + t * 0.85f
                    AutoMixEffect.FILTER_SWEEP -> if (t < 0.5f) 1f - t * 1.4f else (t - 0.5f) * 1.4f + 0.3f
                    AutoMixEffect.NONE -> 0.5f
                }
            val y = topLaneBottom - (topLaneBottom - topLaneTop) * norm.coerceIn(0.08f, 0.92f)
            if (s == 0) effectPath.moveTo(x, y) else effectPath.lineTo(x, y)
        }
        drawPath(effectPath, color = MixEffectPurple.copy(alpha = 0.88f), style = curveStroke)
    }
}

@Composable
private fun AutoMixControlColumn(
    label: String,
    labelColor: Color,
    value: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = labelColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = value,
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                imageVector = MetrolistIcons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun AutoMixOptionPickerCard(
    section: AutoMixPickerSection,
    currentConfig: AutoMixTransitionConfig,
    onSelectBars: (Int) -> Unit,
    onSelectVolume: (AutoMixVolumeCurve) -> Unit,
    onSelectEq: (AutoMixEqMode) -> Unit,
    onSelectEffect: (AutoMixEffect) -> Unit,
) {
    val (accent, title) =
        when (section) {
            AutoMixPickerSection.BARS -> MixAccentGreen to stringResource(Res.string.automix_bars)
            AutoMixPickerSection.VOLUME -> MixVolumeBlue to stringResource(Res.string.automix_volume)
            AutoMixPickerSection.EQ -> MixEqYellow to stringResource(Res.string.automix_eq)
            AutoMixPickerSection.EFFECTS -> MixEffectPurple to stringResource(Res.string.automix_effects)
        }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = DeckSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(3.dp)
                            .height(16.dp)
                            .clip(CircleShape)
                            .background(accent),
                )
                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            when (section) {
                AutoMixPickerSection.BARS -> {
                    AutoMixBarOptions.forEach { bars ->
                        AutoMixPickerRow(
                            label = stringResource(Res.string.automix_n_bars, bars),
                            selected = currentConfig.bars == bars,
                            onClick = { onSelectBars(bars) },
                        )
                    }
                }

                AutoMixPickerSection.VOLUME -> {
                    AutoMixVolumeCurve.entries.forEach { curve ->
                        AutoMixPickerRow(
                            label = volumeCurveLabel(curve),
                            selected = currentConfig.volumeCurve == curve,
                            onClick = { onSelectVolume(curve) },
                        )
                    }
                }

                AutoMixPickerSection.EQ -> {
                    AutoMixEqMode.entries.forEach { eq ->
                        AutoMixPickerRow(
                            label = eqModeLabel(eq),
                            selected = currentConfig.eqMode == eq,
                            onClick = { onSelectEq(eq) },
                        )
                    }
                }

                AutoMixPickerSection.EFFECTS -> {
                    AutoMixEffect.entries.forEach { effect ->
                        AutoMixPickerRow(
                            label = effectLabel(effect),
                            selected = currentConfig.effect == effect,
                            onClick = { onSelectEffect(effect) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoMixPickerRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (selected) {
            Icon(
                imageVector = MetrolistIcons.Filled.Check,
                contentDescription = null,
                tint = MixAccentGreen,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun presetLabel(preset: AutoMixPreset): String =
    stringResource(
        when (preset) {
            AutoMixPreset.AUTO -> Res.string.automix_preset_auto
            AutoMixPreset.FADE -> Res.string.automix_preset_fade
            AutoMixPreset.RISE -> Res.string.automix_preset_rise
            AutoMixPreset.BLEND -> Res.string.automix_preset_blend
            AutoMixPreset.CUT -> Res.string.automix_preset_cut
        },
    )

@Composable
private fun volumeCurveLabel(curve: AutoMixVolumeCurve): String =
    stringResource(
        when (curve) {
            AutoMixVolumeCurve.OVERLAP -> Res.string.automix_volume_overlap
            AutoMixVolumeCurve.SMOOTH_CROSSFADE -> Res.string.automix_volume_smooth
            AutoMixVolumeCurve.S_CURVE -> Res.string.automix_volume_scurve
            AutoMixVolumeCurve.QUICK_CUT -> Res.string.automix_volume_cut
        },
    )

@Composable
private fun eqModeLabel(mode: AutoMixEqMode): String =
    stringResource(
        when (mode) {
            AutoMixEqMode.NONE -> Res.string.automix_eq_none
            AutoMixEqMode.START_BASS_SWAP -> Res.string.automix_eq_start_bass_swap
            AutoMixEqMode.CENTER_BASS_SWAP -> Res.string.automix_eq_center_bass_swap
            AutoMixEqMode.END_BASS_SWAP -> Res.string.automix_eq_end_bass_swap
        },
    )

@Composable
private fun effectLabel(effect: AutoMixEffect): String =
    stringResource(
        when (effect) {
            AutoMixEffect.NONE -> Res.string.automix_effect_none
            AutoMixEffect.LOW_PASS_FILTER -> Res.string.automix_effect_low_pass
            AutoMixEffect.HIGH_PASS_FILTER -> Res.string.automix_effect_high_pass
            AutoMixEffect.FILTER_SWEEP -> Res.string.automix_effect_filter_sweep
        },
    )

private fun camelotBadgeColor(key: String): Color =
    when (key.dropLast(1).toIntOrNull() ?: 1) {
        1, 2 -> Color(0xFF4ADE80)
        3, 4 -> Color(0xFFA3E635)
        5, 6 -> Color(0xFFF472B6)
        7, 8 -> Color(0xFF38BDF8)
        9, 10 -> Color(0xFFFBBF24)
        else -> Color(0xFFC084FC)
    }

private fun formatMmSs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val secStr = if (seconds < 10L) "0$seconds" else "$seconds"
    return "$minutes:$secStr"
}
