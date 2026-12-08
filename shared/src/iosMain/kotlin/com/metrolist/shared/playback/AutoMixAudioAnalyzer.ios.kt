package com.metrolist.shared.playback

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderStatusReading
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeAudio
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.tracksWithMediaType
import platform.CoreAudioTypes.kAudioFormatLinearPCM
import platform.CoreFoundation.CFRelease
import platform.CoreMedia.CMBlockBufferCopyDataBytes
import platform.CoreMedia.CMBlockBufferGetDataLength
import platform.CoreMedia.CMSampleBufferGetDataBuffer
import platform.Foundation.NSURL

private const val AUTOMIX_ANALYSIS_SAMPLE_RATE = 11_025
private const val AUTOMIX_MAX_SAMPLES = AUTOMIX_ANALYSIS_SAMPLE_RATE * 600 // cap at 10 minutes

@OptIn(ExperimentalForeignApi::class)
actual suspend fun analyzeLocalAudioForAutoMix(
    songId: String,
    fileUrlOrPath: String,
    durationMs: Long,
): AutoMixTrackAnalysis? =
    withContext(Dispatchers.Default) {
        val url =
            NSURL.URLWithString(fileUrlOrPath)?.takeIf { it.isFileURL() }
                ?: fileUrlOrPath.takeIf { it.startsWith("/") }?.let(NSURL::fileURLWithPath)
                ?: return@withContext null
        val asset = AVURLAsset(uRL = url, options = null)
        val track = asset.tracksWithMediaType(AVMediaTypeAudio).firstOrNull() as? AVAssetTrack ?: return@withContext null
        val reader = AVAssetReader(asset = asset, error = null)
        val output =
            AVAssetReaderTrackOutput(
                track = track,
                outputSettings =
                    mapOf(
                        "AVFormatIDKey" to kAudioFormatLinearPCM,
                        "AVSampleRateKey" to AUTOMIX_ANALYSIS_SAMPLE_RATE,
                        "AVNumberOfChannelsKey" to 1,
                        "AVLinearPCMBitDepthKey" to 16,
                        "AVLinearPCMIsBigEndianKey" to false,
                        "AVLinearPCMIsFloatKey" to false,
                        "AVLinearPCMIsNonInterleaved" to false,
                    ),
            )
        if (!reader.canAddOutput(output)) return@withContext null
        reader.addOutput(output)
        if (!reader.startReading()) return@withContext null

        val estimatedSamples =
            ((durationMs.coerceIn(15_000L, 600_000L) / 1000.0) * AUTOMIX_ANALYSIS_SAMPLE_RATE)
                .toInt()
                .coerceAtMost(AUTOMIX_MAX_SAMPLES)
        var buffer = FloatArray(estimatedSamples.coerceAtLeast(AUTOMIX_ANALYSIS_SAMPLE_RATE * 15))
        var scratchBytes = ByteArray(0)
        var sampleCount = 0

        try {
            while (reader.status == AVAssetReaderStatusReading && sampleCount < AUTOMIX_MAX_SAMPLES) {
                currentCoroutineContext().ensureActive()
                val sampleBuffer = output.copyNextSampleBuffer() ?: break
                try {
                    val blockBuffer = CMSampleBufferGetDataBuffer(sampleBuffer) ?: continue
                    val dataLength = CMBlockBufferGetDataLength(blockBuffer).toInt()
                    if (dataLength <= 0) continue
                    if (dataLength > scratchBytes.size) {
                        scratchBytes = ByteArray(dataLength)
                    }
                    val copyStatus =
                        scratchBytes.usePinned { pinned ->
                            CMBlockBufferCopyDataBytes(blockBuffer, 0uL, dataLength.toULong(), pinned.addressOf(0))
                        }
                    if (copyStatus != 0) continue
                    val frameCount = dataLength / 2
                    val needed = minOf(sampleCount + frameCount, AUTOMIX_MAX_SAMPLES)
                    if (needed > buffer.size) {
                        val grown = FloatArray(minOf(maxOf(buffer.size * 2, needed), AUTOMIX_MAX_SAMPLES))
                        buffer.copyInto(grown, 0, 0, sampleCount)
                        buffer = grown
                    }
                    var idx = 0
                    while (idx < frameCount && sampleCount < AUTOMIX_MAX_SAMPLES) {
                        val low = scratchBytes[idx * 2].toUByte().toInt()
                        val high = scratchBytes[idx * 2 + 1].toUByte().toInt()
                        buffer[sampleCount++] = ((low + high * 256).toShort().toInt() / 32768f)
                        idx++
                    }
                } finally {
                    CFRelease(sampleBuffer)
                }
            }
        } finally {
            reader.cancelReading()
        }

        if (sampleCount < AUTOMIX_ANALYSIS_SAMPLE_RATE) return@withContext null
        val trimmed = if (sampleCount == buffer.size) buffer else buffer.copyOf(sampleCount)
        val decodedDurationMs = (sampleCount.toLong() * 1000L / AUTOMIX_ANALYSIS_SAMPLE_RATE).coerceAtLeast(durationMs)
        analyzePcmForAutoMix(
            songId = songId,
            monoSamples = trimmed,
            sampleRate = AUTOMIX_ANALYSIS_SAMPLE_RATE,
            durationMs = decodedDurationMs,
        ).also(AutoMixTransitionStore::cacheAnalysis)
    }
