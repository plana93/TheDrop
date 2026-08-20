package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): tinge ombre e luci separatamente, in proporzione
 * alla luminanza del pixel — a differenza di [DuotoneFilter] (che *sostituisce* il
 * colore in base alla luminanza), qui la tinta si *somma* al colore originale: il
 * dettaglio e la tinta cromatica di partenza restano riconoscibili. */
class ColorBalanceFilter : AdaptiveFilter(
    id = "color_balance",
    name = "Color Balance",
    iconResId = R.drawable.ic_filter,
    description = "Tinge ombre e luci separatamente, sommando colore senza sostituire i toni originali.",
    category = FilterCategory.COLOR
) {
    init {
        parameters["shadowsTint"] = FilterParameter.ColorRGB(
            "shadowsTint", "Tinta ombre", "Colore aggiunto alle zone scure", 128, 128, 160
        )
        parameters["highlightsTint"] = FilterParameter.ColorRGB(
            "highlightsTint", "Tinta luci", "Colore aggiunto alle zone chiare", 160, 140, 128
        )
        parameters["strength"] = FilterParameter.Slider(
            "strength", "Intensità", "Quanto le tinte influenzano l'immagine", 0.35f, 0f, 1f, 0.05f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val shadows = parameters["shadowsTint"] as FilterParameter.ColorRGB
        val highlights = parameters["highlightsTint"] as FilterParameter.ColorRGB
        val strength = (parameters["strength"] as FilterParameter.Slider).value

        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        for (i in pixels.indices) {
            val p = pixels[i]
            val lum = (Color.red(p) * 0.2126f + Color.green(p) * 0.7152f + Color.blue(p) * 0.0722f) / 255f
            val shadowWeight = (1f - lum) * strength
            val highlightWeight = lum * strength
            val r = Color.red(p) + (shadows.red - 128) * shadowWeight + (highlights.red - 128) * highlightWeight
            val g = Color.green(p) + (shadows.green - 128) * shadowWeight + (highlights.green - 128) * highlightWeight
            val b = Color.blue(p) + (shadows.blue - 128) * shadowWeight + (highlights.blue - 128) * highlightWeight
            pixels[i] = Color.argb(Color.alpha(p), r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
        }

        canvas.drawBitmap(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    override fun clone(): AdaptiveFilter = ColorBalanceFilter().also(::copyParametersTo)
}
