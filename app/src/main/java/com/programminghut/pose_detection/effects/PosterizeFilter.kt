package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): riduce ogni canale a un numero fisso di livelli —
 * banding deliberato invece di una gradazione continua. LUT a 256 voci calcolata una
 * volta per frame, non per pixel: lo stesso valore di canale (0-255) ricorre migliaia
 * di volte in un'immagine reale, ricalcolarlo ogni volta sarebbe sprecato. */
class PosterizeFilter : AdaptiveFilter(
    id = "posterize",
    name = "Posterize",
    iconResId = R.drawable.ic_filter,
    description = "Riduce i colori a pochi livelli netti per canale, con un effetto a bande.",
    category = FilterCategory.COLOR
) {
    init {
        parameters["levels"] = FilterParameter.Slider(
            "levels", "Livelli", "Quanti livelli distinti per canale colore", 4f, 2f, 16f, 1f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val levels = (parameters["levels"] as FilterParameter.Slider).value.toInt().coerceIn(2, 16)
        val step = 255f / (levels - 1)
        val lut = IntArray(256) { v -> Math.round(Math.round(v / step) * step).coerceIn(0, 255) }

        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = Color.argb(Color.alpha(p), lut[Color.red(p)], lut[Color.green(p)], lut[Color.blue(p)])
        }

        canvas.drawBitmap(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    override fun clone(): AdaptiveFilter = PosterizeFilter().also(::copyParametersTo)
}
