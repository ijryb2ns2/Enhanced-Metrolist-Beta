package com.metrolist.desktop.state.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class DesktopAutoMixTransitionTest {
    @Test
    fun plannedStartOffsetIsIncludedWhenTheIncomingDeckStartsRendering() {
        val clock = DesktopCrossfadeClock(lastPositionMs = 110_000L, durationMs = 10_000L, initialElapsedMs = 4_000L)

        assertEquals(0.4f, clock.sample(110_000L, speed = 1f, playing = true, ended = false), 0.001f)
        assertEquals(0.5f, clock.sample(111_000L, speed = 1f, playing = true, ended = false), 0.001f)
    }
}
