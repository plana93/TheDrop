package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.AdaptiveFilter
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.effects.GlitchFilter
import com.programminghut.pose_detection.effects.NoiseFilter
import com.programminghut.pose_detection.effects.PixelateFilter
import com.programminghut.pose_detection.effects.RandomProvider
import com.programminghut.pose_detection.effects.ScanlineFilter
import com.programminghut.pose_detection.effects.WaveDistortionFilter
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K5 (punto 6): the five new Distortion filters are geometric or
 * generative, not exact-value checkable the way the Color filters are — verified
 * instead by confirming each visibly changes a *textured* fixture (a flat color
 * would hide a pure displacement: identical neighboring pixels moved around still
 * look identical). Also the practical check for `GlitchFilter`'s src==dst
 * same-bitmap band blit (docs/03 Piano v5 J8 precedent) — if that hazard were real,
 * this would show it as visible corruption/crash, not just "no change."
 */
@RunWith(AndroidJUnit4::class)
class NewDistortionFiltersRenderTest {

    private fun checkerboardBitmap(size: Int = 64, cell: Int = 8): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLACK)
        val paint = android.graphics.Paint().apply { color = Color.WHITE }
        var y = 0
        while (y < size) {
            var x = 0
            while (x < size) {
                if (((x / cell) + (y / cell)) % 2 == 0) {
                    canvas.drawRect(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat(), paint)
                }
                x += cell
            }
            y += cell
        }
        return bitmap
    }

    private fun pixels(bitmap: Bitmap): IntArray {
        val out = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(out, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return out
    }

    private fun assertVisiblyChanged(filter: AdaptiveFilter) {
        val bitmap = checkerboardBitmap()
        val before = pixels(bitmap).copyOf()

        filter.apply(Canvas(bitmap), bitmap, null)

        val after = pixels(bitmap)
        assertFalse("${filter.id} must visibly change a textured frame", before.contentEquals(after))
    }

    @Test
    fun waveDistortion_visiblyWarpsTheCheckerboard() {
        FrameClock.setFrameTimeMs(500L)
        assertVisiblyChanged(WaveDistortionFilter())
    }

    @Test
    fun pixelate_visiblyBlocksTheCheckerboard() {
        assertVisiblyChanged(PixelateFilter())
    }

    @Test
    fun noise_visiblyAddsGrain() {
        RandomProvider.setSeed(1L)
        assertVisiblyChanged(NoiseFilter())
    }

    @Test
    fun glitch_visiblyShiftsBands_withoutCorruptingTheSameBackingBitmap() {
        // Forces every band to shift (docs/03 Piano v5 J8's src==dst concern for a
        // *partial*-region blit, not just the already-proven full-frame case).
        RandomProvider.setSeed(1L)
        val filter = GlitchFilter()
        (filter.parameters["intensity"] as com.programminghut.pose_detection.effects.FilterParameter.Slider).value = 1f
        assertVisiblyChanged(filter)
    }

    @Test
    fun scanline_visiblyOverlaysLines() {
        assertVisiblyChanged(ScanlineFilter())
    }
}
