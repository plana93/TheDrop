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
 * docs/03 Piano v5, J8: `FilterManager.applyFilters()` is only correct if its caller
 * wraps a `Canvas` around the exact same `Bitmap` it passes as the "read from" argument
 * — every filter draws by reading that bitmap, so a second full-frame filter only sees
 * the first one's work if they share one bitmap object. Before J8 the three real render
 * call sites (`processFrame`, `capturePhoto`, save-current-frame) violated this by
 * passing a pristine, unfiltered copy instead of the canvas-backing bitmap, silently
 * discarding every filter but the last full-frame one in the stack. This test proves the
 * *contract* those call sites now honor: needs real `Bitmap`/`Canvas` (JVM unit test
 * stubs throw even under `returnDefaultValues`, see `FilterManagerTest`'s note), so it
 * lives here rather than in `src/test`.
 */
@RunWith(AndroidJUnit4::class)
class FilterCompositionTest {

    @Test
    fun applyFilters_withTwoStackedFullFrameFilters_composesTheSecondOnTheFirst() {
        // energy = 1f exactly, so ColorAdjustmentFilter's dropEnergy-dependent terms
        // ((dropEnergy - 1f) * 8f translate bump, saturation multiplier) become no-ops
        // and each pass is a clean `output = input + brightness`.
        FrameClock.setFrameTimeMs(0L)

        val brightness = 40f
        fun freshFilter(): AdaptiveFilter = ColorAdjustmentFilter().also {
            (it.parameters["brightness"] as FilterParameter.Slider).value = brightness
        }
        val first = freshFilter()
        val second = freshFilter()
        FilterManager.restoreLayers(listOf(Layer(id = "layer_a", name = "LAYER 01", filters = mutableListOf(first, second))))

        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(100, 100, 100))
        val canvas = Canvas(bitmap)

        // The call sites this guards all wrap `canvas` around the very same bitmap they
        // pass here as the read source (docs/03 Piano v5 J8) — that pairing is the fix.
        // Neither filter here requires pose (docs/03 Piano v7 K3 made this a per-instance
        // provider), so the lambda is never actually invoked.
        FilterManager.applyFilters(canvas, bitmap) { null }

        val composed = Color.red(bitmap.getPixel(1, 1))
        // Composing correctly: pass 1 reads 100 -> writes 140; pass 2 reads the now-140
        // bitmap -> writes 180. Overwriting (the pre-J8 bug): both passes would read the
        // original 100 and the second filter's 140 would just replace the first's, so the
        // result would stay 140 regardless of how many identical filters are stacked.
        assertEquals(180, composed)
    }
}
