package com.metrolist.shared.playback

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToLong

enum class AutoMixPreset {
    AUTO,
    FADE,
    RISE,
    BLEND,
    CUT,
    ;

    companion object {
        fun fromKey(value: String?): AutoMixPreset =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: AUTO
    }
}

enum class AutoMixVolumeCurve {
    OVERLAP,
    SMOOTH_CROSSFADE,
    S_CURVE,
    QUICK_CUT,
    ;

    companion object {
        fun fromKey(value: String?): AutoMixVolumeCurve =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SMOOTH_CROSSFADE
    }
}

enum class AutoMixEqMode {
    NONE,
    START_BASS_SWAP,
    CENTER_BASS_SWAP,
    END_BASS_SWAP,
    ;

    companion object {
        fun fromKey(value: String?): AutoMixEqMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CENTER_BASS_SWAP
    }
}

enum class AutoMixEffect {
    NONE,
    LOW_PASS_FILTER,
    HIGH_PASS_FILTER,
    FILTER_SWEEP,
    ;

    companion object {
        fun fromKey(value: String?): AutoMixEffect =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: NONE
    }
}

val AutoMixBarOptions = listOf(2, 4, 8, 16)

@Serializable
data class AutoMixTransitionConfig(
    val preset: AutoMixPreset = AutoMixPreset.AUTO,
    val bars: Int = 4,
    val volumeCurve: AutoMixVolumeCurve = AutoMixVolumeCurve.SMOOTH_CROSSFADE,
    val eqMode: AutoMixEqMode = AutoMixEqMode.CENTER_BASS_SWAP,
    val effect: AutoMixEffect = AutoMixEffect.NONE,
    val outgoingCueOffsetMs: Long = 0L,
    val incomingCueOffsetMs: Long = 0L,
    val isCustomized: Boolean = false,
) {
    fun withPreset(newPreset: AutoMixPreset): AutoMixTransitionConfig =
        when (newPreset) {
            AutoMixPreset.AUTO -> {
                AutoMixTransitionConfig(
                    preset = AutoMixPreset.AUTO,
                    bars = 4,
                    volumeCurve = AutoMixVolumeCurve.SMOOTH_CROSSFADE,
                    eqMode = AutoMixEqMode.CENTER_BASS_SWAP,
                    effect = AutoMixEffect.FILTER_SWEEP,
                    isCustomized = false,
                )
            }

            AutoMixPreset.FADE -> {
                copy(
                    preset = AutoMixPreset.FADE,
                    bars = 4,
                    volumeCurve = AutoMixVolumeCurve.SMOOTH_CROSSFADE,
                    eqMode = AutoMixEqMode.NONE,
                    effect = AutoMixEffect.NONE,
                    isCustomized = true,
                )
            }

            AutoMixPreset.RISE -> {
                copy(
                    preset = AutoMixPreset.RISE,
                    bars = 4,
                    volumeCurve = AutoMixVolumeCurve.S_CURVE,
                    eqMode = AutoMixEqMode.START_BASS_SWAP,
                    effect = AutoMixEffect.HIGH_PASS_FILTER,
                    isCustomized = true,
                )
            }

            AutoMixPreset.BLEND -> {
                copy(
                    preset = AutoMixPreset.BLEND,
                    bars = 8,
                    volumeCurve = AutoMixVolumeCurve.OVERLAP,
                    eqMode = AutoMixEqMode.CENTER_BASS_SWAP,
                    effect = AutoMixEffect.LOW_PASS_FILTER,
                    isCustomized = true,
                )
            }

            AutoMixPreset.CUT -> {
                copy(
                    preset = AutoMixPreset.CUT,
                    bars = 2,
                    volumeCurve = AutoMixVolumeCurve.QUICK_CUT,
                    eqMode = AutoMixEqMode.END_BASS_SWAP,
                    effect = AutoMixEffect.FILTER_SWEEP,
                    isCustomized = true,
                )
            }
        }
}

/**
 * Per-track musical analysis aligned with amandev11/music_ios (`TrackProfile` in `dsp.dart`),
 * extended with multi-band waveform envelopes for the dual-waveform transition editor.
 */
data class AutoMixTrackAnalysis(
    val songId: String,
    val bpm: Float,
    val confidence: Float,
    val firstDownbeatMs: Double,
    val camelotKey: String,
    val durationMs: Long,
    val introMs: Long,
    val outroMs: Long,
    val loudness: Float,
    val waveform: FloatArray,
    val bassEnvelope: FloatArray,
    val highEnvelope: FloatArray,
    val isRealAudioDecoded: Boolean,
) {
    val beatMs: Double get() = if (bpm > 0f) 60_000.0 / bpm else 500.0
    val barMs: Double get() = beatMs * 4.0
    val tempoReliable: Boolean get() = bpm > 0f && confidence >= 0.25f

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AutoMixTrackAnalysis) return false
        return songId == other.songId &&
            bpm == other.bpm &&
            confidence == other.confidence &&
            firstDownbeatMs == other.firstDownbeatMs &&
            camelotKey == other.camelotKey &&
            durationMs == other.durationMs &&
            introMs == other.introMs &&
            outroMs == other.outroMs &&
            loudness == other.loudness &&
            isRealAudioDecoded == other.isRealAudioDecoded
    }

    override fun hashCode(): Int {
        var result = songId.hashCode()
        result = 31 * result + bpm.hashCode()
        result = 31 * result + camelotKey.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + isRealAudioDecoded.hashCode()
        return result
    }
}

/**
 * Real-time per-deck DJ DSP state consumed by audio processing taps.
 * Supports simultaneous low-shelf bass swap, high-pass sweep (amandev11/music_ios `hp`),
 * and low-pass sweep (`lp`).
 */
data class AutoMixDeckDspState(
    val active: Boolean = false,
    val bassGainDb: Float = 0f,
    val highPassCutoffHz: Float = 20f,
    val lowPassCutoffHz: Float = 18_000f,
) {
    companion object {
        val BYPASS = AutoMixDeckDspState(active = false)
    }
}

data class AutoMixFrame(
    val outgoingGain: Float,
    val incomingGain: Float,
    val outgoingRateMultiplier: Float,
    val incomingRateMultiplier: Float,
    val outgoingDsp: AutoMixDeckDspState,
    val incomingDsp: AutoMixDeckDspState,
)

// Where the AutoMix hand-over runs inside the outgoing track's own timeline, in milliseconds.
// The player publishes it as soon as a plan exists so the progress bar can mark the mix zone
// before the fade actually starts.
data class AutoMixWindow(
    val startMs: Long,
    val endMs: Long,
)

/**
 * Planned beat-matched transition modeled directly after amandev11/music_ios `MixPlan`.
 */
data class AutoMixPlan(
    val outgoingAnalysis: AutoMixTrackAnalysis,
    val incomingAnalysis: AutoMixTrackAnalysis,
    val config: AutoMixTransitionConfig,
    val outgoingStartMs: Long,
    val incomingStartMs: Long,
    val fadeDurationMs: Long,
    val incomingStartSpeed: Float,
    val incomingLoudnessTrim: Float,
    val beatMatched: Boolean,
    val phraseAligned: Boolean,
    val harmonicCompatible: Boolean,
)

@Serializable
private data class AutoMixOverrideEntry(
    val pairKey: String,
    val config: AutoMixTransitionConfig,
)

object AutoMixTransitionStore {
    private val lock = SynchronizedObject()
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private val analysisCache = mutableMapOf<String, AutoMixTrackAnalysis>()
    private var cachedOverridesRaw: String? = null
    private var cachedOverridesMap: Map<String, AutoMixTransitionConfig> = emptyMap()

    fun pairKey(outgoingId: String, incomingId: String): String = "$outgoingId->$incomingId"

    fun defaultConfig(): AutoMixTransitionConfig {
        val s = Settings.shared
        return AutoMixTransitionConfig(
            preset = AutoMixPreset.fromKey(s.autoMixPreset),
            bars = s.autoMixBars.coerceIn(2, 16),
            volumeCurve = AutoMixVolumeCurve.fromKey(s.autoMixVolumeCurve),
            eqMode = AutoMixEqMode.fromKey(s.autoMixEqMode),
            effect = AutoMixEffect.fromKey(s.autoMixEffect),
            isCustomized = false,
        )
    }

    fun saveDefaultConfig(config: AutoMixTransitionConfig) {
        val s = Settings.shared
        s.autoMixPreset = config.preset.name
        s.autoMixBars = config.bars.coerceIn(2, 16)
        s.autoMixVolumeCurve = config.volumeCurve.name
        s.autoMixEqMode = config.eqMode.name
        s.autoMixEffect = config.effect.name
    }

    private fun loadOverrides(): Map<String, AutoMixTransitionConfig> =
        synchronized(lock) {
            val raw = Settings.shared.autoMixOverridesJson
            if (raw == cachedOverridesRaw) return@synchronized cachedOverridesMap
            cachedOverridesRaw = raw
            cachedOverridesMap =
                if (raw.isBlank()) {
                    emptyMap()
                } else {
                    runCatching {
                        json.decodeFromString<List<AutoMixOverrideEntry>>(raw).associate { it.pairKey to it.config }
                    }.getOrDefault(emptyMap())
                }
            cachedOverridesMap
        }

    fun getOverride(outgoingId: String, incomingId: String): AutoMixTransitionConfig? =
        loadOverrides()[pairKey(outgoingId, incomingId)]

    fun saveOverride(
        outgoingId: String,
        incomingId: String,
        config: AutoMixTransitionConfig,
    ) {
        val encoded =
            synchronized(lock) {
                val map = loadOverrides().toMutableMap()
                val key = pairKey(outgoingId, incomingId)
                map.remove(key)
                map[key] = config.copy(isCustomized = true)
                while (map.size > 128) {
                    val oldest = map.keys.firstOrNull() ?: break
                    map.remove(oldest)
                }
                val jsonOut = json.encodeToString(map.entries.map { AutoMixOverrideEntry(it.key, it.value) })
                cachedOverridesRaw = jsonOut
                cachedOverridesMap = map
                jsonOut
            }
        Settings.shared.autoMixOverridesJson = encoded
    }

    fun clearOverride(outgoingId: String, incomingId: String) {
        val encoded =
            synchronized(lock) {
                val map = loadOverrides().toMutableMap()
                if (map.remove(pairKey(outgoingId, incomingId)) == null) return@synchronized null
                val jsonOut = json.encodeToString(map.entries.map { AutoMixOverrideEntry(it.key, it.value) })
                cachedOverridesRaw = jsonOut
                cachedOverridesMap = map
                jsonOut
            }
        if (encoded != null) {
            Settings.shared.autoMixOverridesJson = encoded
        }
    }

    fun cacheAnalysis(analysis: AutoMixTrackAnalysis) {
        synchronized(lock) {
            if (analysisCache.size > 256) {
                val oldest = analysisCache.keys.firstOrNull()
                if (oldest != null) analysisCache.remove(oldest)
            }
            analysisCache[analysis.songId] = analysis
        }
    }

    fun getOrEstimateAnalysis(
        song: SongItem,
        durationMs: Long = (song.duration ?: 180L) * 1_000L,
    ): AutoMixTrackAnalysis {
        val safeDuration = durationMs.coerceAtLeast(15_000L)
        synchronized(lock) {
            val cached = analysisCache[song.id]
            if (cached != null && (cached.isRealAudioDecoded || abs(cached.durationMs - safeDuration) < 2_000L)) {
                return cached
            }
        }
        val estimated = estimateAutoMixTrackAnalysis(song, safeDuration)
        synchronized(lock) {
            val existing = analysisCache[song.id]
            if (existing != null && existing.isRealAudioDecoded) return existing
            if (analysisCache.size > 256) {
                val oldest = analysisCache.keys.firstOrNull()
                if (oldest != null) analysisCache.remove(oldest)
            }
            analysisCache[song.id] = estimated
            return estimated
        }
    }

    fun resolveConfig(outgoing: SongItem, incoming: SongItem): AutoMixTransitionConfig =
        getOverride(outgoing.id, incoming.id) ?: defaultConfig()

    /**
     * Plans a transition between [outgoing] and [incoming] using the amandev11/music_ios
     * MixPlanner algorithm:
     * - Camelot harmonic distance check (`keyDistance <= 1`)
     * - Octave tempo folding (`0.5x` / `2.0x`) & ±8% beat-match speed ratio (`bSpeed`)
     * - 4-bar phrase-aligned mix-out snap (`k % 4 <= 2`) & bar-line incoming cue (`bSeekMs`)
     * - Median loudness gain trim (`bTrim = clamp(a.loudness / b.loudness, 0.5, 1.0)`)
     */
    fun planTransition(
        outgoing: SongItem,
        incoming: SongItem,
        outgoingDurationMs: Long,
        incomingDurationMs: Long,
        overrideConfig: AutoMixTransitionConfig? = null,
    ): AutoMixPlan {
        val outDur = outgoingDurationMs.coerceAtLeast(15_000L)
        val inDur = incomingDurationMs.coerceAtLeast(15_000L)
        val outAnalysis = getOrEstimateAnalysis(outgoing, outDur)
        val inAnalysis = getOrEstimateAnalysis(incoming, inDur)
        val baseConfig = overrideConfig ?: resolveConfig(outgoing, incoming)

        val keyDist = camelotDistance(outAnalysis.camelotKey, inAnalysis.camelotKey)
        val harmonic = keyDist <= 1

        // Octave tempo folding (e.g. 70 BPM <-> 140 BPM) + ±8% beat-match window
        var foldedIncomingBpm = inAnalysis.bpm.toDouble()
        for (factor in doubleArrayOf(0.5, 2.0)) {
            if (abs(foldedIncomingBpm * factor - outAnalysis.bpm) < abs(foldedIncomingBpm - outAnalysis.bpm)) {
                foldedIncomingBpm = inAnalysis.bpm * factor
            }
        }
        val tempoRatio =
            if (foldedIncomingBpm > 0.0 && outAnalysis.bpm > 0f) {
                (outAnalysis.bpm / foldedIncomingBpm).toFloat()
            } else {
                1f
            }
        val canBeatMatch =
            outAnalysis.tempoReliable &&
                inAnalysis.tempoReliable &&
                abs(tempoRatio - 1f) <= 0.08f

        // Loudness trim matching amandev11/music_ios `_trim`
        val loudnessTrim =
            if (outAnalysis.loudness > 0.001f && inAnalysis.loudness > 0.001f) {
                (outAnalysis.loudness / inAnalysis.loudness).coerceIn(0.5f, 1.0f)
            } else {
                1f
            }

        // Resolve automatic preset parameters based on harmonic compatibility & tempo match
        val resolvedConfig =
            if (baseConfig.preset == AutoMixPreset.AUTO && !baseConfig.isCustomized) {
                when {
                    canBeatMatch && harmonic -> {
                        baseConfig.copy(
                            bars = 8,
                            volumeCurve = AutoMixVolumeCurve.OVERLAP,
                            eqMode = AutoMixEqMode.CENTER_BASS_SWAP,
                            effect = AutoMixEffect.FILTER_SWEEP,
                        )
                    }

                    canBeatMatch -> {
                        // Key clash: amandev11/music_ios keeps beat-matched clashes shorter (2 bars = 8 beats)
                        baseConfig.copy(
                            bars = 2,
                            volumeCurve = AutoMixVolumeCurve.SMOOTH_CROSSFADE,
                            eqMode = AutoMixEqMode.CENTER_BASS_SWAP,
                            effect = AutoMixEffect.LOW_PASS_FILTER,
                        )
                    }

                    else -> {
                        baseConfig.copy(
                            bars = 4,
                            volumeCurve = AutoMixVolumeCurve.SMOOTH_CROSSFADE,
                            eqMode = AutoMixEqMode.START_BASS_SWAP,
                            effect = AutoMixEffect.LOW_PASS_FILTER,
                        )
                    }
                }
            } else {
                baseConfig
            }

        val safeBarMs = outAnalysis.barMs.takeIf { it.isFinite() && it > 200.0 } ?: 2_000.0
        val safeInBarMs = inAnalysis.barMs.takeIf { it.isFinite() && it > 200.0 } ?: 2_000.0
        val maxFadeMs = min((outDur * 0.45).roundToLong(), (inDur * 0.45).roundToLong()).coerceAtLeast(1_500L)
        val rawFadeMs = (resolvedConfig.bars.coerceIn(1, 32) * safeBarMs).roundToLong()
        val fadeMs = rawFadeMs.coerceIn(1_500L, min(30_000L, maxFadeMs))

        val endA = if (outAnalysis.outroMs > 0L) min(outAnalysis.outroMs, outDur) else outDur
        val skipB = if (inAnalysis.introMs > 600L) (inAnalysis.introMs - 150L).coerceAtLeast(0L) else 0L

        var mixStartMs: Long
        var incomingCueMs: Long
        var phraseAligned = false
        var beatMatched = false

        if (canBeatMatch) {
            // Snap outgoing mix start to last bar line at or before (endA - fadeMs)
            val target = (endA - fadeMs).toDouble()
            var k = floor((target - outAnalysis.firstDownbeatMs) / safeBarMs).toLong()
            var start = outAnalysis.firstDownbeatMs + k * safeBarMs
            while (start + fadeMs > outDur - 250L && k > 0L) {
                k--
                start = outAnalysis.firstDownbeatMs + k * safeBarMs
            }
            // Snap to 4-bar phrase boundary when it costs at most 2 bars of A's tail
            val over = ((k % 4L) + 4L) % 4L
            if (k >= 4L && over <= 2L) {
                val cand = outAnalysis.firstDownbeatMs + (k - over) * safeBarMs
                if (cand >= outDur * 0.35) {
                    start = cand
                    phraseAligned = true
                }
            }
            if (start >= outDur * 0.35) {
                mixStartMs = start.roundToLong()
                // Snap incoming start to first bar line at or after audible intro
                val j = ceil((skipB - inAnalysis.firstDownbeatMs) / safeInBarMs).toLong().coerceAtLeast(0L)
                incomingCueMs = (inAnalysis.firstDownbeatMs + j * safeInBarMs).roundToLong()
                beatMatched = true
            } else {
                mixStartMs = (endA - fadeMs).coerceAtLeast(0L)
                incomingCueMs = skipB
            }
        } else {
            mixStartMs = (endA - fadeMs).coerceAtLeast(0L)
            incomingCueMs = skipB
        }

        // Apply any user-dragged waveform mix-zone cue offsets (guarding against empty coerceIn ranges).
        val maxMixStartMs = (outDur - fadeMs).coerceAtLeast(0L)
        val minMixStartMs = min((outDur * 0.35).roundToLong(), maxMixStartMs)
        mixStartMs = (mixStartMs + resolvedConfig.outgoingCueOffsetMs).coerceIn(minMixStartMs, maxMixStartMs)
        val maxIncomingCueMs = (inDur - fadeMs - 500L).coerceAtLeast(0L)
        incomingCueMs = (incomingCueMs + resolvedConfig.incomingCueOffsetMs).coerceIn(0L, maxIncomingCueMs)

        return AutoMixPlan(
            outgoingAnalysis = outAnalysis,
            incomingAnalysis = inAnalysis,
            config = resolvedConfig,
            outgoingStartMs = mixStartMs,
            incomingStartMs = incomingCueMs,
            fadeDurationMs = fadeMs,
            incomingStartSpeed = if (beatMatched) tempoRatio else 1f,
            incomingLoudnessTrim = loudnessTrim,
            beatMatched = beatMatched,
            phraseAligned = phraseAligned,
            harmonicCompatible = harmonic,
        )
    }
}

/**
 * Exact Camelot wheel distance from amandev11/music_ios `MixPlanner.keyDistance`:
 * 0 = same key, 1 = relative or adjacent (±1), 2+ = clash.
 */
fun camelotDistance(keyA: String, keyB: String): Int {
    if (keyA.length < 2 || keyB.length < 2) return 2
    val numA = keyA.dropLast(1).toIntOrNull() ?: return 2
    val numB = keyB.dropLast(1).toIntOrNull() ?: return 2
    val modeA = keyA.last().uppercaseChar()
    val modeB = keyB.last().uppercaseChar()
    val rawDiff = abs(numA - numB)
    val wheelDiff = min(rawDiff, 12 - rawDiff)
    if (modeA == modeB) return wheelDiff
    return if (wheelDiff == 0) 1 else wheelDiff + 1
}
