package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.AdaptiveFilter
import com.programminghut.pose_detection.effects.ColorAdjustmentFilter
import com.programminghut.pose_detection.effects.FilterManager
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.effects.Layer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K3: `isPreviewVisible = false` must skip a filter's rendering by
 * default (the "go faster while trying other things" toggle) while still letting the
 * export path force it back in via `includeHiddenInPreview = true` — the alert's
 * "Sì, includi" choice. Same pixel-composition technique as `FilterCompositionTest`
 * (J8): two `ColorAdjustmentFilter` instances each adding +40 brightness compose to
 * +80 total when both actually render.
 */
@RunWith(AndroidJUnit4::class)
class FilterVisibilityToggleTest {

    private fun freshFilter(brightness: Float): AdaptiveFilter = ColorAdjustmentFilter().also {
        (it.parameters["brightness"] as FilterParameter.Slider).value = brightness
    }

    @Test
    fun hiddenFilter_isSkippedByDefault_butIncludedWhenExportAsksForIt() {
        FrameClock.setFrameTimeMs(0L) // energy = 1f exactly, see FilterCompositionTest

        val visible = freshFilter(40f)
        val hidden = freshFilter(40f).also { it.isPreviewVisible = false }
        FilterManager.restoreLayers(listOf(Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(visible, hidden))))

        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(100, 100, 100))
        val canvas = Canvas(bitmap)

        FilterManager.applyFilters(canvas, bitmap) { null }

        // Only `visible` ran: 100 -> 140. The hidden instance's own +40 never applied.
        assertEquals(140, Color.red(bitmap.getPixel(1, 1)))
    }

    @Test
    fun exportCanForceHiddenFiltersBackIn() {
        FrameClock.setFrameTimeMs(0L)

        val visible = freshFilter(40f)
        val hidden = freshFilter(40f).also { it.isPreviewVisible = false }
        FilterManager.restoreLayers(listOf(Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(visible, hidden))))

        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(100, 100, 100))
        val canvas = Canvas(bitmap)

        FilterManager.applyFilters(canvas, bitmap, includeHiddenInPreview = true) { null }

        // Both ran, composing (docs/03 Piano v5 J8): 100 -> 140 -> 180.
        assertEquals(180, Color.red(bitmap.getPixel(1, 1)))
    }
}
