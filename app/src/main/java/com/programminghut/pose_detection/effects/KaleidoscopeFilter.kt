package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import com.programminghut.pose_detection.R
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Reflects the image into repeated, mirrored wedges around a movable center. */
class KaleidoscopeFilter : AdaptiveFilter(
    id = "kaleidoscope",
    name = "Kaleidoscope",
    iconResId = R.drawable.ic_filter,
    description = "Riflette l'immagine attorno al centro in spicchi ripetuti e speculari.",
    category = FilterCategory.DISTORT
), PositionableFilter {
    init {
        parameters["segments"] = FilterParameter.Slider(
            paramKey = "segments",
            paramDisplayName = "Spicchi",
            paramDescription = "Numero di riflessioni attorno al centro",
            value = 6f,
            min = 2f,
            max = 16f,
            step = 1f
        )
        parameters["rotationSpeed"] = FilterParameter.Slider(
            paramKey = "rotationSpeed",
            paramDisplayName = "Velocità rotazione",
            paramDescription = "Gradi al secondo, modulata dalla Drop Curve",
            value = 12f,
            min = 0f,
            max = 90f,
            step = 1f
        )
        parameters["centerX"] = FilterParameter.Slider("centerX", "Centro X", "Centro orizzontale normalizzato", 0.5f, 0f, 1f, 0.01f)
        parameters["centerY"] = FilterParameter.Slider("centerY", "Centro Y", "Centro verticale normalizzato", 0.5f, 0f, 1f, 0.01f)
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val segments = slider("segments").toInt().coerceIn(2, 16)
        val rotationSpeed = slider("rotationSpeed")
        val energy = FrameClock.energy.coerceIn(0f, 3f)

        val width = bitmap.width
        val height = bitmap.height
        val source = IntArray(width * height)
        bitmap.getPixels(source, 0, width, 0, 0, width, height)
        val result = IntArray(width * height)

        val centerX = width * slider("centerX")
        val centerY = height * slider("centerY")
        val wedgeAngle = (2.0 * Math.PI) / segments
        val rotationRad = Math.toRadians((FrameClock.timeMs / 1000.0) * rotationSpeed * energy)

        for (y in 0 until height) {
            val dy = y - centerY
            for (x in 0 until width) {
                val dx = x - centerX
                val radius = hypot(dx, dy)
                val theta = atan2(dy, dx) - rotationRad
                val wedgeIndex = floor(theta / wedgeAngle).toInt()
                var folded = theta.mod(wedgeAngle)
                if (wedgeIndex % 2 != 0) folded = wedgeAngle - folded
                val sampleX = (centerX + radius * cos(folded)).roundToInt().coerceIn(0, width - 1)
                val sampleY = (centerY + radius * sin(folded)).roundToInt().coerceIn(0, height - 1)
                result[y * width + x] = source[sampleY * width + sampleX]
            }
        }

        canvas.drawBitmap(Bitmap.createBitmap(result, width, height, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    override fun setNormalizedPosition(x: Float, y: Float) {
        updateParameter("centerX", x.coerceIn(0f, 1f))
        updateParameter("centerY", y.coerceIn(0f, 1f))
    }

    override fun normalizedPosition(): Pair<Float, Float> = slider("centerX") to slider("centerY")

    override fun clone(): AdaptiveFilter = KaleidoscopeFilter().also(::copyParametersTo)

    private fun slider(key: String) = (parameters[key] as FilterParameter.Slider).value
}
