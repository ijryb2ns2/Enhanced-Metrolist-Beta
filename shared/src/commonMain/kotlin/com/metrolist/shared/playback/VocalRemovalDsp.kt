package com.metrolist.shared.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Shared real-time vocal level state (`1.0f` = original vocals, `0.0f` = max karaoke attenuation).
 * Read lock-free from platform audio processors (iOS `MTAudioProcessingTap`, Android `EqualizerAudioProcessor`,
 * Desktop `AudioRenderer`).
 */
object VocalControlStore {
    private val _vocalLevel = MutableStateFlow(1f)
    val vocalLevel: StateFlow<Float> = _vocalLevel.asStateFlow()

    fun setVocalLevel(level: Float) {
        _vocalLevel.value = level.coerceIn(0f, 1f)
    }

    fun reset() {
        _vocalLevel.value = 1f
    }
}

/**
 * Real-time, zero-allocation band-protected Mid-Side vocal attenuation DSP.
 *
 * Preserves sub-bass & kick (< 175 Hz) and crisp high-frequency shimmer (> 7.2 kHz)
 * while selectively attenuating center-panned lead vocals in the 175 Hz – 7.2 kHz band.
 * Used as:
 * - Seamless fallback on devices/assets where Apple's AUSoundIsolation AudioUnit is unavailable.
 * - Optional subtle reinforcement at extreme Karaoke levels (< 25%) to clean up center reverb tails.
 */
class VocalRemovalDsp(
    sampleRate: Double,
    private val channels: Int,
) {
    private val sr = sampleRate.coerceIn(8_000.0, 192_000.0)

    // 2nd-order Butterworth Low-Pass @ 175 Hz (keeps bass & kick drum intact)
    private val lpB0: Double
    private val lpB1: Double
    private val lpB2: Double
    private val lpA1: Double
    private val lpA2: Double

    // 2nd-order Butterworth High-Pass @ 7200 Hz (keeps hi-hats / air intact)
    private val hpB0: Double
    private val hpB1: Double
    private val hpB2: Double
    private val hpA1: Double
    private val hpA2: Double

    // Mono fallback gentle vocal presence bell cut @ 1400 Hz
    private val monoZ1 = DoubleArray(1)
    private val monoZ2 = DoubleArray(1)

    // Per-channel biquad state (Direct Form II Transposed)
    private val lpZ1 = DoubleArray(channels.coerceAtLeast(1))
    private val lpZ2 = DoubleArray(channels.coerceAtLeast(1))
    private val hpZ1 = DoubleArray(channels.coerceAtLeast(1))
    private val hpZ2 = DoubleArray(channels.coerceAtLeast(1))

    private var smoothedVocalLevel = 1.0f

    init {
        val q = 1.0 / sqrt(2.0)

        // Low-pass 175 Hz
        val lpW0 = 2.0 * PI * 175.0 / sr
        val lpCos = cos(lpW0)
        val lpAlpha = sin(lpW0) / (2.0 * q)
        val lpA0 = 1.0 + lpAlpha
        lpB0 = ((1.0 - lpCos) * 0.5) / lpA0
        lpB1 = (1.0 - lpCos) / lpA0
        lpB2 = ((1.0 - lpCos) * 0.5) / lpA0
        lpA1 = (-2.0 * lpCos) / lpA0
        lpA2 = (1.0 - lpAlpha) / lpA0

        // High-pass 7200 Hz (clamped below Nyquist)
        val hpFreq = minOf(7200.0, sr * 0.42)
        val hpW0 = 2.0 * PI * hpFreq / sr
        val hpCos = cos(hpW0)
        val hpAlpha = sin(hpW0) / (2.0 * q)
        val hpA0 = 1.0 + hpAlpha
        hpB0 = ((1.0 + hpCos) * 0.5) / hpA0
        hpB1 = -(1.0 + hpCos) / hpA0
        hpB2 = ((1.0 + hpCos) * 0.5) / hpA0
        hpA1 = (-2.0 * hpCos) / hpA0
        hpA2 = (1.0 - hpAlpha) / hpA0
    }

    fun reset() {
        lpZ1.fill(0.0)
        lpZ2.fill(0.0)
        hpZ1.fill(0.0)
        hpZ2.fill(0.0)
        monoZ1.fill(0.0)
        monoZ2.fill(0.0)
        smoothedVocalLevel = 1.0f
    }

    fun canBypass(targetVocalLevel: Float): Boolean =
        targetVocalLevel >= 0.998f && smoothedVocalLevel >= 0.998f

    /**
     * Processes interleaved float PCM in-place.
     * [targetVocalLevel]: 1.0f = full original vocals (bypass), 0.0f = maximum vocal attenuation.
     */
    fun processPcmFloat(
        samples: FloatArray,
        sampleCount: Int,
        targetVocalLevel: Float,
    ) {
        val clampedTarget = targetVocalLevel.coerceIn(0f, 1f)
        if (clampedTarget >= 0.998f && smoothedVocalLevel >= 0.998f) {
            smoothedVocalLevel = 1f
            return
        }
        val ch = channels
        if (ch <= 0 || sampleCount < ch) return
        val frames = sampleCount / ch

        // Smooth parameter coefficient (~18ms time constant) to prevent zipper clicks while dragging slider.
        val smoothStep = (1.0 / (sr * 0.018)).toFloat().coerceIn(0.0002f, 0.05f)

        if (ch == 1) {
            // Mono fallback: gentle mid-band dip so slider still responds smoothly on mono sources.
            for (f in 0 until frames) {
                smoothedVocalLevel += (clampedTarget - smoothedVocalLevel) * smoothStep
                val x = samples[f].toDouble()
                val low = biquad(x, lpB0, lpB1, lpB2, lpA1, lpA2, lpZ1, lpZ2, 0)
                val high = biquad(x, hpB0, hpB1, hpB2, hpA1, hpA2, hpZ1, hpZ2, 0)
                val vocalBand = x - low - high
                val midGain = 0.25 + 0.75 * smoothedVocalLevel.toDouble()
                samples[f] = softClip(low + high + vocalBand * midGain).toFloat()
            }
            return
        }

        // Stereo (and multi-channel front L/R pair) band-protected Mid-Side vocal attenuation
        for (f in 0 until frames) {
            smoothedVocalLevel += (clampedTarget - smoothedVocalLevel) * smoothStep
            val reduction = (1f - smoothedVocalLevel).coerceIn(0f, 1f).toDouble()
            val base = f * ch
            val xL = samples[base].toDouble()
            val xR = samples[base + 1].toDouble()

            val lowL = biquad(xL, lpB0, lpB1, lpB2, lpA1, lpA2, lpZ1, lpZ2, 0)
            val lowR = biquad(xR, lpB0, lpB1, lpB2, lpA1, lpA2, lpZ1, lpZ2, 1)

            val highL = biquad(xL, hpB0, hpB1, hpB2, hpA1, hpA2, hpZ1, hpZ2, 0)
            val highR = biquad(xR, hpB0, hpB1, hpB2, hpA1, hpA2, hpZ1, hpZ2, 1)

            val bandL = xL - lowL - highL
            val bandR = xR - lowR - highR

            val mid = (bandL + bandR) * 0.5
            val side = (bandL - bandR) * 0.5

            // Attenuate center vocal band while gently compensating stereo backing instruments.
            val midGain = 1.0 - reduction * 0.96
            val sideGain = 1.0 + reduction * 0.26
            val outBandL = mid * midGain + side * sideGain
            val outBandR = mid * midGain - side * sideGain

            // Keep bass slightly tight (+0.08 max) so karaoke mix retains punch.
            val bassComp = 1.0 + reduction * 0.08
            samples[base] = softClip(lowL * bassComp + highL + outBandL).toFloat()
            samples[base + 1] = softClip(lowR * bassComp + highR + outBandR).toFloat()
        }
    }

    /**
     * In-place processing for interleaved 16-bit signed PCM audio (Android Media3 & Desktop FFmpeg).
     */
    fun processPcm16(
        samples: ShortArray,
        sampleCount: Int,
        targetVocalLevel: Float,
    ) {
        val ch = channels
        if (ch <= 0 || sampleCount < ch) return
        val clampedTarget = targetVocalLevel.coerceIn(0f, 1f)

        if (clampedTarget >= 0.998f && smoothedVocalLevel >= 0.998f) {
            smoothedVocalLevel = 1f
            return
        }

        val frames = sampleCount / ch
        val invScale = 1.0 / 32768.0
        val scale = 32767.0
        if (ch == 1) {
            for (f in 0 until frames) {
                smoothedVocalLevel += (clampedTarget - smoothedVocalLevel) * smoothStep
                val x = samples[f].toDouble() * invScale
                val low = biquad(x, lpB0, lpB1, lpB2, lpA1, lpA2, lpZ1, lpZ2, 0)
                val high = biquad(x, hpB0, hpB1, hpB2, hpA1, hpA2, hpZ1, hpZ2, 0)
                val vocalBand = x - low - high
                val midGain = 0.25 + 0.75 * smoothedVocalLevel.toDouble()
                samples[f] = (softClip(low + high + vocalBand * midGain) * scale).roundToInt().coerceIn(-32768, 32767).toShort()
            }
            return
        }

        for (f in 0 until frames) {
            smoothedVocalLevel += (clampedTarget - smoothedVocalLevel) * smoothStep
            val reduction = (1f - smoothedVocalLevel).coerceIn(0f, 1f).toDouble()
            val base = f * ch
            val xL = samples[base].toDouble() * invScale
            val xR = samples[base + 1].toDouble() * invScale

            val lowL = biquad(xL, lpB0, lpB1, lpB2, lpA1, lpA2, lpZ1, lpZ2, 0)
            val lowR = biquad(xR, lpB0, lpB1, lpB2, lpA1, lpA2, lpZ1, lpZ2, 1)

            val highL = biquad(xL, hpB0, hpB1, hpB2, hpA1, hpA2, hpZ1, hpZ2, 0)
            val highR = biquad(xR, hpB0, hpB1, hpB2, hpA1, hpA2, hpZ1, hpZ2, 1)

            val bandL = xL - lowL - highL
            val bandR = xR - lowR - highR

            val mid = (bandL + bandR) * 0.5
            val side = (bandL - bandR) * 0.5

            val midGain = 1.0 - reduction * 0.96
            val sideGain = 1.0 + reduction * 0.26
            val outBandL = mid * midGain + side * sideGain
            val outBandR = mid * midGain - side * sideGain

            val bassComp = 1.0 + reduction * 0.08
            samples[base] = (softClip(lowL * bassComp + highL + outBandL) * scale).roundToInt().coerceIn(-32768, 32767).toShort()
            samples[base + 1] = (softClip(lowR * bassComp + highR + outBandR) * scale).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private inline fun biquad(
        x: Double,
        b0: Double,
        b1: Double,
        b2: Double,
        a1: Double,
        a2: Double,
        z1: DoubleArray,
        z2: DoubleArray,
        ch: Int,
    ): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    private inline fun softClip(x: Double): Double =
        if (x > 0.96 || x < -0.96) tanh(x) else x
}
