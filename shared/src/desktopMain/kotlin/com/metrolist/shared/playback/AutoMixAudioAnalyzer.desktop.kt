package com.metrolist.shared.playback

actual suspend fun analyzeLocalAudioForAutoMix(
    songId: String,
    fileUrlOrPath: String,
    durationMs: Long,
): AutoMixTrackAnalysis? = null
