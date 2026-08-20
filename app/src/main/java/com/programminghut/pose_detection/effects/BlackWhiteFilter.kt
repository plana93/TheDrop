package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): grayscale classico, con contrasto e una tinta
 * opzionale (seppia/cianotipo) invece di un semplice interruttore bianco/nero. */
class BlackWhiteFilter : AdaptiveFilter(
    id = "black_white",
    name = "Black & White",
    iconResId = R.drawable.ic_filter,
    description = "Desatura l'immagine, con contrasto regolabile e una tinta opzionale (seppia, cianotipo...).",
    category = FilterCategory.COLOR
) {
    private val colorMatrix = ColorMatrix()
    private val paint = Paint()

    init {
        parameters["contrast"] = FilterParameter.Slider(
            "contrast", "Contrasto", "Aumenta o diminuisce il contrasto", 1.1f, 0.5f, 2f, 0.1f
        )
        parameters["tintColor"] = FilterParameter.ColorRGB(
            "tintColor", "Tinta", "Colore della tinta (bianco = nessuna tinta)", 255, 255, 255
        )
        parameters["tintStrength"] = FilterParameter.Slider(
            "tintStrength", "Forza tinta", "Intensità della tinta sul grigio", 0f, 0f, 1f, 0.05f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val contrast = (parameters["contrast"] as FilterParameter.Slider).value
        val tint = parameters["tintColor"] as FilterParameter.ColorRGB
        val tintStrength = (parameters["tintStrength"] as FilterParameter.Slider).value

        colorMatrix.reset()
        val grayscale = ColorMatrix().apply { setSaturation(0f) }
        colorMatrix.postConcat(grayscale)

        val translate = (1f - contrast) * 128f
        val contrastMatrix = ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, contrast, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        ))
        colorMatrix.postConcat(contrastMatrix)

        if (tintStrength > 0f) {
            val inv = 1f - tintStrength
            val tintMatrix = ColorMatrix(floatArrayOf(
                inv, 0f, 0f, 0f, tint.red * tintStrength,
                0f, inv, 0f, 0f, tint.green * tintStrength,
                0f, 0f, inv, 0f, tint.blue * tintStrength,
                0f, 0f, 0f, 1f, 0f
            ))
            colorMatrix.postConcat(tintMatrix)
        }

        paint.colorFilter = ColorMatrixColorFilter(colorMatrix)
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
    }

    override fun clone(): AdaptiveFilter = BlackWhiteFilter().also(::copyParametersTo)
}
