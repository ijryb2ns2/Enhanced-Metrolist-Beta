package com.metrolist.shared.ui.components

import com.metrolist.shared.ui.utils.AppDeviceType
import com.metrolist.shared.ui.utils.isAppleMobile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArtworkSmartBackdropTest {
    @Test
    fun analyzedHeadIsPlacedNearTheUpperCenterOfAWideCrop() {
        val metrics =
            ArtworkSmartMetrics(
                aspectRatio = 1f,
                headY = 0.30f,
                headConfidence = 0.9f,
                isAnalyzed = true,
            )
        val alignment =
            computeArtworkSmartCropAlignment(
                metrics = metrics,
                viewWidth = 1_600f,
                viewHeight = 900f,
            ) as ArtworkSmartAlignment
        val visibleYFraction = metrics.aspectRatio / (1_600f / 900f)
        val cropStart = (alignment.biasY + 1f) * 0.5f * (1f - visibleYFraction)

        assertEquals(0.40f, (metrics.headY - cropStart) / visibleYFraction, absoluteTolerance = 0.001f)
    }

    @Test
    fun analyzedMainSubjectIsCenteredWhenNoHeadCandidateIsReliable() {
        val metrics =
            ArtworkSmartMetrics(
                aspectRatio = 1f,
                focalY = 0.40f,
                isAnalyzed = true,
            )
        val alignment =
            computeArtworkSmartCropAlignment(
                metrics = metrics,
                viewWidth = 1_600f,
                viewHeight = 900f,
            ) as ArtworkSmartAlignment
        val visibleYFraction = metrics.aspectRatio / (1_600f / 900f)
        val cropStart = (alignment.biasY + 1f) * 0.5f * (1f - visibleYFraction)

        assertEquals(0.58f, (metrics.focalY - cropStart) / visibleYFraction, absoluteTolerance = 0.001f)
    }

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
    fun applePhoneBackdropPreservesTheArtworkTopEdgeInTallViewports() {
        val transform =
            computeArtworkAutoCenterTransform(
                focalX = 0.20f,
                focalY = 0.72f,
                imageAspectRatio = 1f,
                viewWidth = 390f,
                viewHeight = 844f,
                enabled = true,
                preserveTopEdge = true,
            )
        val topEdgeAfterTransform = 0.5f - 0.5f * transform.zoom + transform.panFractionY

        assertTrue(transform.zoom > 1.1f)
        assertEquals((transform.zoom - 1f) * 0.5f, transform.panFractionY, absoluteTolerance = 0.005f)
        assertEquals(0f, topEdgeAfterTransform, absoluteTolerance = 0.005f)
        assertEquals(
            transform.zoom,
            computeArtworkAutoCenterTransform(
                focalX = 0.20f,
                focalY = 0.5f,
                imageAspectRatio = 1f,
                viewWidth = 390f,
                viewHeight = 844f,
                enabled = true,
                preserveTopEdge = true,
            ).zoom,
            absoluteTolerance = 0.005f,
        )
    }

    @Test
    fun appleTabletBackdropPreservesTheArtworkTopEdgeInWideViewports() {
        val transform =
            computeArtworkAutoCenterTransform(
                focalX = 0.20f,
                focalY = 0.72f,
                imageAspectRatio = 1f,
                viewWidth = 1_366f,
                viewHeight = 1_024f,
                enabled = true,
                preserveTopEdge = true,
            )
        val topEdgeAfterTransform = 0.5f - 0.5f * transform.zoom + transform.panFractionY

        assertEquals(-1f, transform.biasY)
        assertTrue(transform.zoom > 1f)
        assertEquals(0f, topEdgeAfterTransform, absoluteTolerance = 0.005f)
    }

    @Test
    fun portraitArtworkCentersAFocalPointNearTheEdgeOfTheNaturalCrop() {
        val viewWidth = 390f
        val viewHeight = 844f
        val focalX = 0.20f
        val visibleXFraction = viewWidth / viewHeight
        val transform =
            computeArtworkAutoCenterTransform(
                focalX = focalX,
                focalY = 0.5f,
                imageAspectRatio = 1f,
                viewWidth = viewWidth,
                viewHeight = viewHeight,
                enabled = true,
            )

        val cropStart = (transform.biasX + 1f) * 0.5f * (1f - visibleXFraction)
        val focalXBeforeLayerTransform = (focalX - cropStart) / visibleXFraction
        val focalXAfterLayerTransform =
            0.5f + (focalXBeforeLayerTransform - 0.5f) * transform.zoom + transform.panFractionX

        assertTrue(transform.zoom > 1.1f)
        assertEquals(0.5f, focalXAfterLayerTransform, absoluteTolerance = 0.005f)
    }

    @Test
    fun appleMobileAppBackdropUsesALighterBlurAtTheDefaultSetting() {
        val iphone = backdropProfileFor(AppDeviceType.IPHONE, transparency = 0.8f, blurStrength = 0.2f)
        val ipad = backdropProfileFor(AppDeviceType.IPAD, transparency = 0.8f, blurStrength = 0.2f)

        assertTrue(AppDeviceType.IPHONE.isAppleMobile)
        assertTrue(AppDeviceType.IPAD.isAppleMobile)
        assertFalse(AppDeviceType.ANDROID.isAppleMobile)
        assertTrue(iphone.blurRadius.value < 2f)
        assertEquals(iphone.blurRadius, ipad.blurRadius)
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
