/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.components

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VocalControlSliderMathTest {
    @Test
    fun snapVocalLevelEndpointsClampsAndSnapsNearBounds() {
        assertEquals(0f, snapVocalLevelEndpoints(-0.25f))
        assertEquals(0f, snapVocalLevelEndpoints(0f))
        assertEquals(0f, snapVocalLevelEndpoints(0.029f))
        assertEquals(0.5f, snapVocalLevelEndpoints(0.5f))
        assertEquals(1f, snapVocalLevelEndpoints(0.971f))
        assertEquals(1f, snapVocalLevelEndpoints(1f))
        assertEquals(1f, snapVocalLevelEndpoints(1.4f))
    }

    @Test
    fun computeVocalLevelFromYMapsTopToFullAndBottomToZero() {
        val height = 200f
        assertEquals(1f, computeVocalLevelFromY(0f, height))
        assertEquals(1f, computeVocalLevelFromY(-30f, height))
        assertEquals(1f, computeVocalLevelFromY(5f, height))
        assertTrue(abs(computeVocalLevelFromY(100f, height) - 0.5f) < 0.001f)
        assertTrue(abs(computeVocalLevelFromY(50f, height) - 0.75f) < 0.001f)
        assertEquals(0f, computeVocalLevelFromY(195f, height))
        assertEquals(0f, computeVocalLevelFromY(200f, height))
        assertEquals(0f, computeVocalLevelFromY(260f, height))
    }

    @Test
    fun computeVocalLevelFromYGuardsNonPositiveHeight() {
        assertEquals(1f, computeVocalLevelFromY(0f, 0f))
        assertEquals(0f, computeVocalLevelFromY(10f, -5f))
    }

    @Test
    fun computeRelativeVocalLevelTracksRootCoordinatesWithoutExpansionDrift() {
        val trackHeight = 200f
        // Dragging finger upward in root coordinates (currentRootY < startRootY) raises vocals.
        assertTrue(
            abs(
                computeRelativeVocalLevel(
                    startLevel = 0.2f,
                    startRootY = 500f,
                    currentRootY = 400f,
                    trackHeightPx = trackHeight,
                ) - 0.7f,
            ) < 0.001f,
        )
        // Dragging finger downward lowers vocals and snaps cleanly to 0%.
        assertEquals(
            0f,
            computeRelativeVocalLevel(
                startLevel = 0.4f,
                startRootY = 500f,
                currentRootY = 576f,
                trackHeightPx = trackHeight,
            ),
        )
        // Holding finger stationary in root coordinates preserves exact level even while pill resizes.
        assertEquals(
            0.35f,
            computeRelativeVocalLevel(
                startLevel = 0.35f,
                startRootY = 480f,
                currentRootY = 480f,
                trackHeightPx = trackHeight,
            ),
        )
    }
}
