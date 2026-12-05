package com.metrolist.android.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMixTransitionStartTest {
    @Test
    fun scheduledMixStartsAtItsPlannedCueRatherThanAtDurationMinusFade() {
        assertFalse(shouldStartScheduledMix(positionMs = 209_999L))
        assertTrue(shouldStartScheduledMix(positionMs = 210_000L))
    }

    @Test
    fun unscheduledCrossfadeRetainsTheConfiguredFadeWindow() {
        assertTrue(shouldStartUnscheduledCrossfade(positionMs = 235_000L))
        assertFalse(shouldStartUnscheduledCrossfade(positionMs = 234_999L))
    }

    @Test
    fun scheduledCueStartsFinePlaybackSamplingJustBeforeItsBoundary() {
        assertEquals(
            100L,
            playbackPollIntervalMs(
                fineProgressActive = false,
                positionMs = 208_900L,
                durationMs = 240_000L,
                playbackSpeed = 1f,
                crossfadeEnabled = true,
                crossfadeDurationMs = 5_000L,
                scheduledStartPositionMs = 210_000L,
            ),
        )
        assertEquals(
            1_000L,
            playbackPollIntervalMs(
                fineProgressActive = false,
                positionMs = 208_899L,
                durationMs = 240_000L,
                playbackSpeed = 1f,
                crossfadeEnabled = true,
                crossfadeDurationMs = 5_000L,
                scheduledStartPositionMs = 210_000L,
            ),
        )
    }

    private fun shouldStartScheduledMix(positionMs: Long): Boolean =
        shouldStartAndroidCrossfade(
            playbackPositionMs = positionMs,
            durationMs = 240_000L,
            crossfadeDurationMs = 12_000L,
            isPlaying = true,
            crossfadeEnabled = true,
            isCrossfading = false,
            repeatMode = Player.REPEAT_MODE_OFF,
            isGapless = false,
            stopAfterCurrentSong = false,
            scheduledStartPositionMs = 210_000L,
        )

    private fun shouldStartUnscheduledCrossfade(positionMs: Long): Boolean =
        shouldStartAndroidCrossfade(
            playbackPositionMs = positionMs,
            durationMs = 240_000L,
            crossfadeDurationMs = 5_000L,
            isPlaying = true,
            crossfadeEnabled = true,
            isCrossfading = false,
            repeatMode = Player.REPEAT_MODE_OFF,
            isGapless = false,
            stopAfterCurrentSong = false,
        )
}
