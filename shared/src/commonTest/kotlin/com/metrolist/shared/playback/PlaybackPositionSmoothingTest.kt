/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackPositionSmoothingTest {
    @Test
    fun suppressesSmallSampleCorrectionsButKeepsSeeks() {
        assertEquals(1_100L, smoothPlaybackPosition(1_100L, 1_050L, backwardSeek = false))
        assertEquals(1_050L, smoothPlaybackPosition(1_100L, 1_050L, backwardSeek = true))
        assertEquals(500L, smoothPlaybackPosition(1_100L, 500L, backwardSeek = false))
        assertEquals(1_200L, smoothPlaybackPosition(1_100L, 1_200L, backwardSeek = false))
    }
}
