package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): grana pellicola — rumore casuale per pixel, via
 * [RandomProvider] (non `Math.random()`) per restare coerente con la determinatezza
 * seed-based già usata da ogni altro filtro generativo di questo codebase. */
class NoiseFilter : AdaptiveFilter(
    id = "noise",
    name = "Noise",
    iconResId = R.drawable.ic_filter,
    description = "Aggiunge grana/rumore casuale, come una pellicola fotografica.",
    category = FilterCategory.DISTORT
) {
    init {
        parameters["intensity"] = FilterParameter.Slider(
            "intensity", "Intensità", "Ampiezza del rumore aggiunto", 24f, 2f, 100f, 2f
        )
        parameters["monochrome"] = FilterParameter.Toggle(
            "monochrome", "Monocromatico", "Stesso rumore su tutti i canali (grana pellicola) invece di rumore colorato", true
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val intensity = (parameters["intensity"] as FilterParameter.Slider).value
        val monochrome = (parameters["monochrome"] as FilterParameter.Toggle).enabled

        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val p = pixels[i]
            val nr = ((RandomProvider.nextFloat() - 0.5f) * 2f * intensity)
            val ng: Float
            val nb: Float
            if (monochrome) {
                ng = nr; nb = nr
            } else {
                ng = ((RandomProvider.nextFloat() - 0.5f) * 2f * intensity)
                nb = ((RandomProvider.nextFloat() - 0.5f) * 2f * intensity)
            }
            pixels[i] = Color.argb(
                Color.alpha(p),
                (Color.red(p) + nr).toInt().coerceIn(0, 255),
                (Color.green(p) + ng).toInt().coerceIn(0, 255),
                (Color.blue(p) + nb).toInt().coerceIn(0, 255)
            )
        }

        canvas.drawBitmap(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    override fun clone(): AdaptiveFilter = NoiseFilter().also(::copyParametersTo)
}
