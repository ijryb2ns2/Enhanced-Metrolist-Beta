package com.metrolist.shared.playback.sponsorblock

import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf

suspend fun observeSponsorBlockSkipping(
    currentSong: StateFlow<SongItem?>,
    currentPosition: StateFlow<Long>,
    duration: StateFlow<Long>,
    isPlaying: StateFlow<Boolean>,
    enabled: Flow<Boolean>,
    canSeek: () -> Boolean,
    seekTo: (Long) -> Unit,
    onSkipped: () -> Unit,
    client: SponsorBlockClient = SponsorBlockClient.shared,
    musicOfftopicEnabled: Flow<Boolean> = flowOf(false),
) {
    combine(currentSong, enabled, musicOfftopicEnabled) { song, podcastsActive, musicActive ->
        Triple(song, podcastsActive, musicActive)
    }.distinctUntilChanged()
        .collectLatest { (song, podcastsActive, musicActive) ->
            val segments = client.segments(song, podcastsEnabled = podcastsActive, musicOfftopicEnabled = musicActive)
            if (segments.isEmpty()) return@collectLatest
            var pendingTarget: Long? = null
            combine(currentPosition, isPlaying) { position, playing -> position to playing }.collect { (position, playing) ->
                val liveSong = currentSong.value
                if (liveSong != song || activeSponsorBlockCategories(liveSong, podcastsActive, musicActive).isEmpty()) return@collect
                val target = segments.skipTarget(position, duration.value)
                if (target == null) pendingTarget = null
                if (playing && canSeek() && target != null && target != pendingTarget) {
                    pendingTarget = target
                    seekTo(target)
                    onSkipped()
                }
            }
        }
}
