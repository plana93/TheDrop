package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.effects.RandomProvider
import com.programminghut.pose_detection.effects.SkeletonFilter
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.cos
import kotlin.math.sin

/**
 * docs/03 Piano v5, J10 (punto 15): "Stile Linea" preset (Curva/Retta/Onda/Spezzata)
 * applies uniformly to whichever lines `drawUrbanCurveLine` draws — proven here on
 * "Normale" mode's fixed body connections, the filter's default/most common path.
 */
@RunWith(AndroidJUnit4::class)
class SkeletonLineStyleTest {

    private fun fullBodyKeypoints(): FloatArray {
        val keypoints = FloatArray(51)
        for (idx in 0..16) {
            val angle = Math.toRadians(idx * 21.0)
            keypoints[idx * 3] = (100f + 70f * cos(angle)).toFloat()
            keypoints[idx * 3 + 1] = (100f + 70f * sin(angle)).toFloat()
            keypoints[idx * 3 + 2] = 1f
        }
        return keypoints
    }

    private fun render(lineStyle: Int): Bitmap {
        val filter = SkeletonFilter()
        (filter.parameters["glowEffect"] as FilterParameter.Toggle).enabled = false
        (filter.parameters["lineStyle"] as FilterParameter.Choice).selectedIndex = lineStyle

        FrameClock.setFrameTimeMs(0L)
        RandomProvider.setSeed(7L)

        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        filter.apply(Canvas(bitmap), bitmap, fullBodyKeypoints())
        return bitmap
    }

    private fun bitmapsIdentical(a: Bitmap, b: Bitmap): Boolean {
        val pixelsA = IntArray(a.width * a.height)
        val pixelsB = IntArray(b.width * b.height)
        a.getPixels(pixelsA, 0, a.width, 0, 0, a.width, a.height)
        b.getPixels(pixelsB, 0, b.width, 0, 0, b.width, b.height)
        return pixelsA.contentEquals(pixelsB)
    }

    @Test
    fun eachAlternativeStyle_rendersDifferentlyFromTheDefaultCurve() {
        val curve = render(SkeletonFilter.STYLE_CURVE)

        listOf(
            "Retta" to SkeletonFilter.STYLE_STRAIGHT,
            "Onda" to SkeletonFilter.STYLE_WAVE,
            "Spezzata" to SkeletonFilter.STYLE_BROKEN
        ).forEach { (name, style) ->
            val rendered = render(style)
            assertFalse("$name must draw differently than the default Curva style", bitmapsIdentical(curve, rendered))
        }
    }
}
