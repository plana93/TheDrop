package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/03 Piano v5, J10: registrazione/persistenza pure per il fix del punto 14
 * (tetto silenzioso a 12 linee) e il nuovo stile linea del punto 15. Il
 * comportamento visivo — che oltre 12 linee si disegni davvero qualcosa in più, e
 * che ogni stile produca un path diverso — serve un `Canvas` reale, coperto da
 * `SkeletonUnlimitedLinesTest` sul device.
 */
class SkeletonFilterParamsTest {

    @Test
    fun `headLinesCount no longer caps below what the slider itself allows`() {
        val slider = SkeletonFilter().parameters["headLinesCount"] as FilterParameter.Slider
        // The silent cap (punto 14) was exactly this: max was 15 but only 12 targets
        // exist, so 13-15 did nothing. Any max is fine now since drawFromHeadMode
        // cycles instead of truncating — the only real requirement is that it's
        // comfortably above the 12-target set, so "more" is always reachable.
        assertTrue("headLinesCount max should clearly exceed the 12-keypoint target set", slider.max > 12f)
        assertEquals(5f, slider.value) // default unchanged
    }

    @Test
    fun `lineStyle registers with curve as the untouched default`() {
        val style = SkeletonFilter().parameters["lineStyle"] as FilterParameter.Choice
        assertEquals(SkeletonFilter.STYLE_CURVE, style.selectedIndex)
        assertEquals(listOf("Curva", "Retta", "Onda", "Spezzata"), style.options)
    }

    @Test
    fun `clone copies the chosen line style, not just the default`() {
        val original = SkeletonFilter()
        (original.parameters["lineStyle"] as FilterParameter.Choice).selectedIndex = SkeletonFilter.STYLE_WAVE

        val clone = original.clone()

        assertEquals(SkeletonFilter.STYLE_WAVE, (clone.parameters["lineStyle"] as FilterParameter.Choice).selectedIndex)
    }

    @Test
    fun `lineWidth allows genuinely thin values, not just the old 2px floor`() {
        // docs/03 Piano v7 K2 (punto 2): 2f was too coarse for a thin/elegant skeleton.
        val slider = SkeletonFilter().parameters["lineWidth"] as FilterParameter.Slider
        assertTrue("lineWidth min should go below the old 2px floor", slider.min < 2f)
        assertEquals(8f, slider.value) // default unchanged
    }
}
