/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.screens

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArtistHeroFramingTest {
    @Test
    fun fitsWidePhotosOnlyWhenPhoneFramingIsEnabled() {
        assertTrue(shouldFitArtistHeroLandscape(preserveLandscapePhoto = true, aspectRatio = 16f / 9f))
        assertFalse(shouldFitArtistHeroLandscape(preserveLandscapePhoto = false, aspectRatio = 16f / 9f))
        assertFalse(shouldFitArtistHeroLandscape(preserveLandscapePhoto = true, aspectRatio = 1f))
        assertFalse(shouldFitArtistHeroLandscape(preserveLandscapePhoto = true, aspectRatio = 0.75f))
        assertFalse(shouldFitArtistHeroLandscape(preserveLandscapePhoto = true, aspectRatio = null))
        assertFalse(shouldFitArtistHeroLandscape(preserveLandscapePhoto = true, aspectRatio = Float.NaN))
    }
}
