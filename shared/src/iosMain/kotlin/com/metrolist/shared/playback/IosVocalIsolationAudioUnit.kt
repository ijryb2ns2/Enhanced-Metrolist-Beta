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
import platform.AudioToolbox.AudioUnitRender
import platform.AudioToolbox.AudioUnitRenderActionFlagsVar
import platform.AudioToolbox.AudioUnitReset
import platform.AudioToolbox.AudioUnitSetParameter
import platform.AudioToolbox.AudioUnitSetProperty
import platform.AudioToolbox.AudioUnitUninitialize
import platform.AudioToolbox.kAudioUnitManufacturer_Apple
import platform.AudioToolbox.kAudioUnitProperty_Latency
import platform.AudioToolbox.kAudioUnitProperty_MaximumFramesPerSlice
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
import platform.posix.memset
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Real-time Neural Engine vocal attenuation powered by Apple's built-in AUSoundIsolation
 * Audio Unit (kAudioUnitSubType_AUSoundIsolation = 'vois', available on iOS 16+ / iPadOS 16+).
 *
 * Runs AUSoundIsolation at 100% voice isolation to extract the vocal stem V at latency L,
 * aligns the dry input stream via a zero-allocation ring buffer of exact length L frames,
 * and outputs `Orig_delayed - (1 - vocalLevel) * V` for smooth, click-free Apple Music Sing
 * vocal volume control (0%..100%) with zero model downloads.
 */
internal class IosVocalIsolationAudioUnit private constructor(
    private val unit: AudioUnit,
    private val sampleRate: Double,
    private val channels: Int,
    private val maxFrames: Int,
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

    private var latencyFrames = 0
    private var delayCapacity = 1
    private var delayRing = FloatArray(channels)
    private var delayWritePos = 0
    private var delayFilled = 0
    private var currentInputFrames = 0
    private var renderTime = 0L
    private var needsReset = true
    private var smoothedVocalLevel = 1.0f
    private var activationRamp = 0.0f
    var failed = false
        private set

    private fun configureDelayRing(reportedLatencyFrames: Int) {
        latencyFrames = reportedLatencyFrames.coerceIn(0, (sampleRate * 0.5).toInt())
        delayCapacity = (latencyFrames + maxFrames + 16).coerceAtLeast(16)
        delayRing = FloatArray(delayCapacity * channels)
        delayWritePos = 0
        delayFilled = 0
    }

    fun reset() {
        renderTime = 0L
        delayWritePos = 0
        delayFilled = 0
        delayRing.fill(0f)
        activationRamp = 0f
        smoothedVocalLevel = 1.0f
        AudioUnitReset(unit, kAudioUnitScope_Global, 0u)
        needsReset = false
    }

    /**
     * Processes interleaved float32 PCM in-place.
     * Returns true if handled (including zero-cost bypass at vocalLevel == 1f), or false if the
     * AudioUnit failed and caller should seamlessly fall back to Band-Protected Mid-Side DSP.
     */
    fun processInPlace(
        interleaved: FloatArray,
        frames: Int,
        targetVocalLevel: Float,
    ): Boolean {
        if (failed || frames !in 1..maxFrames || interleaved.size < frames * channels) return false
        val clampedTarget = targetVocalLevel.coerceIn(0f, 1f)
        if (clampedTarget >= 0.998f && smoothedVocalLevel >= 0.998f) {
            smoothedVocalLevel = 1f
            needsReset = true
            return true
        }
        if (needsReset) {
            reset()
        }

        // Copy dry interleaved samples into planar input buffers for AUSoundIsolation
        currentInputFrames = frames
        for (frame in 0 until frames) {
            val base = frame * channels
            for (ch in 0 until channels) {
                inputData[ch][frame] = interleaved[base + ch]
            }
        }

        // Render isolated vocal stem V via Apple Neural Engine AudioUnit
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

        // Delay-compensated dry/wet vocal subtraction with smooth click-free ramping
        val smoothStep = (1.0 / (sampleRate * 0.020)).toFloat().coerceIn(0.0002f, 0.05f)
        val rampStep = (1.0 / (sampleRate * 0.045)).toFloat().coerceIn(0.0001f, 0.05f)
        val cap = delayCapacity

        for (frame in 0 until frames) {
            val base = frame * channels
            // Push dry frame into ring buffer
            val writeBase = delayWritePos * channels
            for (ch in 0 until channels) {
                delayRing[writeBase + ch] = interleaved[base + ch]
            }
            delayWritePos++
            if (delayWritePos >= cap) delayWritePos = 0

            val ready = delayFilled >= latencyFrames
            if (!ready) delayFilled++

            smoothedVocalLevel += (clampedTarget - smoothedVocalLevel) * smoothStep
            if (ready && activationRamp < 1f) {
                activationRamp = (activationRamp + rampStep).coerceAtMost(1f)
            }

            if (ready) {
                var readPos = delayWritePos - 1 - latencyFrames
                if (readPos < 0) readPos += cap
                val readBase = readPos * channels
                val effectiveReduction = ((1f - smoothedVocalLevel) * activationRamp).coerceIn(0f, 1f)
                for (ch in 0 until channels) {
                    val orig = delayRing[readBase + ch]
                    val vocal = outputData[ch][frame]
                    val mixed = orig - effectiveReduction * vocal
                    interleaved[base + ch] =
                        if (mixed > 0.96f || mixed < -0.96f) tanh(mixed.toDouble()).toFloat() else mixed
                }
            }
            // While initial latency ring fills (~76-132ms on first activation), pass dry audio untouched
            // so there is zero silent gap or pop when the user first taps Karaoke!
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

    companion object {
        // FourCC 'vois' = kAudioUnitSubType_AUSoundIsolation (iOS 16+ / iPadOS 16+ / macOS 13+)
        private const val SUBTYPE_AU_SOUND_ISOLATION: UInt = 0x766F6973u
        private const val PARAM_WET_DRY_MIX_PERCENT: UInt = 0u

        fun create(
            format: CPointer<AudioStreamBasicDescription>,
            maxFrames: Int,
        ): IosVocalIsolationAudioUnit? {
            val channels = format.pointed.mChannelsPerFrame.toInt()
            val sampleRate = format.pointed.mSampleRate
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
                val processor = IosVocalIsolationAudioUnit(unit, sampleRate, channels, maxFrames)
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

                val callback = alloc<AURenderCallbackStruct>()
                callback.inputProc = staticCFunction(::readVocalIsolationInput)
                callback.inputProcRefCon = processor.reference.asCPointer()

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
                    ) != 0 ||
                    AudioUnitSetProperty(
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

                // Set 100% voice isolation so AudioUnitRender outputs the pure isolated vocal stem V.
                AudioUnitSetParameter(unit, PARAM_WET_DRY_MIX_PERCENT, kAudioUnitScope_Global, 0u, 100f, 0u)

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
                val latencyFrames =
                    if (latencyStatus == 0 && latency.value.isFinite() && latency.value >= 0.0) {
                        (latency.value * sampleRate).roundToInt()
                    } else {
                        0
                    }
                processor.configureDelayRing(latencyFrames)
                processor
            }
        }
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
