package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.FilterManager
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.effects.GlowDotsFilter
import com.programminghut.pose_detection.effects.Layer
import com.programminghut.pose_detection.effects.RoiZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K3 (punto 3): the actual bitmap-cropping/TFLite call lives in
 * `UrbanCameraActivityRefactored` (needs a device and a real model to exercise), but
 * the *dispatch* — that `FilterManager.applyFilters()` asks its `poseProvider` once
 * per pose-requiring filter, with *that* filter's own ROI rect — is a
 * `FilterManager`-level contract, testable directly: two Animated instances with
 * different zones must each get their own distinct rect, not one shared value.
 */
@RunWith(AndroidJUnit4::class)
class PerInstanceRoiDispatchTest {

    @Test
    fun eachPoseRequiringFilter_receivesItsOwnRoiRect() {
        FrameClock.setFrameTimeMs(0L)

        val fullFrame = GlowDotsFilter() // roiZone defaults to RoiZone.FULL -> null rect
        val leftHalf = GlowDotsFilter().also {
            (it.parameters["roiZone"] as FilterParameter.Choice).selectedIndex = RoiZone.LEFT
        }
        FilterManager.restoreLayers(listOf(Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(fullFrame, leftHalf))))

        val bitmap = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        val canvas = Canvas(bitmap)

        val requestedRois = mutableListOf<RectF?>()
        FilterManager.applyFilters(canvas, bitmap) { roi ->
            requestedRois.add(roi)
            null // no pose needed for this test, only the dispatch matters
        }

        assertEquals("Both pose-requiring instances must each trigger their own provider call", 2, requestedRois.size)
        assertNull("The FULL-zone instance must ask for the whole frame (null rect)", requestedRois[0])
        val leftRoi = requestedRois[1]
        assertEquals(0f, leftRoi!!.left, 0.01f)
        assertEquals(50f, leftRoi.right, 0.01f) // half of a 100px-wide bitmap
        assertEquals(60f, leftRoi.bottom, 0.01f)
    }
}
