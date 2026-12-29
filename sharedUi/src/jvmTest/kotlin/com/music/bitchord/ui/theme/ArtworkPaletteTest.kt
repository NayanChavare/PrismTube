package com.music.bitchord.ui.theme

import androidx.compose.ui.graphics.Color
import com.music.bitchord.ui.graphics.Swatch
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

    @Test
    fun nearBlackTintedDominantFallsBackToVividBrandAccent() {
        val tintedBlack = Color(0xFF12100E) // ~L=0.06, S=0.125 (compression-tinted black)
        val brandBlue = Color(0xFF1E88E5)
        assertEquals(brandBlue, resolveSurfaceSeed(dominant = tintedBlack, vibrant = brandBlue))
    }

    @Test
    fun deepSaturatedDominantIsPreserved() {
        val deepOcean = Color(0xFF0A2444) // high saturation dark blue (e.g. Billie Eilish)
        val cyanAccent = Color(0xFF29B6F6)
        assertEquals(deepOcean, resolveSurfaceSeed(dominant = deepOcean, vibrant = cyanAccent))
    }

    @Test
    fun tinyNeonSpeckDoesNotBeatRealBrandColor() {
        val speck = Swatch(rgb = 0xFFFF00FF.toInt(), population = 10)
        val brand = Swatch(rgb = 0xFF2D76D2.toInt(), population = 800)
        val bg = Swatch(rgb = 0xFF101010.toInt(), population = 4000)
        assertEquals(brand.rgb, pickAccentRgb(filtered = listOf(speck, brand), all = listOf(bg, speck, brand)))
    }

    @Test
    fun nearBlackHslNoiseDoesNotBeatReadableAccent() {
        val nearBlackNoise = Swatch(rgb = 0xFF080000.toInt(), population = 1000) // L~0.015, S=1.0
        val tealBrand = Swatch(rgb = 0xFF26A69A.toInt(), population = 600)
        assertEquals(tealBrand.rgb, pickAccentRgb(filtered = emptyList(), all = listOf(nearBlackNoise, tealBrand)))
    }

    @Test
    fun coolWhiteBackdropWithRedBrandUsesRedForSurface() {
        // MKBHD-style avatar: pale cool-blue studio backdrop (#E8F0F8 has HSL S=0.54 but chroma=0.063!)
        val studioBackdrop = Color(0xFFE8F0F8)
        val mkbhdRed = Color(0xFFE53935)
        assertEquals(mkbhdRed, resolveSurfaceSeed(dominant = studioBackdrop, vibrant = mkbhdRed))
    }

    @Test
    fun pastelBlueWallWithStrongRedAccentUsesRedForSurface() {
        // Even slightly bluer backdrop (#D6E4F2, chroma=0.11) should still yield to strong brand red.
        val coolWall = Color(0xFFD6E4F2)
        val brandRed = Color(0xFFF15A4B)
        assertEquals(brandRed, resolveSurfaceSeed(dominant = coolWall, vibrant = brandRed))
    }
}
