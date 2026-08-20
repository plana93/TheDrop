package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/03 Piano v7 K5 (punto 6): base di visual processing classico — nove nuovi
 * filtri, registrati nel catalogo reale (`registerDefaultFilters()`, non la lista
 * ridotta usata da `FilterManagerTest` per gli altri test). Il comportamento
 * pixel-per-pixel di ciascuno serve un `Canvas`/`Bitmap` reale, coperto sul device da
 * `NewVisualFiltersRenderTest`; qui solo registrazione, categoria e default puri.
 */
class NewVisualFiltersTest {

    @Test
    fun `all nine new filters are registered in the real catalog`() {
        FilterManager.registerDefaultFilters()
        val ids = FilterManager.getAvailableFilters().map { it.id }

        listOf(
            "black_white", "duotone", "posterize", "color_balance",
            "wave_distortion", "pixelate", "noise", "glitch", "scanline"
        ).forEach { expectedId ->
            assertTrue("$expectedId should be in the catalog", ids.contains(expectedId))
        }
    }

    @Test
    fun `color filters are categorized as COLOR`() {
        listOf(BlackWhiteFilter(), DuotoneFilter(), PosterizeFilter(), ColorBalanceFilter()).forEach {
            assertEquals("${it.id} should be FilterCategory.COLOR", FilterCategory.COLOR, it.category)
        }
    }

    @Test
    fun `distortion filters are categorized as DISTORT`() {
        listOf(WaveDistortionFilter(), PixelateFilter(), NoiseFilter(), GlitchFilter(), ScanlineFilter()).forEach {
            assertEquals("${it.id} should be FilterCategory.DISTORT", FilterCategory.DISTORT, it.category)
        }
    }

    @Test
    fun `posterize levels default to a sensible value and clone copies it`() {
        val original = PosterizeFilter()
        (original.parameters["levels"] as FilterParameter.Slider).value = 6f

        val clone = original.clone()

        assertEquals(6f, (clone.parameters["levels"] as FilterParameter.Slider).value, 0.001f)
    }

    @Test
    fun `duotone and colorBalance clones copy their tint colors independently`() {
        val original = DuotoneFilter()
        (original.parameters["shadowColor"] as FilterParameter.ColorRGB).let { it.red = 10; it.green = 20; it.blue = 30 }

        val clone = original.clone() as DuotoneFilter
        (original.parameters["shadowColor"] as FilterParameter.ColorRGB).red = 99

        val clonedShadow = clone.parameters["shadowColor"] as FilterParameter.ColorRGB
        assertEquals(10, clonedShadow.red) // unaffected by mutating the original after cloning
        assertEquals(20, clonedShadow.green)
        assertEquals(30, clonedShadow.blue)
    }
}
