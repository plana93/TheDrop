package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.effects.RandomProvider
import com.programminghut.pose_detection.effects.SkeletonFilter
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.cos
import kotlin.math.sin

/**
 * docs/03 Piano v5, J10 (punto 14): "Dalla Testa" + "Linee Multiple" only had 12
 * possible targets, but the slider went to 15 and did nothing past 12 — a silent
 * cap. The fix makes `drawFromHeadMode` cycle through targets instead of truncating,
 * so every step of the slider keeps adding a visibly different line. This proves it
 * with pixels: rendering with `headLinesCount` at the old natural ceiling (12) vs.
 * well past it (24) must NOT produce the same image — under the bug they were
 * pixel-identical (both iterated the same 12-item `take(...)` list with the same
 * seeded random sequence).
 */
@RunWith(AndroidJUnit4::class)
class SkeletonUnlimitedLinesTest {

    private fun keypointsAroundHead(): FloatArray {
        val keypoints = FloatArray(51)
        keypoints[0] = 100f; keypoints[1] = 100f; keypoints[2] = 1f // nose / head
        val targets = listOf(5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        targets.forEachIndexed { i, idx ->
            val angle = Math.toRadians(i * 30.0)
            keypoints[idx * 3] = (100f + 70f * cos(angle)).toFloat()
            keypoints[idx * 3 + 1] = (100f + 70f * sin(angle)).toFloat()
            keypoints[idx * 3 + 2] = 1f
        }
        return keypoints
    }

    private fun render(headLinesCount: Float): Bitmap {
        val filter = SkeletonFilter()
        (filter.parameters["skeletonMode"] as FilterParameter.Choice).selectedIndex = 1 // "Dalla Testa"
        (filter.parameters["multipleHeadLines"] as FilterParameter.Toggle).enabled = true
        (filter.parameters["glowEffect"] as FilterParameter.Toggle).enabled = false // keep pixels crisp
        (filter.parameters["headLinesCount"] as FilterParameter.Slider).value = headLinesCount

        FrameClock.setFrameTimeMs(0L)
        RandomProvider.setSeed(42L)

        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        filter.apply(Canvas(bitmap), bitmap, keypointsAroundHead())
        return bitmap
    }

    private fun nonBackgroundPixelCount(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.count { it != Color.BLACK.toInt() }
    }

    @Test
    fun goingPastTwelveLines_stillAddsVisibleContent() {
        val twelvePainted = nonBackgroundPixelCount(render(12f))
        val twentyFourPainted = nonBackgroundPixelCount(render(24f))

        assertTrue(
            "24 lines must paint more than 12 (was silently identical before the fix): " +
                "12 -> $twelvePainted px, 24 -> $twentyFourPainted px",
            twentyFourPainted > twelvePainted
        )
    }
}
