package com.metrolist.shared.playback

import com.metrolist.shared.model.SongItem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

const val AUTOMIX_WAVEFORM_BINS = 96

private const val LN2 = 0.6931471805599453
private const val FFT_WIN = 512
private const val FFT_HOP = 256

private val KRUMHANSL_MAJOR =
    doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
private val KRUMHANSL_MINOR =
    doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

/**
 * Evaluates full real-time AutoMix deck parameters (volume gains, tempo sync multipliers,
 * bass swap EQ, and dual high-pass / low-pass DJ filters) for normalized progress [0..1].
 * Incorporates amandev11/music_ios `queue_engine.dart` smootherstep equal-power crossfade,
 * loudness trim easing, beat-match speed ramp, and simultaneous HP/LP bass-swap curves.
 */
fun evaluateAutoMixFrame(
    progress: Float,
    plan: AutoMixPlan,
): AutoMixFrame =
    evaluateAutoMixFrame(
        progress = progress,
        config = plan.config,
        incomingStartSpeed = plan.incomingStartSpeed,
        incomingLoudnessTrim = plan.incomingLoudnessTrim,
        beatMatched = plan.beatMatched,
    )

fun evaluateAutoMixFrame(
    progress: Float,
    config: AutoMixTransitionConfig,
    incomingStartSpeed: Float = 1f,
    incomingLoudnessTrim: Float = 1f,
    beatMatched: Boolean = false,
): AutoMixFrame {
    val lin = progress.coerceIn(0f, 1f)
    val (rawOutGain, rawInGain) = evaluateVolumeCurve(lin, config.volumeCurve)

    // amandev11/music_ios loudness trim: eases from bTrim -> 1.0 across the blend
    val trim = incomingLoudnessTrim + (1f - incomingLoudnessTrim) * lin
    val outGain = rawOutGain.coerceIn(0f, 1f)
    val inGain = (rawInGain * trim).coerceIn(0f, 1f)

    // amandev11/music_ios beat-matched incoming tempo eases back to 1.0 over the second half
    val inRate =
        if (incomingStartSpeed != 1f) {
            val e = ((lin - 0.5f) / 0.5f).coerceIn(0f, 1f)
            val k = e * e * (3f - 2f * e)
            (incomingStartSpeed + (1f - incomingStartSpeed) * k).coerceIn(0.90f, 1.10f)
        } else {
            1f
        }

    // amandev11/music_ios quick-cut vinyl platter slowdown over the final quarter
    val outRate =
        if (config.volumeCurve == AutoMixVolumeCurve.QUICK_CUT && lin > 0.75f) {
            val e = ((lin - 0.75f) / 0.25f).coerceIn(0f, 1f)
            (1f - 0.55f * e * e).coerceIn(0.45f, 1f)
        } else {
            1f
        }

    // Bass swap low-shelf gains
    val (outBassDb, inBassDb) =
        when (config.eqMode) {
            AutoMixEqMode.NONE -> 0f to 0f
            AutoMixEqMode.START_BASS_SWAP -> {
                val swap = smoothstep(0.10f, 0.36f, lin)
                (-16f * swap) to (-16f * (1f - swap))
            }

            AutoMixEqMode.CENTER_BASS_SWAP -> {
                val swap = smoothstep(0.38f, 0.62f, lin)
                (-16f * swap) to (-16f * (1f - swap))
            }

            AutoMixEqMode.END_BASS_SWAP -> {
                val swap = smoothstep(0.64f, 0.90f, lin)
                (-16f * swap) to (-16f * (1f - swap))
            }
        }

    // Simultaneous DJ HP / LP sweeps modeled after amandev11/music_ios `setMixFilter(hp, lp)`
    var outHp = 20f
    var outLp = 18_000f
    var inHp = 20f
    var inLp = 18_000f

    val fl = if (config.volumeCurve == AutoMixVolumeCurve.QUICK_CUT) (lin * 1.65f).coerceIn(0f, 1f) else lin

    when (config.effect) {
        AutoMixEffect.NONE -> Unit

        AutoMixEffect.LOW_PASS_FILTER -> {
            // Outgoing warms & darkens (18 kHz -> 650 Hz), incoming opens (1.4 kHz -> 18 kHz)
            outLp = (18_000.0 * (650.0 / 18_000.0).pow(fl.toDouble())).toFloat()
            inLp = (1_400.0 * (18_000.0 / 1_400.0).pow(smoothstep(0f, 0.65f, fl).toDouble())).toFloat()
        }

        AutoMixEffect.HIGH_PASS_FILTER -> {
            // Outgoing thins out via HPF (20 Hz -> 2.4 kHz); incoming drops HPF at swap point
            outHp = (20.0 * (2_400.0 / 20.0).pow(fl.toDouble())).toFloat()
            inHp =
                if (fl < 0.35f) {
                    700f
                } else {
                    (700.0 * (20.0 / 700.0).pow(((fl - 0.35f) / 0.30f).coerceIn(0f, 1f).toDouble())).toFloat()
                }
        }

        AutoMixEffect.FILTER_SWEEP -> {
            // Exact amandev11/music_ios club DJ filter sweep:
            // A loses low end (20 Hz -> 1.2 kHz) and brightness (18 kHz -> 4 kHz);
            // B starts high-passed at 900 Hz (when beat-matched) and drops to 20 Hz across 0.40..0.65
            val sweepA = ((fl - 0.2f) / 0.8f).coerceIn(0f, 1f)
            outHp = (20.0 * 60.0.pow(sweepA.toDouble())).toFloat()
            val lpFrac = ((fl - 0.5f) / 0.5f).coerceIn(0f, 1f)
            outLp = (18_000.0 * 0.22.pow(lpFrac.toDouble())).toFloat()
            val startHpB = if (beatMatched) 900.0 else 420.0
            inHp =
                if (fl < 0.4f) {
                    startHpB.toFloat()
                } else {
                    val hpFrac = ((fl - 0.4f) / 0.25f).coerceIn(0f, 1f)
                    val v = (startHpB * (20.0 / startHpB).pow(hpFrac.toDouble())).toFloat()
                    if (v < 25f) 20f else v
                }
        }
    }

    val dspActive = config.eqMode != AutoMixEqMode.NONE || config.effect != AutoMixEffect.NONE
    return AutoMixFrame(
        outgoingGain = outGain,
        incomingGain = inGain,
        outgoingRateMultiplier = outRate,
        incomingRateMultiplier = inRate,
        outgoingDsp =
            AutoMixDeckDspState(
                active = dspActive,
                bassGainDb = outBassDb,
                highPassCutoffHz = outHp.coerceIn(20f, 8_000f),
                lowPassCutoffHz = outLp.coerceIn(300f, 18_000f),
            ),
        incomingDsp =
            AutoMixDeckDspState(
                active = dspActive,
                bassGainDb = inBassDb,
                highPassCutoffHz = inHp.coerceIn(20f, 8_000f),
                lowPassCutoffHz = inLp.coerceIn(300f, 18_000f),
            ),
    )
}

fun evaluateVolumeCurve(
    progress: Float,
    curve: AutoMixVolumeCurve,
): Pair<Float, Float> {
    val t = progress.coerceIn(0f, 1f)
    return when (curve) {
        AutoMixVolumeCurve.OVERLAP -> {
            // Keep both tracks fuller in the middle of the overlap, matching Spotify's Overlap curve
            val outGain = if (t < 0.58f) 1f - 0.14f * (t / 0.58f) else (1f - (t - 0.58f) / 0.42f) * 0.86f
            val inGain = if (t < 0.35f) (t / 0.35f) * 0.86f else 0.86f + 0.14f * ((t - 0.35f) / 0.65f)
            outGain.coerceIn(0f, 1f) to inGain.coerceIn(0f, 1f)
        }

        AutoMixVolumeCurve.SMOOTH_CROSSFADE -> {
            // Exact amandev11/music_ios smootherstep + equal-power cos/sin crossfade
            val x = t * t * t * (t * (t * 6f - 15f) + 10f)
            val angle = (x * PI * 0.5).toFloat()
            cos(angle).coerceIn(0f, 1f) to sin(angle).coerceIn(0f, 1f)
        }

        AutoMixVolumeCurve.S_CURVE -> {
            val s = smoothstep(0f, 1f, t)
            val outGain = (1f - s).toDouble().pow(0.85).toFloat()
            val inGain = s.toDouble().pow(1.25).toFloat()
            outGain.coerceIn(0f, 1f) to inGain.coerceIn(0f, 1f)
        }

        AutoMixVolumeCurve.QUICK_CUT -> {
            if (t < 0.72f) {
                1f to (0.18f * (t / 0.72f))
            } else {
                val u = (t - 0.72f) / 0.28f
                (1f - u).coerceIn(0f, 1f) to (0.18f + 0.82f * u).coerceIn(0f, 1f)
            }
        }
    }
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * In-place radix-2 FFT ported directly from amandev11/music_ios `dsp.dart` (`_Fft`).
 */
private class AutoMixFft(
    private val n: Int,
) {
    private val cosT = DoubleArray(n / 2)
    private val sinT = DoubleArray(n / 2)
    private val rev = IntArray(n)

    init {
        for (i in 0 until n / 2) {
            cosT[i] = cos(2.0 * PI * i / n)
            sinT[i] = -sin(2.0 * PI * i / n)
        }
        val bits = (ln(n.toDouble()) / LN2).roundToInt()
        for (i in 0 until n) {
            var r = 0
            for (b in 0 until bits) {
                if ((i and (1 shl b)) != 0) r = r or (1 shl (bits - 1 - b))
            }
            rev[i] = r
        }
    }

    fun run(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val half = size shr 1
            val step = n / size
            var start = 0
            while (start < n) {
                for (k in 0 until half) {
                    val wr = cosT[k * step]
                    val wi = sinT[k * step]
                    val a = start + k
                    val b = a + half
                    val xr = re[b] * wr - im[b] * wi
                    val xi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                }
                start += size
            }
            size = size shl 1
        }
    }
}

/**
 * Full PCM analyzer ported directly from amandev11/music_ios `analyzePcm` (`dsp.dart`),
 * extended with 3-band waveform envelopes (full / bass / treble) for the dual-waveform editor.
 */
fun analyzePcmForAutoMix(
    songId: String,
    monoSamples: FloatArray,
    sampleRate: Int,
    durationMs: Long,
): AutoMixTrackAnalysis {
    val safeDuration = durationMs.coerceAtLeast(15_000L)
    if (sampleRate <= 0 || monoSamples.size <= FFT_WIN || monoSamples.size.toLong() < sampleRate.toLong() * 20L) {
        return AutoMixTrackAnalysis(
            songId = songId,
            bpm = 120f,
            confidence = 0f,
            firstDownbeatMs = 0.0,
            camelotKey = "8A",
            durationMs = safeDuration,
            introMs = 0L,
            outroMs = safeDuration,
            loudness = 0.15f,
            waveform = FloatArray(AUTOMIX_WAVEFORM_BINS) { 0.45f },
            bassEnvelope = FloatArray(AUTOMIX_WAVEFORM_BINS) { 0.35f },
            highEnvelope = FloatArray(AUTOMIX_WAVEFORM_BINS) { 0.30f },
            isRealAudioDecoded = false,
        )
    }

    val frames = (monoSamples.size - FFT_WIN) / FFT_HOP
    val fft = AutoMixFft(FFT_WIN)
    val hann = DoubleArray(FFT_WIN) { i -> 0.5 - 0.5 * cos(2.0 * PI * i / (FFT_WIN - 1)) }
    val re = DoubleArray(FFT_WIN)
    val im = DoubleArray(FFT_WIN)
    val maxBin = min(FFT_WIN / 2 - 1, floor(4_000.0 / (sampleRate.toDouble() / FFT_WIN)).toInt()).coerceAtLeast(1)
    val prev = DoubleArray(maxBin + 1)
    val onset = DoubleArray(frames)
    val rms = DoubleArray(frames)

    for (f in 0 until frames) {
        val off = f * FFT_HOP
        var sum = 0.0
        for (i in 0 until FFT_WIN) {
            val v = monoSamples[off + i].toDouble()
            sum += v * v
            re[i] = v * hann[i]
            im[i] = 0.0
        }
        rms[f] = sqrt(sum / FFT_WIN)
        fft.run(re, im)
        var flux = 0.0
        for (k in 1..maxBin) {
            val m = ln(1.0 + 20.0 * sqrt(re[k] * re[k] + im[k] * im[k]))
            val d = m - prev[k]
            if (d > 0.0) flux += d
            prev[k] = m
        }
        onset[f] = flux
    }

    val fps = sampleRate.toDouble() / FFT_HOP

    // 1. Silence trimming and median audible loudness (amandev11/music_ios)
    val env = smoothCentered(rms, (fps * 0.5).roundToInt())
    val sortedEnv = env.copyOf().also { it.sort() }
    val peak = sortedEnv[(sortedEnv.size * 0.95).toInt().coerceIn(0, sortedEnv.lastIndex)]
    val threshold = peak * 0.06
    var first = 0
    var last = frames - 1
    while (first < frames - 1 && env[first] < threshold) first++
    while (last > first && env[last] < threshold) last--
    val audible = DoubleArray((last - first + 1).coerceAtLeast(1)) { i -> env[first + i] }.also { it.sort() }
    val medianLoudness = audible[audible.size / 2].toFloat()
    val introMs = ((first.toDouble() * FFT_HOP / sampleRate) * 1_000.0).roundToLong()
    val outroMs = (((last + 1).toDouble() * FFT_HOP / sampleRate) * 1_000.0).roundToLong()

    // 2. Detrended onset comb-filter tempo, phase & 4-beat bar line (amandev11/music_ios)
    val o = detrendPositive(onset, (fps * 0.6).roundToInt())
    var meanAll = 0.0
    for (v in o) meanAll += v
    meanAll /= max(1, o.size)

    fun sampleOnset(pos: Double): Double {
        if (pos < 0.0 || pos >= o.size - 1) return 0.0
        val i = floor(pos).toInt()
        val fr = pos - i
        return o[i] * (1.0 - fr) + o[i + 1] * fr
    }

    fun bestPhase(period: Double, step: Double = 1.0): Pair<Double, Double> {
        var best = -1.0
        var bestPh = 0.0
        var ph = 0.0
        while (ph < period) {
            var s = 0.0
            var n = 0
            var p = ph
            while (p < o.size - 1) {
                s += sampleOnset(p)
                n++
                p += period
            }
            val mean = if (n == 0) 0.0 else s / n
            if (mean > best) {
                best = mean
                bestPh = ph
            }
            ph += step
        }
        return best to bestPh
    }

    fun tempoPrior(bpm: Double): Double {
        val x = (ln(bpm / 118.0) / LN2) / 0.62
        return exp(-0.5 * x * x)
    }

    var bestBpm = 120.0
    var bestScore = -1.0
    var candidateBpm = 68.0
    while (candidateBpm <= 178.0) {
        val period = fps * 60.0 / candidateBpm
        val (score, _) = bestPhase(period, 1.0)
        val weighted = score * tempoPrior(candidateBpm)
        if (weighted > bestScore) {
            bestScore = weighted
            bestBpm = candidateBpm
        }
        candidateBpm += 0.5
    }

    var refinedBpm = bestBpm
    var refinedScore = -1.0
    var refinedPhase = 0.0
    var fineBpm = bestBpm - 0.6
    while (fineBpm <= bestBpm + 0.6) {
        val period = fps * 60.0 / fineBpm
        val (score, ph) = bestPhase(period, 0.25)
        if (score > refinedScore) {
            refinedScore = score
            refinedBpm = fineBpm
            refinedPhase = ph
        }
        fineBpm += 0.05
    }

    val period = fps * 60.0 / refinedBpm
    val confidence =
        if (meanAll <= 0.0) {
            0f
        } else {
            (((refinedScore / meanAll) - 1.0) / 2.5).coerceIn(0.0, 1.0).toFloat()
        }

    // Identify bar line (beat 1 of 4) by maximum onset energy across k % 4
    val barSums = DoubleArray(4)
    var kBeat = 0
    var p = refinedPhase
    while (p < o.size - 1) {
        barSums[kBeat % 4] += sampleOnset(p)
        p += period
        kBeat++
    }
    var downbeatIndex = 0
    for (i in 1..3) {
        if (barSums[i] > barSums[downbeatIndex]) downbeatIndex = i
    }
    val beatMs = 60_000.0 / refinedBpm
    val firstBeatMs = ((refinedPhase * FFT_HOP + FFT_WIN / 2.0) / sampleRate) * 1_000.0
    val firstDownbeatMs = firstBeatMs + downbeatIndex * beatMs

    // 3. 4096-point FFT Chromagram + Krumhansl-Schmuckler Camelot Key (amandev11/music_ios)
    val camelotKey = estimateCamelotKeyFft(monoSamples, sampleRate, first * FFT_HOP, (last + 1) * FFT_HOP)

    // 4. Multi-band waveform envelopes (full + bass LP + treble HP) for Spotify-style visual deck
    val waveform = FloatArray(AUTOMIX_WAVEFORM_BINS)
    val bassEnv = FloatArray(AUTOMIX_WAVEFORM_BINS)
    val highEnv = FloatArray(AUTOMIX_WAVEFORM_BINS)
    val lpAlpha = (2.0 * PI * 220.0 / sampleRate).toFloat().coerceIn(0.01f, 0.45f)
    val hpAlpha = (1.0 / (1.0 + 2.0 * PI * 2_500.0 / sampleRate)).toFloat().coerceIn(0.1f, 0.98f)
    val samplesPerBin = max(1, monoSamples.size / AUTOMIX_WAVEFORM_BINS)

    var lpState = 0f
    var hpState = 0f
    var prevSample = 0f
    var maxFull = 1e-6f
    var maxBass = 1e-6f
    var maxHigh = 1e-6f

    for (bin in 0 until AUTOMIX_WAVEFORM_BINS) {
        val startIdx = bin * samplesPerBin
        val endIdx = min(monoSamples.size, startIdx + samplesPerBin)
        if (startIdx >= endIdx) break
        var fullSq = 0.0
        var bassSq = 0.0
        var highSq = 0.0
        for (i in startIdx until endIdx) {
            val s = monoSamples[i]
            lpState += lpAlpha * (s - lpState)
            hpState = hpAlpha * (hpState + s - prevSample)
            prevSample = s
            fullSq += s * s
            bassSq += lpState * lpState
            highSq += hpState * hpState
        }
        val count = (endIdx - startIdx).toDouble()
        val fullRms = sqrt(fullSq / count).toFloat()
        val bassRms = sqrt(bassSq / count).toFloat()
        val highRms = sqrt(highSq / count).toFloat()
        waveform[bin] = fullRms
        bassEnv[bin] = bassRms
        highEnv[bin] = highRms
        if (fullRms > maxFull) maxFull = fullRms
        if (bassRms > maxBass) maxBass = bassRms
        if (highRms > maxHigh) maxHigh = highRms
    }
    for (bin in 0 until AUTOMIX_WAVEFORM_BINS) {
        waveform[bin] = sqrt((waveform[bin] / maxFull).coerceIn(0f, 1f)).coerceIn(0.05f, 1f)
        bassEnv[bin] = sqrt((bassEnv[bin] / maxBass).coerceIn(0f, 1f)).coerceIn(0.04f, 1f)
        highEnv[bin] = sqrt((highEnv[bin] / maxHigh).coerceIn(0f, 1f)).coerceIn(0.04f, 1f)
    }

    return AutoMixTrackAnalysis(
        songId = songId,
        bpm = refinedBpm.toFloat(),
        confidence = confidence,
        firstDownbeatMs = firstDownbeatMs,
        camelotKey = camelotKey.ifBlank { "8A" },
        durationMs = safeDuration,
        introMs = introMs.coerceIn(0L, safeDuration / 3),
        outroMs = outroMs.coerceIn(safeDuration / 2, safeDuration),
        loudness = medianLoudness.coerceIn(0.02f, 1f),
        waveform = waveform,
        bassEnvelope = bassEnv,
        highEnvelope = highEnv,
        isRealAudioDecoded = true,
    )
}

private fun smoothCentered(x: DoubleArray, width: Int): DoubleArray {
    val out = DoubleArray(x.size)
    val w = max(1, width)
    var acc = 0.0
    for (i in x.indices) {
        acc += x[i]
        if (i >= w) acc -= x[i - w]
        out[i] = acc / min(i + 1, w)
    }
    val shifted = DoubleArray(x.size)
    val d = w / 2
    for (i in x.indices) {
        shifted[i] = out[min(x.lastIndex, i + d)]
    }
    return shifted
}

private fun detrendPositive(x: DoubleArray, width: Int): DoubleArray {
    val m = smoothCentered(x, width)
    return DoubleArray(x.size) { i ->
        val v = x[i] - m[i]
        if (v > 0.0) v else 0.0
    }
}

/**
 * Exact 4096-point FFT Krumhansl-Schmuckler chromagram key detector ported from amandev11/music_ios `dsp.dart`.
 */
private fun estimateCamelotKeyFft(
    pcm: FloatArray,
    sampleRate: Int,
    fromSample: Int,
    toSample: Int,
): String {
    val n = 4096
    val fft = AutoMixFft(n)
    val hann = DoubleArray(n) { i -> 0.5 - 0.5 * cos(2.0 * PI * i / (n - 1)) }
    val re = DoubleArray(n)
    val im = DoubleArray(n)
    val chroma = DoubleArray(12)
    val binHz = sampleRate.toDouble() / n
    val lo = ceil(65.0 / binHz).toInt().coerceAtLeast(1)
    val hi = min(n / 2 - 1, floor(2_000.0 / binHz).toInt())

    val span = (toSample - fromSample).coerceAtLeast(0)
    val start = (fromSample + (span * 0.1).roundToInt()).coerceIn(0, pcm.size)
    val end = (toSample - (span * 0.1).roundToInt()).coerceIn(start, pcm.size)
    var off = start
    while (off + n < end) {
        for (i in 0 until n) {
            re[i] = pcm[off + i].toDouble() * hann[i]
            im[i] = 0.0
        }
        fft.run(re, im)
        for (k in lo..hi) {
            val mag = sqrt(re[k] * re[k] + im[k] * im[k])
            val midi = 69.0 + 12.0 * (ln(k * binHz / 440.0) / LN2)
            val pc = ((midi.roundToInt() % 12) + 12) % 12
            chroma[pc] += sqrt(mag)
        }
        off += n * 2
    }
    val total = chroma.sum()
    if (total <= 0.0) return "8A"

    fun corr(profile: DoubleArray, tonic: Int): Double {
        var mx = 0.0
        var my = 0.0
        for (i in 0 until 12) {
            mx += chroma[(tonic + i) % 12]
            my += profile[i]
        }
        mx /= 12.0
        my /= 12.0
        var sxy = 0.0
        var sxx = 0.0
        var syy = 0.0
        for (i in 0 until 12) {
            val a = chroma[(tonic + i) % 12] - mx
            val b = profile[i] - my
            sxy += a * b
            sxx += a * a
            syy += b * b
        }
        return if (sxx <= 0.0 || syy <= 0.0) -1.0 else sxy / sqrt(sxx * syy)
    }

    var best = -2.0
    var tonic = 0
    var minor = false
    for (t in 0 until 12) {
        val majorCorr = corr(KRUMHANSL_MAJOR, t)
        if (majorCorr > best) {
            best = majorCorr
            tonic = t
            minor = false
        }
        val minorCorr = corr(KRUMHANSL_MINOR, t)
        if (minorCorr > best) {
            best = minorCorr
            tonic = t
            minor = true
        }
    }
    val majorTonic = if (minor) (tonic + 3) % 12 else tonic
    val number = ((majorTonic * 7 + 7) % 12) + 1
    return "$number${if (minor) "A" else "B"}"
}

/**
 * Deterministic preview analysis used for remote streams until local PCM decoding completes.
 */
fun estimateAutoMixTrackAnalysis(
    song: SongItem,
    durationMs: Long,
): AutoMixTrackAnalysis {
    val safeDuration = durationMs.coerceAtLeast(15_000L)
    var seed = song.id.hashCode().toLong() * 31L + song.title.hashCode().toLong()
    fun nextFloat(): Float {
        seed = seed * 6364136223846793005L + 1442695040888963407L
        val bits = ((seed ushr 33) and 0x7FFFFFFFL).toFloat()
        return bits / 0x7FFFFFFFL.toFloat()
    }

    val bpm = 92f + (nextFloat() * 56f).roundToInt().toFloat()
    val camelotNum = 1 + (nextFloat() * 12f).toInt().coerceIn(0, 11)
    val camelotMode = if (nextFloat() > 0.45f) "A" else "B"
    val camelotKey = "$camelotNum$camelotMode"

    val waveform = FloatArray(AUTOMIX_WAVEFORM_BINS)
    val bassEnv = FloatArray(AUTOMIX_WAVEFORM_BINS)
    val highEnv = FloatArray(AUTOMIX_WAVEFORM_BINS)
    val phaseA = nextFloat() * 6.28f
    val phaseB = nextFloat() * 6.28f

    for (i in 0 until AUTOMIX_WAVEFORM_BINS) {
        val frac = i.toFloat() / (AUTOMIX_WAVEFORM_BINS - 1).toFloat()
        val macro =
            when {
                frac < 0.08f -> 0.28f + (frac / 0.08f) * 0.55f
                frac > 0.88f -> 0.82f - ((frac - 0.88f) / 0.12f) * 0.56f
                else -> 0.72f + 0.18f * sin(frac * 14f + phaseA)
            }
        val beatPulse = 0.5f + 0.5f * abs(sin(frac * 48f + phaseB))
        val jitter = 0.82f + 0.34f * nextFloat()
        waveform[i] = (macro * (0.68f + 0.32f * beatPulse) * jitter).coerceIn(0.10f, 1f)
        bassEnv[i] = (waveform[i] * (0.55f + 0.42f * beatPulse)).coerceIn(0.08f, 1f)
        highEnv[i] = (waveform[i] * (0.45f + 0.52f * nextFloat())).coerceIn(0.08f, 1f)
    }

    return AutoMixTrackAnalysis(
        songId = song.id,
        bpm = bpm,
        confidence = 0.65f,
        firstDownbeatMs = 0.0,
        camelotKey = camelotKey,
        durationMs = safeDuration,
        introMs = (safeDuration * 0.03).roundToLong().coerceIn(0L, 4_000L),
        outroMs = (safeDuration * 0.94).roundToLong().coerceIn(safeDuration / 2, safeDuration),
        loudness = 0.18f,
        waveform = waveform,
        bassEnvelope = bassEnv,
        highEnvelope = highEnv,
        isRealAudioDecoded = false,
    )
}

/**
 * Zero-allocation real-time 3-stage RBJ biquad filter per playback deck:
 *   Stage 1: 180 Hz Low-Shelf (bass swap EQ)
 *   Stage 2: High-Pass sweep filter (amandev11/music_ios `hp`: 20 Hz .. 2.4 kHz)
 *   Stage 3: Low-Pass sweep filter (amandev11/music_ios `lp`: 300 Hz .. 18 kHz)
 */
class AutoMixDeckFilter(
    private val sampleRate: Double,
    private val channelCount: Int,
) {
    private var lastState: AutoMixDeckDspState = AutoMixDeckDspState.BYPASS

    // Stage 1: Low-shelf
    private var lsB0 = 1.0
    private var lsB1 = 0.0
    private var lsB2 = 0.0
    private var lsA1 = 0.0
    private var lsA2 = 0.0
    private var lsEnabled = false
    private val lsZ1 = DoubleArray(channelCount.coerceAtLeast(1))
    private val lsZ2 = DoubleArray(channelCount.coerceAtLeast(1))

    // Stage 2: High-pass
    private var hpB0 = 1.0
    private var hpB1 = 0.0
    private var hpB2 = 0.0
    private var hpA1 = 0.0
    private var hpA2 = 0.0
    private var hpEnabled = false
    private val hpZ1 = DoubleArray(channelCount.coerceAtLeast(1))
    private val hpZ2 = DoubleArray(channelCount.coerceAtLeast(1))

    // Stage 3: Low-pass
    private var lpB0 = 1.0
    private var lpB1 = 0.0
    private var lpB2 = 0.0
    private var lpA1 = 0.0
    private var lpA2 = 0.0
    private var lpEnabled = false
    private val lpZ1 = DoubleArray(channelCount.coerceAtLeast(1))
    private val lpZ2 = DoubleArray(channelCount.coerceAtLeast(1))

    fun reset() {
        lsZ1.fill(0.0)
        lsZ2.fill(0.0)
        hpZ1.fill(0.0)
        hpZ2.fill(0.0)
        lpZ1.fill(0.0)
        lpZ2.fill(0.0)
    }

    fun configure(state: AutoMixDeckDspState) {
        if (state == lastState) return
        if (!sampleRate.isFinite() || sampleRate <= 0.0) {
            lastState = state
            lsEnabled = false
            hpEnabled = false
            lpEnabled = false
            return
        }
        val wasActive = lastState.active
        if (!state.active) {
            lastState = state
            lsEnabled = false
            hpEnabled = false
            lpEnabled = false
            return
        }
        if (wasActive &&
            abs(state.bassGainDb - lastState.bassGainDb) < 0.05f &&
            abs(state.highPassCutoffHz - lastState.highPassCutoffHz) < 1f &&
            abs(state.lowPassCutoffHz - lastState.lowPassCutoffHz) < 5f
        ) {
            return
        }
        lastState = state

        // 1. 180 Hz Low-Shelf
        val bassDb = state.bassGainDb
        val wasLs = lsEnabled
        if (bassDb.isFinite() && abs(bassDb) > 0.15f) {
            val a = 10.0.pow(bassDb.coerceIn(-24f, 12f) / 40.0)
            val w0 = 2.0 * PI * 180.0.coerceAtMost(sampleRate * 0.42) / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / 2.0 * sqrt(2.0)
            val sqrtA2Alpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) + (a - 1.0) * cosW0 + sqrtA2Alpha
            if (a0.isFinite() && abs(a0) > 1e-12) {
                lsB0 = (a * ((a + 1.0) - (a - 1.0) * cosW0 + sqrtA2Alpha)) / a0
                lsB1 = (2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0
                lsB2 = (a * ((a + 1.0) - (a - 1.0) * cosW0 - sqrtA2Alpha)) / a0
                lsA1 = (-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0
                lsA2 = ((a + 1.0) + (a - 1.0) * cosW0 - sqrtA2Alpha) / a0
                lsEnabled = true
                if (!wasLs) {
                    lsZ1.fill(0.0)
                    lsZ2.fill(0.0)
                }
            } else {
                lsEnabled = false
            }
        } else {
            lsEnabled = false
        }

        // 2. High-Pass (active when cutoff > 30 Hz)
        val hpHz = state.highPassCutoffHz
        val wasHp = hpEnabled
        val maxCutoff = (sampleRate * 0.42).coerceAtLeast(30.0)
        if (hpHz.isFinite() && hpHz > 30f && sampleRate > 80.0) {
            val cutoff = hpHz.toDouble().coerceIn(30.0, maxCutoff)
            val w0 = 2.0 * PI * cutoff / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * 0.7071)
            val a0 = 1.0 + alpha
            if (a0.isFinite() && abs(a0) > 1e-12) {
                hpB0 = ((1.0 + cosW0) / 2.0) / a0
                hpB1 = (-(1.0 + cosW0)) / a0
                hpB2 = ((1.0 + cosW0) / 2.0) / a0
                hpA1 = (-2.0 * cosW0) / a0
                hpA2 = (1.0 - alpha) / a0
                hpEnabled = true
                if (!wasHp) {
                    hpZ1.fill(0.0)
                    hpZ2.fill(0.0)
                }
            } else {
                hpEnabled = false
            }
        } else {
            hpEnabled = false
        }

        // 3. Low-Pass (active when cutoff < 17,500 Hz)
        val lpHz = state.lowPassCutoffHz
        val wasLp = lpEnabled
        val maxLpCutoff = (sampleRate * 0.42).coerceAtLeast(250.0)
        if (lpHz.isFinite() && lpHz < 17_500f && sampleRate > 600.0) {
            val cutoff = lpHz.toDouble().coerceIn(250.0, maxLpCutoff)
            val w0 = 2.0 * PI * cutoff / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * 0.7071)
            val a0 = 1.0 + alpha
            if (a0.isFinite() && abs(a0) > 1e-12) {
                lpB0 = ((1.0 - cosW0) / 2.0) / a0
                lpB1 = (1.0 - cosW0) / a0
                lpB2 = ((1.0 - cosW0) / 2.0) / a0
                lpA1 = (-2.0 * cosW0) / a0
                lpA2 = (1.0 - alpha) / a0
                lpEnabled = true
                if (!wasLp) {
                    lpZ1.fill(0.0)
                    lpZ2.fill(0.0)
                }
            } else {
                lpEnabled = false
            }
        } else {
            lpEnabled = false
        }
    }

    fun update(state: AutoMixDeckDspState) = configure(state)

    fun processPcmFloat(
        samples: FloatArray,
        sampleCount: Int,
    ) {
        if (!lsEnabled && !hpEnabled && !lpEnabled) return
        val channels = channelCount.coerceAtLeast(1)
        val count = min(sampleCount, samples.size)
        var i = 0
        while (i < count) {
            val ch = i % channels
            samples[i] = processSample(ch, samples[i].toDouble()).toFloat()
            i++
        }
    }

    fun processSample(channel: Int, input: Double): Double {
        if (!lsEnabled && !hpEnabled && !lpEnabled) return if (input.isFinite()) input else 0.0
        if (!input.isFinite()) {
            reset()
            return 0.0
        }
        val ch = channel.coerceIn(0, lsZ1.lastIndex)
        var x = input
        if (lsEnabled) {
            val y = lsB0 * x + lsZ1[ch]
            val z1 = lsB1 * x - lsA1 * y + lsZ2[ch]
            val z2 = lsB2 * x - lsA2 * y
            lsZ1[ch] = if (abs(z1) < 1e-20) 0.0 else z1
            lsZ2[ch] = if (abs(z2) < 1e-20) 0.0 else z2
            x = y
        }
        if (hpEnabled) {
            val y = hpB0 * x + hpZ1[ch]
            val z1 = hpB1 * x - hpA1 * y + hpZ2[ch]
            val z2 = hpB2 * x - hpA2 * y
            hpZ1[ch] = if (abs(z1) < 1e-20) 0.0 else z1
            hpZ2[ch] = if (abs(z2) < 1e-20) 0.0 else z2
            x = y
        }
        if (lpEnabled) {
            val y = lpB0 * x + lpZ1[ch]
            val z1 = lpB1 * x - lpA1 * y + lpZ2[ch]
            val z2 = lpB2 * x - lpA2 * y
            lpZ1[ch] = if (abs(z1) < 1e-20) 0.0 else z1
            lpZ2[ch] = if (abs(z2) < 1e-20) 0.0 else z2
            x = y
        }
        if (!x.isFinite()) {
            reset()
            return input.coerceIn(-1.0, 1.0)
        }
        return x
    }
}
