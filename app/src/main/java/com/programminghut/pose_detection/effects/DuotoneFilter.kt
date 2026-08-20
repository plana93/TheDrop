package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): mappa la luminanza di ogni pixel su un gradiente
 * tra due colori — copre sia "duotone" sia "gradient mapping" della richiesta
 * originale, sono lo stesso algoritmo con nomi diversi. Per-pixel (non un
 * `ColorMatrix`, che è sempre lineare sui canali) — stesso costo per frame di
 * `PosterizeFilter`/`NoiseFilter`, accettabile allo stesso modo. */
class DuotoneFilter : AdaptiveFilter(
    id = "duotone",
    name = "Duotone",
    iconResId = R.drawable.ic_filter,
    description = "Rimappa i toni dell'immagine su un gradiente tra due colori, dalle ombre alle luci.",
    category = FilterCategory.COLOR
) {
    init {
        parameters["shadowColor"] = FilterParameter.ColorRGB(
            "shadowColor", "Colore ombre", "Colore per le zone scure", 20, 10, 60
        )
        parameters["highlightColor"] = FilterParameter.ColorRGB(
            "highlightColor", "Colore luci", "Colore per le zone chiare", 255, 220, 120
        )
        parameters["mix"] = FilterParameter.Slider(
            "mix", "Miscela", "0 = immagine originale, 1 = duotone pieno", 1f, 0f, 1f, 0.05f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val shadow = parameters["shadowColor"] as FilterParameter.ColorRGB
        val highlight = parameters["highlightColor"] as FilterParameter.ColorRGB
        val mix = (parameters["mix"] as FilterParameter.Slider).value

        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val p = pixels[i]
            val lum = (Color.red(p) * 0.2126f + Color.green(p) * 0.7152f + Color.blue(p) * 0.0722f) / 255f
            val mappedR = shadow.red + (highlight.red - shadow.red) * lum
            val mappedG = shadow.green + (highlight.green - shadow.green) * lum
            val mappedB = shadow.blue + (highlight.blue - shadow.blue) * lum
            val r = (Color.red(p) + (mappedR - Color.red(p)) * mix).toInt().coerceIn(0, 255)
            val g = (Color.green(p) + (mappedG - Color.green(p)) * mix).toInt().coerceIn(0, 255)
            val b = (Color.blue(p) + (mappedB - Color.blue(p)) * mix).toInt().coerceIn(0, 255)
            pixels[i] = Color.argb(Color.alpha(p), r, g, b)
        }

        canvas.drawBitmap(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    override fun clone(): AdaptiveFilter = DuotoneFilter().also(::copyParametersTo)
}
