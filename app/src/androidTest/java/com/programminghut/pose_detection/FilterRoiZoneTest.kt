package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.GlowDotsFilter
import com.programminghut.pose_detection.effects.RoiZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, J9 (punto 11): a filter with a non-default ROI zone must actually
 * clip its drawing to that zone, not just carry the setting. Needs a real
 * `Canvas`/`Bitmap` (see `RoiZoneTest`'s note), so it lives here.
 */
@RunWith(AndroidJUnit4::class)
class FilterRoiZoneTest {

    private fun keypointsWithTwoDots(): FloatArray {
        // 17 keypoints x [x, y, confidence]. Everything defaults to zero confidence
        // (invisible) except the nose (index 0, left half) and left shoulder (index 5,
        // right half) — GlowDotsFilter's default `showAllKeypoints = true` draws both.
        val keypoints = FloatArray(51)
        keypoints[0] = 25f; keypoints[1] = 50f; keypoints[2] = 1f   // nose: left half
        keypoints[15] = 75f; keypoints[16] = 50f; keypoints[17] = 1f // L shoulder: right half
        return keypoints
    }

    @Test
    fun leftHalfZone_clipsDrawingToTheLeftHalfOfTheFrame() {
        val filter = GlowDotsFilter()
        (filter.parameters["pulseEffect"] as FilterParameter.Toggle).enabled = false
        (filter.parameters["roiZone"] as FilterParameter.Choice).selectedIndex = RoiZone.LEFT

        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        val canvas = Canvas(bitmap)

        filter.apply(canvas, bitmap, keypointsWithTwoDots())

        val leftDotPixel = bitmap.getPixel(25, 50)
        val rightDotPixel = bitmap.getPixel(75, 50)
        assertNotEquals("The dot inside the ROI (left half) must still be drawn", Color.BLACK, leftDotPixel)
        assertEquals("The dot outside the ROI (right half) must be clipped away", Color.BLACK, rightDotPixel)
    }

    @Test
    fun fullFrameZone_leavesBothDotsVisible() {
        val filter = GlowDotsFilter()
        (filter.parameters["pulseEffect"] as FilterParameter.Toggle).enabled = false
        // roiZone defaults to RoiZone.FULL — no clip, matching pre-J9 behavior exactly.

        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        val canvas = Canvas(bitmap)

        filter.apply(canvas, bitmap, keypointsWithTwoDots())

        assertNotEquals(Color.BLACK, bitmap.getPixel(25, 50))
        assertNotEquals(Color.BLACK, bitmap.getPixel(75, 50))
    }
}
