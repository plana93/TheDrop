package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): righe orizzontali sovrapposte in stile CRT/tubo
 * catodico — disegna sopra l'immagine invariata, non modifica i suoi pixel. */
class ScanlineFilter : AdaptiveFilter(
    id = "scanline",
    name = "Scanline",
    iconResId = R.drawable.ic_filter,
    description = "Sovrappone righe orizzontali in stile schermo CRT.",
    category = FilterCategory.DISTORT
) {
    private val paint = Paint()

    init {
        parameters["spacing"] = FilterParameter.Slider(
            "spacing", "Spaziatura", "Distanza in pixel tra una riga e la successiva", 4f, 2f, 20f, 1f
        )
        parameters["lineWidth"] = FilterParameter.Slider(
            "lineWidth", "Spessore riga", "Spessore di ogni riga", 1f, 1f, 6f, 0.5f
        )
        parameters["opacity"] = FilterParameter.Slider(
            "opacity", "Opacità", "Opacità delle righe", 100f, 10f, 220f, 5f
        )
        parameters["color"] = FilterParameter.ColorRGB(
            "color", "Colore", "Colore delle righe", 0, 0, 0
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        canvas.drawBitmap(bitmap, 0f, 0f, null)

        val spacing = (parameters["spacing"] as FilterParameter.Slider).value.coerceAtLeast(2f)
        val opacity = (parameters["opacity"] as FilterParameter.Slider).value.toInt().coerceIn(0, 255)
        val color = parameters["color"] as FilterParameter.ColorRGB

        paint.color = Color.argb(opacity, color.red, color.green, color.blue)
        paint.strokeWidth = (parameters["lineWidth"] as FilterParameter.Slider).value

        var y = 0f
        while (y < bitmap.height) {
            canvas.drawLine(0f, y, bitmap.width.toFloat(), y, paint)
            y += spacing
        }
    }

    override fun clone(): AdaptiveFilter = ScanlineFilter().also(::copyParametersTo)
}
