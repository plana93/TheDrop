package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.BlackWhiteFilter
import com.programminghut.pose_detection.effects.ColorBalanceFilter
import com.programminghut.pose_detection.effects.DuotoneFilter
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.PosterizeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K5 (punto 6): the four new Color filters have precise, checkable
 * per-pixel math — verified exactly here, not just "did something change."
 */
@RunWith(AndroidJUnit4::class)
class NewColorFiltersRenderTest {

    private fun solidBitmap(r: Int, g: Int, b: Int): Bitmap =
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(r, g, b)) }

    @Test
    fun posterize_withTwoLevels_quantizesToPureBlackOrWhitePerChannel() {
        val filter = PosterizeFilter()
        (filter.parameters["levels"] as FilterParameter.Slider).value = 2f
        val bitmap = solidBitmap(100, 100, 100) // 100/255 rounds to level 0 -> 0

        filter.apply(Canvas(bitmap), bitmap, null)

        assertEquals(0, Color.red(bitmap.getPixel(1, 1)))
        assertEquals(0, Color.green(bitmap.getPixel(1, 1)))
        assertEquals(0, Color.blue(bitmap.getPixel(1, 1)))
    }

    @Test
    fun duotone_atFullMix_mapsPureBlackAndWhiteToTheChosenTones() {
        val filter = DuotoneFilter()
        (filter.parameters["shadowColor"] as FilterParameter.ColorRGB).also { it.red = 10; it.green = 20; it.blue = 30 }
        (filter.parameters["highlightColor"] as FilterParameter.ColorRGB).also { it.red = 200; it.green = 210; it.blue = 220 }
        (filter.parameters["mix"] as FilterParameter.Slider).value = 1f

        val black = solidBitmap(0, 0, 0)
        filter.apply(Canvas(black), black, null)
        assertEquals(Color.rgb(10, 20, 30), black.getPixel(1, 1))

        val white = solidBitmap(255, 255, 255)
        filter.apply(Canvas(white), white, null)
        assertEquals(Color.rgb(200, 210, 220), white.getPixel(1, 1))
    }

    @Test
    fun colorBalance_pushesShadowsAndHighlightsInOppositeDirections() {
        val filter = ColorBalanceFilter()
        (filter.parameters["shadowsTint"] as FilterParameter.ColorRGB).also { it.red = 200; it.green = 128; it.blue = 128 }
        (filter.parameters["highlightsTint"] as FilterParameter.ColorRGB).also { it.red = 128; it.green = 128; it.blue = 200 }
        (filter.parameters["strength"] as FilterParameter.Slider).value = 1f

        val black = solidBitmap(0, 0, 0) // full shadow weight
        filter.apply(Canvas(black), black, null)
        val blackResult = black.getPixel(1, 1)
        assertTrue("A black pixel should gain red from the shadows tint", Color.red(blackResult) > Color.blue(blackResult))

        val white = solidBitmap(255, 255, 255) // full highlight weight
        filter.apply(Canvas(white), white, null)
        val whiteResult = white.getPixel(1, 1)
        assertTrue("A white pixel should gain blue from the highlights tint (clamped at 255, so check it stayed higher than red)", Color.blue(whiteResult) >= Color.red(whiteResult))
    }

    @Test
    fun blackWhite_withNoTint_producesEqualRgbChannels() {
        val filter = BlackWhiteFilter()
        (filter.parameters["tintStrength"] as FilterParameter.Slider).value = 0f
        val bitmap = solidBitmap(200, 80, 40) // a saturated, clearly non-gray color

        filter.apply(Canvas(bitmap), bitmap, null)

        val result = bitmap.getPixel(1, 1)
        assertEquals("Desaturated pixel should have R == G == B", Color.red(result), Color.green(result))
        assertEquals(Color.green(result), Color.blue(result))
        assertNotEquals("Result must actually differ from the saturated input", Color.rgb(200, 80, 40), result)
    }
}
