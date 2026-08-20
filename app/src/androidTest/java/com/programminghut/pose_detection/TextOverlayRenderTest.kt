package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.TextOverlayFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K6 (punto 7): `FilterParameter.Text`'s real Base64 round-trip
 * (unit-testable claims about it live in `TextOverlayFilterTest`'s class doc — the
 * stub returns null off-device), plus the actual rendering: text drawn, background
 * band drawn behind it when enabled, and `PositionableFilter` actually moving where
 * it draws.
 */
@RunWith(AndroidJUnit4::class)
class TextOverlayRenderTest {

    private fun blackBitmap(size: Int = 200): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }

    @Test
    fun textParameter_base64RoundTripsRealTextOnADevice() {
        val original = FilterParameter.Text("text", "Testo", "desc", "DROP:01 | URBAN #café")

        val serialized = original.serialize()
        assertFalse(serialized.contains(":") || serialized.contains("|"))

        val restored = FilterParameter.Text("text", "Testo", "desc", "placeholder")
        restored.deserialize(serialized)

        assertEquals("DROP:01 | URBAN #café", restored.value)
    }

    @Test
    fun clone_copiesTextContentViaTheRealSerializeDeserializeRoundTrip() {
        val original = TextOverlayFilter()
        (original.parameters["text"] as FilterParameter.Text).value = "URBAN CULTURE"

        val clone = original.clone()
        (original.parameters["text"] as FilterParameter.Text).value = "CHANGED AFTER CLONE"

        assertEquals("URBAN CULTURE", (clone.parameters["text"] as FilterParameter.Text).value)
    }

    @Test
    fun apply_drawsVisibleTextPixels() {
        val filter = TextOverlayFilter()
        (filter.parameters["text"] as FilterParameter.Text).value = "DROP"
        (filter.parameters["textColor"] as FilterParameter.ColorRGB).also { it.red = 255; it.green = 255; it.blue = 255 }
        val bitmap = blackBitmap()

        filter.apply(Canvas(bitmap), bitmap, null)

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue("Text must paint some non-background pixels", pixels.any { it != Color.BLACK })
    }

    @Test
    fun apply_withBlankText_drawsNothing() {
        val filter = TextOverlayFilter()
        (filter.parameters["text"] as FilterParameter.Text).value = "   "
        val bitmap = blackBitmap()

        filter.apply(Canvas(bitmap), bitmap, null)

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue("Blank text must be a no-op, not draw an empty box or crash", pixels.all { it == Color.BLACK })
    }

    @Test
    fun backgroundBand_drawsBehindTheText_whenEnabled() {
        // A specific coordinate guess risks landing on a text stroke rather than the
        // clear background area (exact glyph metrics are font/device-dependent) —
        // counting exact-match pixels for a color that's neither the background
        // (BLACK) nor the default text color sidesteps that entirely: any pixel
        // exactly matching the band's own color can only be the band.
        val bandColor = Color.rgb(0, 255, 0)
        val withBand = TextOverlayFilter().also {
            (it.parameters["text"] as FilterParameter.Text).value = "DROP"
            (it.parameters["backgroundEnabled"] as FilterParameter.Toggle).enabled = true
            (it.parameters["backgroundColor"] as FilterParameter.ColorRGB).also { c -> c.red = 0; c.green = 255; c.blue = 0 }
        }
        val withoutBand = TextOverlayFilter().also {
            (it.parameters["text"] as FilterParameter.Text).value = "DROP"
        }

        val bitmapWithBand = blackBitmap()
        withBand.apply(Canvas(bitmapWithBand), bitmapWithBand, null)
        val bitmapWithoutBand = blackBitmap()
        withoutBand.apply(Canvas(bitmapWithoutBand), bitmapWithoutBand, null)

        fun countExact(bitmap: Bitmap, color: Int): Int {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            return pixels.count { it == color }
        }

        assertTrue("The band's own color must appear when enabled", countExact(bitmapWithBand, bandColor) > 0)
        assertEquals("The band's color must never appear when disabled", 0, countExact(bitmapWithoutBand, bandColor))
    }

    @Test
    fun positionableFilter_movesWhereTheTextIsDrawn() {
        val filter = TextOverlayFilter().also {
            (it.parameters["text"] as FilterParameter.Text).value = "X"
            (it.parameters["fontSize"] as FilterParameter.Slider).value = 40f
            (it.parameters["textColor"] as FilterParameter.ColorRGB).also { c -> c.red = 255; c.green = 255; c.blue = 255 }
        }

        filter.setNormalizedPosition(0.2f, 0.2f)
        val topLeftBitmap = blackBitmap()
        filter.apply(Canvas(topLeftBitmap), topLeftBitmap, null)

        filter.setNormalizedPosition(0.8f, 0.8f)
        val bottomRightBitmap = blackBitmap()
        filter.apply(Canvas(bottomRightBitmap), bottomRightBitmap, null)

        val topLeftPixels = IntArray(topLeftBitmap.width * topLeftBitmap.height)
        topLeftBitmap.getPixels(topLeftPixels, 0, topLeftBitmap.width, 0, 0, topLeftBitmap.width, topLeftBitmap.height)
        val bottomRightPixels = IntArray(bottomRightBitmap.width * bottomRightBitmap.height)
        bottomRightBitmap.getPixels(bottomRightPixels, 0, bottomRightBitmap.width, 0, 0, bottomRightBitmap.width, bottomRightBitmap.height)

        assertFalse(
            "Moving the filter must move where it draws, not draw identically in place",
            topLeftPixels.contentEquals(bottomRightPixels)
        )
        assertEquals(0.8f, filter.normalizedPosition().first, 0.001f)
        assertEquals(0.8f, filter.normalizedPosition().second, 0.001f)
    }
}
