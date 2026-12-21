package com.music.bitchord.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkPaletteTest {
    @Test
    fun grayscaleDoesNotAcquireTheDefaultRedHue() {
        assertEquals(0f, adaptedArtworkSaturation(0f, minimum = 0.20f, maximum = 0.62f), 0f)
        assertEquals(0f, adaptedArtworkSaturation(0f, minimum = 0.55f, maximum = 1f), 0f)
    }

    @Test
    fun nearlyNeutralArtworkKeepsItsSubtleSaturation() {
        assertEquals(0.08f, adaptedArtworkSaturation(0.08f, minimum = 0.20f, maximum = 0.62f), 0f)
    }

    @Test
    fun genuinelyChromaticArtworkIsStillStrengthenedAndCapped() {
        assertEquals(0.55f, adaptedArtworkSaturation(0.25f, minimum = 0.55f, maximum = 1f), 0f)
        assertEquals(0.62f, adaptedArtworkSaturation(0.90f, minimum = 0.20f, maximum = 0.62f), 0f)
    }

    @Test
    fun neutralDominantWithVividAccentUsesVibrantForSurface() {
        val black = Color(0xFF050505)
        val netflixRed = Color(0xFFE50914)
        assertEquals(netflixRed, resolveSurfaceSeed(dominant = black, vibrant = netflixRed))
    }

    @Test
    fun monochromeArtworkKeepsNeutralSurface() {
        val black = Color(0xFF0A0A0A)
        val gray = Color(0xFF8A8A8A)
        assertEquals(black, resolveSurfaceSeed(dominant = black, vibrant = gray))
    }

    @Test
    fun chromaticDominantIsPreservedOverVibrant() {
        val orange = Color(0xFFE88D3F)
        val blue = Color(0xFF2196F3)
        assertEquals(orange, resolveSurfaceSeed(dominant = orange, vibrant = blue))
    }
}
