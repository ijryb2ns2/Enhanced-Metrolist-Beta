@file:OptIn(ExperimentalForeignApi::class)

package com.metrolist.shared.playback

import kotlinx.cinterop.Arena
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UIntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import platform.AudioToolbox.AURenderCallbackStruct
import platform.AudioToolbox.AudioComponentDescription
import platform.AudioToolbox.AudioComponentFindNext
import platform.AudioToolbox.AudioComponentInstanceDispose
import platform.AudioToolbox.AudioComponentInstanceNew
import platform.AudioToolbox.AudioComponentInstanceVar
import platform.AudioToolbox.AudioUnit
import platform.AudioToolbox.AudioUnitGetProperty
import platform.AudioToolbox.AudioUnitInitialize
import platform.AudioToolbox.AudioUnitParameterInfo
import platform.AudioToolbox.AudioUnitRender
import platform.AudioToolbox.AudioUnitRenderActionFlagsVar
import platform.AudioToolbox.AudioUnitReset
import platform.AudioToolbox.AudioUnitSetParameter
import platform.AudioToolbox.AudioUnitSetProperty
import platform.AudioToolbox.AudioUnitUninitialize
import platform.AudioToolbox.kAudioUnitManufacturer_Apple
import platform.AudioToolbox.kAudioUnitProperty_Latency
import platform.AudioToolbox.kAudioUnitProperty_MaximumFramesPerSlice
import platform.AudioToolbox.kAudioUnitProperty_ParameterInfo
import platform.AudioToolbox.kAudioUnitProperty_SetRenderCallback
import platform.AudioToolbox.kAudioUnitProperty_StreamFormat
import platform.AudioToolbox.kAudioUnitScope_Global
import platform.AudioToolbox.kAudioUnitScope_Input
import platform.AudioToolbox.kAudioUnitScope_Output
import platform.AudioToolbox.kAudioUnitType_Effect
import platform.CoreAudioTypes.AudioBuffer
import platform.CoreAudioTypes.AudioBufferList
import platform.CoreAudioTypes.AudioStreamBasicDescription
import platform.CoreAudioTypes.AudioTimeStamp
import platform.CoreAudioTypes.kAudioFormatFlagIsFloat
import platform.CoreAudioTypes.kAudioFormatFlagIsNonInterleaved
import platform.CoreAudioTypes.kAudioFormatFlagIsPacked
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreAudioTypes.kAudioTimeStampSampleTimeValid
import platform.CoreFoundation.CFRelease
import platform.posix.memset
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time Apple Neural Engine vocal suppression powered by Apple's built-in `AUSoundIsolation`
 * Audio Unit (`aufx / vois / appl`) in native suppression mode (`WetDryMixPercent` in `-100..0`,
 * available on iOS 18+ / iPadOS 18+ / iOS 26+).
 *
 * Uses the High-Quality neural voice model (`SoundToIsolate = 0`) when supported by the OS and
 * drives `WetDryMixPercent` directly from `0%` (full original vocals) to `-100%` (full neural
 * vocal suppression) with zero phase-cancellation artifacts, keeping drums, bass, piano, guitars,
 * and stereo width completely intact. Paired with transparent RMS loudness matching so lowering
 * vocals to 0% never drops the overall song loudness.
 */
internal class IosVocalIsolationAudioUnit private constructor(
    private val unit: AudioUnit,
    private val sampleRate: Double,
    private val channels: Int,
    private val maxFrames: Int,
    val isHighQualityModel: Boolean,
) {
    private val reference = StableRef.create(this)
    private val arena = Arena()
    private val inputData = List(channels) { arena.allocArray<FloatVar>(maxFrames) }
    private val outputData = List(channels) { arena.allocArray<FloatVar>(maxFrames) }
    private val renderBuffers =
        arena
            .allocArray<ByteVar>(
                sizeOf<AudioBufferList>() + sizeOf<AudioBuffer>() * (channels - 1),
            ).reinterpret<AudioBufferList>()
    private val timestamp = arena.alloc<AudioTimeStamp>()
    private val actionFlags = arena.alloc<AudioUnitRenderActionFlagsVar>()

    var reportedLatencyFrames: Int = 0
        private set
    private val fadeFrames = (sampleRate * 0.045).roundToInt().coerceAtLeast(128)
    private val levelSmoothStep = (1.0 / (sampleRate * 0.022)).toFloat().coerceIn(0.0002f, 0.05f)
    private val makeupSmoothStep = (1.0 / (sampleRate * 0.120)).toFloat().coerceIn(0.00005f, 0.02f)

    private var currentInputFrames = 0
    private var renderTime = 0L
    private var warmupFrames = 0
    private var wetBlend = 0f
    private var needsReset = true
    private var smoothedVocalLevel = 1.0f
    private var lastAppliedMix = Float.NaN
    private var dryEnvSq = 0f
    private var wetEnvSq = 0f
    private var smoothedMakeup = 1.0f

    var failed = false
        private set

    fun reset() {
        renderTime = 0L
        warmupFrames = 0
        wetBlend = 0f
        smoothedVocalLevel = 1.0f
        lastAppliedMix = Float.NaN
        dryEnvSq = 0f
        wetEnvSq = 0f
        smoothedMakeup = 1.0f
        AudioUnitSetParameter(unit, PARAM_WET_DRY_MIX_PERCENT, kAudioUnitScope_Global, 0u, 0f, 0u)
        AudioUnitReset(unit, kAudioUnitScope_Global, 0u)
        needsReset = false
    }

    /**
     * Processes interleaved float32 PCM in-place using native Apple Neural Engine suppression.
     * Returns true if handled (including zero-cost bypass at `vocalLevel == 1f`), or false if the
     * AudioUnit failed and the caller should seamlessly fall back to [VocalRemovalDsp].
     */
    fun processInPlace(
        interleaved: FloatArray,
        frames: Int,
        targetVocalLevel: Float,
    ): Boolean {
        if (failed || frames !in 1..maxFrames || interleaved.size < frames * channels) return false
        val clampedTarget = targetVocalLevel.coerceIn(0f, 1f)
        val wantBypass = clampedTarget >= 0.998f
        if (wantBypass && smoothedVocalLevel >= 0.995f && wetBlend <= 0.001f) {
            smoothedVocalLevel = 1f
            wetBlend = 0f
            smoothedMakeup = 1f
            needsReset = true
            return true
        }
        if (needsReset) {
            reset()
        }

        // Advance smoothed vocal level for this buffer and update native suppression mix (-100..0).
        val blockAlpha = (1f - (1f - levelSmoothStep).coerceIn(0f, 1f).let { powApprox(it, frames) }).coerceIn(0.05f, 1f)
        smoothedVocalLevel += (clampedTarget - smoothedVocalLevel) * blockAlpha
        if (wantBypass && smoothedVocalLevel > 0.997f) smoothedVocalLevel = 1f
        val desiredMix = -((1f - smoothedVocalLevel) * 100f).coerceIn(0f, 100f)
        if (lastAppliedMix.isNaN() || abs(desiredMix - lastAppliedMix) >= 0.2f) {
            val paramStatus =
                AudioUnitSetParameter(
                    unit,
                    PARAM_WET_DRY_MIX_PERCENT,
                    kAudioUnitScope_Global,
                    0u,
                    desiredMix,
                    0u,
                )
            if (paramStatus != 0) {
                failed = true
                return false
            }
            lastAppliedMix = desiredMix
        }

        // Copy dry interleaved samples into planar input buffers for AUSoundIsolation
        currentInputFrames = frames
        var dryBlockSumSq = 0f
        for (frame in 0 until frames) {
            val base = frame * channels
            for (ch in 0 until channels) {
                val sample = interleaved[base + ch]
                inputData[ch][frame] = sample
                dryBlockSumSq += sample * sample
            }
        }

        // Render natively suppressed audio via Apple Neural Engine
        memset(timestamp.ptr, 0, sizeOf<AudioTimeStamp>().toULong())
        timestamp.mSampleTime = renderTime.toDouble()
        timestamp.mFlags = kAudioTimeStampSampleTimeValid
        actionFlags.value = 0u
        renderBuffers.pointed.mNumberBuffers = channels.toUInt()
        for (ch in 0 until channels) {
            renderBuffers.pointed.mBuffers[ch].apply {
                mNumberChannels = 1u
                mData = outputData[ch]
                mDataByteSize = (frames * Float.SIZE_BYTES).toUInt()
            }
        }
        val status = AudioUnitRender(unit, actionFlags.ptr, timestamp.ptr, 0u, frames.toUInt(), renderBuffers)
        if (status != 0) {
            failed = true
            return false
        }
        renderTime += frames

        // Measure wet block RMS once lookahead latency has flushed, for transparent loudness matching
        val latency = reportedLatencyFrames
        val invSampleCount = 1f / (frames * channels).toFloat()
        val dryBlockMeanSq = dryBlockSumSq * invSampleCount
        val targetMakeup: Float
        if (warmupFrames >= latency) {
            var wetBlockSumSq = 0f
            for (frame in 0 until frames) {
                for (ch in 0 until channels) {
                    val sample = outputData[ch][frame]
                    wetBlockSumSq += sample * sample
                }
            }
            val wetBlockMeanSq = wetBlockSumSq * invSampleCount
            val envAlpha = (frames / (sampleRate * 0.160)).toFloat().coerceIn(0.02f, 0.35f)
            dryEnvSq += (dryBlockMeanSq - dryEnvSq) * envAlpha
            wetEnvSq += (wetBlockMeanSq - wetEnvSq) * envAlpha

            val reduction = (1f - smoothedVocalLevel).coerceIn(0f, 1f)
            val rawRatio =
                if (dryEnvSq > 1e-5f && wetEnvSq > 1e-6f) {
                    sqrt(dryEnvSq / wetEnvSq).coerceIn(1.0f, MAX_LOUDNESS_MAKEUP)
                } else {
                    1.0f
                }
            targetMakeup = 1f + (rawRatio - 1f) * reduction * 0.90f
        } else {
            targetMakeup = 1f
        }

        val blendStep = 1f / fadeFrames.toFloat()
        for (frame in 0 until frames) {
            val base = frame * channels
            if (warmupFrames < latency) {
                // Neural Engine internal lookahead is still filling: keep dry audio untouched (zero gap)
                warmupFrames++
                continue
            }

            if (wantBypass && smoothedVocalLevel >= 0.992f) {
                wetBlend = (wetBlend - blendStep).coerceAtLeast(0f)
            } else if (wetBlend < 1f) {
                wetBlend = (wetBlend + blendStep).coerceAtMost(1f)
            }
            smoothedMakeup += (targetMakeup - smoothedMakeup) * makeupSmoothStep

            val dryMix = 1f - wetBlend
            for (ch in 0 until channels) {
                val dry = interleaved[base + ch]
                val wet = outputData[ch][frame] * smoothedMakeup
                val mixed = dry * dryMix + wet * wetBlend
                interleaved[base + ch] = softClip(mixed)
            }
        }
        return true
    }

    internal fun provideInput(
        frames: Int,
        buffers: CPointer<AudioBufferList>,
    ): Int {
        if (frames !in 1..maxFrames || buffers.pointed.mNumberBuffers.toInt() != channels) return -50
        val available = minOf(frames, currentInputFrames)
        for (ch in 0 until channels) {
            val target = buffers.pointed.mBuffers[ch]
            val dst = target.mData?.reinterpret<FloatVar>()
            if (dst != null) {
                for (i in 0 until available) dst[i] = inputData[ch][i]
                for (i in available until frames) dst[i] = 0f
                target.mDataByteSize = (frames * Float.SIZE_BYTES).toUInt()
            } else {
                for (i in available until frames) inputData[ch][i] = 0f
                target.mData = inputData[ch]
                target.mDataByteSize = (frames * Float.SIZE_BYTES).toUInt()
            }
        }
        return 0
    }

    fun close() {
        AudioUnitUninitialize(unit)
        AudioComponentInstanceDispose(unit)
        reference.dispose()
        arena.clear()
    }

    private fun softClip(v: Float): Float {
        if (v > 0.90f) {
            return 0.90f + 0.095f * tanh(((v - 0.90f) / 0.095f).toDouble()).toFloat()
        }
        if (v < -0.90f) {
            return -0.90f - 0.095f * tanh(((-v - 0.90f) / 0.095f).toDouble()).toFloat()
        }
        return v
    }

    private fun powApprox(
        base: Float,
        exp: Int,
    ): Float {
        var result = 1f
        var b = base
        var e = exp
        while (e > 0) {
            if (e and 1 != 0) result *= b
            b *= b
            e = e ushr 1
        }
        return result
    }

    companion object {
        // FourCC 'vois' = kAudioUnitSubType_AUSoundIsolation (iOS 16+ / iPadOS 16+ / macOS 13+)
        private const val SUBTYPE_AU_SOUND_ISOLATION: UInt = 0x766F6973u
        private const val PARAM_WET_DRY_MIX_PERCENT: UInt = 0u
        private const val PARAM_SOUND_TO_ISOLATE: UInt = 1u
        private const val SOUND_TYPE_HIGH_QUALITY_VOICE: Float = 0f
        private const val SOUND_TYPE_VOICE: Float = 1f
        private const val PARAM_FLAG_CF_NAME_RELEASE: UInt = 16u
        private const val MAX_LOUDNESS_MAKEUP: Float = 1.85f

        private data class ParameterBounds(
            val min: Float,
            val max: Float,
        )

        private fun readParameterBounds(
            unit: AudioUnit,
            parameterId: UInt,
        ): ParameterBounds? =
            memScoped {
                val info = alloc<AudioUnitParameterInfo>()
                memset(info.ptr, 0, sizeOf<AudioUnitParameterInfo>().toULong())
                val size = alloc<UIntVar>()
                size.value = sizeOf<AudioUnitParameterInfo>().toUInt()
                val status =
                    AudioUnitGetProperty(
                        unit,
                        kAudioUnitProperty_ParameterInfo,
                        kAudioUnitScope_Global,
                        parameterId,
                        info.ptr,
                        size.ptr,
                    )
                if (status != 0) return@memScoped null
                if (info.flags and PARAM_FLAG_CF_NAME_RELEASE != 0u) {
                    info.cfNameString?.let { CFRelease(it) }
                }
                ParameterBounds(min = info.minValue, max = info.maxValue)
            }

        fun create(
            format: CPointer<AudioStreamBasicDescription>,
            maxFrames: Int,
        ): IosVocalIsolationAudioUnit? =
            create(
                sampleRate = format.pointed.mSampleRate,
                channels = format.pointed.mChannelsPerFrame.toInt(),
                maxFrames = maxFrames,
            )

        fun create(
            sampleRate: Double,
            channels: Int,
            maxFrames: Int,
        ): IosVocalIsolationAudioUnit? {
            if (channels !in 1..2 || maxFrames <= 0 || sampleRate <= 0.0) return null
            return memScoped {
                val description = alloc<AudioComponentDescription>()
                description.componentType = kAudioUnitType_Effect
                description.componentSubType = SUBTYPE_AU_SOUND_ISOLATION
                description.componentManufacturer = kAudioUnitManufacturer_Apple
                description.componentFlags = 0u
                description.componentFlagsMask = 0u
                val component = AudioComponentFindNext(null, description.ptr) ?: return@memScoped null
                val output = alloc<AudioComponentInstanceVar>()
                if (AudioComponentInstanceNew(component, output.ptr) != 0) return@memScoped null
                val unit = output.value ?: return@memScoped null

                // Only engage AUSoundIsolation when OS supports native vocal suppression (-100..0),
                // avoiding phase-cancellation artifacts on older iOS versions that only support 0..100.
                val mixBounds = readParameterBounds(unit, PARAM_WET_DRY_MIX_PERCENT)
                if (mixBounds == null || mixBounds.min > -95f) {
                    AudioComponentInstanceDispose(unit)
                    return@memScoped null
                }

                // Prefer Apple's High-Quality Neural Engine voice model (0f) when supported (iOS 18+ / iOS 26).
                val soundBounds = readParameterBounds(unit, PARAM_SOUND_TO_ISOLATE)
                val highQuality =
                    soundBounds != null &&
                        soundBounds.min <= SOUND_TYPE_HIGH_QUALITY_VOICE &&
                        soundBounds.max >= SOUND_TYPE_HIGH_QUALITY_VOICE
                val soundSelector = if (highQuality) SOUND_TYPE_HIGH_QUALITY_VOICE else SOUND_TYPE_VOICE
                AudioUnitSetParameter(unit, PARAM_SOUND_TO_ISOLATE, kAudioUnitScope_Global, 0u, soundSelector, 0u)
                AudioUnitSetParameter(unit, PARAM_WET_DRY_MIX_PERCENT, kAudioUnitScope_Global, 0u, 0f, 0u)

                val unitFormat = alloc<AudioStreamBasicDescription>()
                unitFormat.mSampleRate = sampleRate
                unitFormat.mFormatID = kAudioFormatLinearPCM
                unitFormat.mFormatFlags = kAudioFormatFlagIsFloat or kAudioFormatFlagIsPacked or kAudioFormatFlagIsNonInterleaved
                unitFormat.mBytesPerPacket = Float.SIZE_BYTES.toUInt()
                unitFormat.mFramesPerPacket = 1u
                unitFormat.mBytesPerFrame = Float.SIZE_BYTES.toUInt()
                unitFormat.mChannelsPerFrame = channels.toUInt()
                unitFormat.mBitsPerChannel = 32u
                unitFormat.mReserved = 0u

                val maximum = alloc<UIntVar>()
                maximum.value = maxFrames.toUInt()

                if (AudioUnitSetProperty(
                        unit,
                        kAudioUnitProperty_StreamFormat,
                        kAudioUnitScope_Input,
                        0u,
                        unitFormat.ptr,
                        sizeOf<AudioStreamBasicDescription>().toUInt(),
                    ) != 0 ||
                    AudioUnitSetProperty(
                        unit,
                        kAudioUnitProperty_StreamFormat,
                        kAudioUnitScope_Output,
                        0u,
                        unitFormat.ptr,
                        sizeOf<AudioStreamBasicDescription>().toUInt(),
                    ) != 0 ||
                    AudioUnitSetProperty(
                        unit,
                        kAudioUnitProperty_MaximumFramesPerSlice,
                        kAudioUnitScope_Global,
                        0u,
                        maximum.ptr,
                        sizeOf<UIntVar>().toUInt(),
                    ) != 0
                ) {
                    AudioComponentInstanceDispose(unit)
                    return@memScoped null
                }

                // Create wrapper before wiring render callback so reference is valid.
                val processor =
                    IosVocalIsolationAudioUnit(
                        unit = unit,
                        sampleRate = sampleRate,
                        channels = channels,
                        maxFrames = maxFrames,
                        isHighQualityModel = highQuality,
                    )

                val callback = alloc<AURenderCallbackStruct>()
                callback.inputProc = staticCFunction(::readVocalIsolationInput)
                callback.inputProcRefCon = processor.reference.asCPointer()

                if (AudioUnitSetProperty(
                        unit,
                        kAudioUnitProperty_SetRenderCallback,
                        kAudioUnitScope_Input,
                        0u,
                        callback.ptr,
                        sizeOf<AURenderCallbackStruct>().toUInt(),
                    ) != 0 ||
                    AudioUnitInitialize(unit) != 0
                ) {
                    processor.close()
                    return@memScoped null
                }

                val latency = alloc<DoubleVar>()
                val latencySize = alloc<UIntVar>()
                latencySize.value = sizeOf<DoubleVar>().toUInt()
                val latencyStatus =
                    AudioUnitGetProperty(
                        unit,
                        kAudioUnitProperty_Latency,
                        kAudioUnitScope_Global,
                        0u,
                        latency.ptr,
                        latencySize.ptr,
                    )
                val computedLatencyFrames =
                    if (latencyStatus == 0 && latency.value.isFinite() && latency.value >= 0.0) {
                        (latency.value * sampleRate).roundToInt()
                    } else {
                        0
                    }
                processor.updateLatencyFrames(computedLatencyFrames)
                processor
            }
        }
    }

    internal fun updateLatencyFrames(frames: Int) {
        reportedLatencyFrames = frames.coerceIn(0, (sampleRate * 0.5).toInt())
    }
}

private fun readVocalIsolationInput(
    context: COpaquePointer?,
    actionFlags: CPointer<AudioUnitRenderActionFlagsVar>?,
    timestamp: CPointer<AudioTimeStamp>?,
    bus: UInt,
    frames: UInt,
    buffers: CPointer<AudioBufferList>?,
): Int {
    val processor = context?.asStableRef<IosVocalIsolationAudioUnit>()?.get() ?: return -50
    return processor.provideInput(frames.toInt(), buffers ?: return -50)
}
