package com.metrolist.shared.playback

expect suspend fun analyzeLocalAudioForAutoMix(
    songId: String,
    fileUrlOrPath: String,
    durationMs: Long,
): AutoMixTrackAnalysis?
