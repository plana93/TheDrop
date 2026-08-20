package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * docs/03 Piano v5, J9 (punto 11): zone ROI predefinite per i filtri AI, opt-in via
 * `AdaptiveFilter.registerRoiZoneParameters()`. `roiClipRect()` itself needs a real
 * `Canvas`/`Bitmap` to prove the clip actually restricts drawing (JVM unit test stubs
 * throw even under `returnDefaultValues`, same limitation as `FilterManagerTest`'s
 * note on `applyFilters()`) — that's covered on-device by `FilterRoiZoneTest`. This
 * file only covers the pure registration/persistence side.
 */
class RoiZoneTest {

    @Test
    fun `pose-requiring filters register roiZone defaulting to the full frame`() {
        listOf(SkeletonFilter(), GlowDotsFilter(), UrbanBoxesFilter()).forEach { filter ->
            val zone = filter.parameters["roiZone"] as? FilterParameter.Choice
            assertTrue("${filter.id} must register a roiZone Choice", zone != null)
            assertEquals(RoiZone.FULL, zone!!.selectedIndex)
            assertEquals(listOf("Intero frame", "Metà sinistra", "Metà destra", "Rettangolo"), zone.options)
            listOf("roiRectX", "roiRectY", "roiRectW", "roiRectH").forEach { key ->
                assertTrue("${filter.id} must register $key", filter.parameters[key] is FilterParameter.Slider)
            }
        }
    }

    @Test
    fun `filters that do not require pose stay free of roi clutter`() {
        listOf(ColorAdjustmentFilter(), PixelSortFilter(), GlyphFieldFilter()).forEach { filter ->
            assertNull("${filter.id} is not pose-driven, must not carry an ROI selector", filter.parameters["roiZone"])
        }
    }

    @Test
    fun `clone copies the selected roi zone and rect, not just the choice of zone`() {
        val original = GlowDotsFilter()
        (original.parameters["roiZone"] as FilterParameter.Choice).selectedIndex = RoiZone.RECT
        (original.parameters["roiRectX"] as FilterParameter.Slider).value = 0.2f
        (original.parameters["roiRectW"] as FilterParameter.Slider).value = 0.3f

        val clone = original.clone()

        assertEquals(RoiZone.RECT, (clone.parameters["roiZone"] as FilterParameter.Choice).selectedIndex)
        assertEquals(0.2f, (clone.parameters["roiRectX"] as FilterParameter.Slider).value)
        assertEquals(0.3f, (clone.parameters["roiRectW"] as FilterParameter.Slider).value)
    }

    @Test
    fun `resetParameters puts the roi zone back to the full frame`() {
        val filter = SkeletonFilter()
        (filter.parameters["roiZone"] as FilterParameter.Choice).selectedIndex = RoiZone.LEFT

        filter.resetParameters()

        assertEquals(RoiZone.FULL, (filter.parameters["roiZone"] as FilterParameter.Choice).selectedIndex)
    }
}
