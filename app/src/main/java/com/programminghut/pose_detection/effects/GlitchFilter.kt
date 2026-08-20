package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.programminghut.pose_detection.R
import kotlin.math.min

/** docs/03 Piano v7 K5 (punto 11 dell'estetica generale, "editorial design +
 * computer vision + brutalism + urban graphics"): affetta il frame in bande
 * orizzontali e ne sposta orizzontalmente solo alcune, a caso — un datamosh/glitch
 * da errore di trasmissione video, non uno sfocamento o un filtro colore. */
class GlitchFilter : AdaptiveFilter(
    id = "glitch",
    name = "Glitch",
    iconResId = R.drawable.ic_filter,
    description = "Affetta il frame in bande orizzontali e ne sposta alcune a caso, come un errore di trasmissione.",
    category = FilterCategory.DISTORT
) {
    private val paint = Paint()

    init {
        parameters["intensity"] = FilterParameter.Slider(
            "intensity", "Intensità", "Probabilità e ampiezza dello spostamento delle bande", 0.35f, 0.05f, 1f, 0.05f
        )
        parameters["bands"] = FilterParameter.Slider(
            "bands", "Numero bande", "In quante fasce orizzontali dividere il frame", 16f, 4f, 40f, 1f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val intensity = (parameters["intensity"] as FilterParameter.Slider).value
        val bandCount = (parameters["bands"] as FilterParameter.Slider).value.toInt().coerceIn(4, 40)

        val w = bitmap.width
        val h = bitmap.height
        val bandHeight = (h / bandCount).coerceAtLeast(1)
        val maxShift = w * 0.15f * intensity

        var y = 0
        while (y < h) {
            val thisBandHeight = min(bandHeight, h - y)
            val glitchRoll = RandomProvider.nextFloat()
            val offsetX = if (glitchRoll < intensity) {
                (RandomProvider.nextFloat() - 0.5f) * 2f * maxShift
            } else {
                0f
            }
            val srcRect = Rect(0, y, w, y + thisBandHeight)
            val dstRect = RectF(offsetX, y.toFloat(), w + offsetX, (y + thisBandHeight).toFloat())
            canvas.drawBitmap(bitmap, srcRect, dstRect, paint)
            y += thisBandHeight
        }
    }

    override fun clone(): AdaptiveFilter = GlitchFilter().also(::copyParametersTo)
}
