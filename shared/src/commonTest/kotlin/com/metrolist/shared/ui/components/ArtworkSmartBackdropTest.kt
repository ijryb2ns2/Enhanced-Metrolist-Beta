package com.metrolist.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArtworkSmartBackdropTest {
    @Test
    fun wideArtworkKeepsUpperPortraitDetailsInsideTheCrop() {
        val transform =
            computeArtworkAutoCenterTransform(
                focalX = 0.58f,
                focalY = 0.34f,
                imageAspectRatio = 1f,
                viewWidth = 1_600f,
                viewHeight = 1_000f,
                enabled = true,
            )

        assertEquals(-1f, transform.biasY)
        assertEquals(0f, transform.panFractionY)
        assertTrue(transform.zoom <= 1.12f)
    }

    @Test
    fun disabledAutoCenterLeavesTheArtworkUntransformed() {
        assertEquals(
            ArtworkAutoCenterTransform(),
            computeArtworkAutoCenterTransform(
                focalX = 0.68f,
                focalY = 0.32f,
                imageAspectRatio = 1f,
                viewWidth = 1_600f,
                viewHeight = 1_000f,
                enabled = false,
            ),
        )
    }
}
