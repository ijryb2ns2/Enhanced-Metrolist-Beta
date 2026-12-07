package com.metrolist.shared.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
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

    @Test
    fun portraitSafeCropProtectsTopHeadroomAgainstLowSkinCentroid() {
        val metrics =
            ArtworkSmartMetrics(
                aspectRatio = 1.5f,
                headX = 0.72f,
                headY = 0.65f,
                headConfidence = 0.85f,
                headTopY = 0.55f,
                subjectTopY = 0.06f,
                isAnalyzed = true,
            )
        val alignment =
            computeArtworkSmartCropAlignment(
                metrics = metrics,
                viewWidth = 1_200f,
                viewHeight = 520f,
                portraitSafe = true,
            ) as ArtworkSmartAlignment

        assertEquals(-1f, alignment.biasY, absoluteTolerance = 0.001f)
    }

    @Test
    fun portraitSafeCropTrimsEmptyCeilingWhileKeepingHeadroom() {
        val metrics =
            ArtworkSmartMetrics(
                aspectRatio = 1.5f,
                headY = 0.44f,
                headConfidence = 0.85f,
                headTopY = 0.38f,
                subjectTopY = 0.36f,
                isAnalyzed = true,
            )
        val alignment =
            computeArtworkSmartCropAlignment(
                metrics = metrics,
                viewWidth = 1_200f,
                viewHeight = 520f,
                portraitSafe = true,
            ) as ArtworkSmartAlignment
        val visibleY = metrics.aspectRatio / (1_200f / 520f)
        val cropStart = (alignment.biasY + 1f) * 0.5f * (1f - visibleY)

        assertTrue(cropStart > 0.15f)
        assertTrue(cropStart <= metrics.subjectTopY - 0.05f)
    }

    @Test
    fun portraitSafeSquareCropFollowsUpperSubjectHorizontally() {
        val metrics =
            ArtworkSmartMetrics(
                aspectRatio = 16f / 9f,
                focalX = 0.42f,
                upperFocalX = 0.78f,
                headConfidence = 0f,
                isAnalyzed = true,
            )
        val alignment =
            computeArtworkSmartCropAlignment(
                metrics = metrics,
                viewWidth = 400f,
                viewHeight = 400f,
                portraitSafe = true,
            ) as ArtworkSmartAlignment

        assertTrue(alignment.biasX > 0.7f)
    }
}
