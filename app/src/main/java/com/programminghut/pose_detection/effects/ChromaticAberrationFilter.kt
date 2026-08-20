package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.programminghut.pose_detection.R
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Splits the red and blue channels apart from green along an angle — the
 * classic cheap-lens optical defect, a recognizable VJ/glitch staple.
 */
class ChromaticAberrationFilter : AdaptiveFilter(
    id = "chromatic_aberration",
    name = "Chromatic Aberration",
    iconResId = R.drawable.ic_filter,
    description = "Separa i canali rosso e blu dal verde lungo un angolo, il difetto ottico delle lenti economiche.",
    category = FilterCategory.DISTORT
) {
    init {
        parameters["shift"] = FilterParameter.Slider(
            paramKey = "shift",
            paramDisplayName = "Separazione",
            paramDescription = "Distanza in pixel tra i canali colore",
            value = 6f,
            min = 0f,
            max = 30f,
            step = 1f
        )
        parameters["angleDeg"] = FilterParameter.Slider(
            paramKey = "angleDeg",
            paramDisplayName = "Angolo",
            paramDescription = "Direzione della separazione",
            value = 0f,
            min = 0f,
            max = 360f,
            step = 5f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val baseShift = (parameters["shift"] as FilterParameter.Slider).value
        if (baseShift <= 0f) return
        val angleDeg = (parameters["angleDeg"] as FilterParameter.Slider).value
        // Higher Drop Curve energy widens the split; stays readable at rest.
        val energy = FrameClock.energy.coerceIn(0f, 2.5f)
        val shift = (baseShift * (0.7f + energy * 0.3f)).roundToInt().coerceAtLeast(1)

        val radians = Math.toRadians(angleDeg.toDouble())
        val dx = (cos(radians) * shift).roundToInt()
        val dy = (sin(radians) * shift).roundToInt()

        val width = bitmap.width
        val height = bitmap.height
        val source = IntArray(width * height)
        bitmap.getPixels(source, 0, width, 0, 0, width, height)
        val result = IntArray(width * height)

        for (y in 0 until height) {
            val redY = (y - dy).coerceIn(0, height - 1)
            val blueY = (y + dy).coerceIn(0, height - 1)
            for (x in 0 until width) {
                val redX = (x - dx).coerceIn(0, width - 1)
                val blueX = (x + dx).coerceIn(0, width - 1)
                val red = Color.red(source[redY * width + redX])
                val green = Color.green(source[y * width + x])
                val blue = Color.blue(source[blueY * width + blueX])
                result[y * width + x] = Color.rgb(red, green, blue)
            }
        }

        canvas.drawBitmap(Bitmap.createBitmap(result, width, height, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    override fun clone(): AdaptiveFilter = ChromaticAberrationFilter().also(::copyParametersTo)
}
