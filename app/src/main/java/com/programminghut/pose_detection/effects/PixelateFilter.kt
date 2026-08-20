package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import com.programminghut.pose_detection.R

/** docs/03 Piano v7 K5 (punto 6): mosaico classico — downscale poi upscale senza
 * filtro bilineare, così ogni blocco resta un colore piatto invece di sfumare. */
class PixelateFilter : AdaptiveFilter(
    id = "pixelate",
    name = "Pixelate",
    iconResId = R.drawable.ic_filter,
    description = "Riduce l'immagine a blocchi piatti, come un mosaico a bassa risoluzione.",
    category = FilterCategory.DISTORT
) {
    init {
        parameters["blockSize"] = FilterParameter.Slider(
            "blockSize", "Dimensione blocco", "Lato di ogni blocco in pixel", 16f, 2f, 100f, 2f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val blockSize = (parameters["blockSize"] as FilterParameter.Slider).value.toInt().coerceIn(2, 100)
        val smallWidth = (bitmap.width / blockSize).coerceAtLeast(1)
        val smallHeight = (bitmap.height / blockSize).coerceAtLeast(1)

        // filter=true qui (downscale, va bene sfumare) ma false nel passo successivo
        // (upscale, ogni blocco deve restare piatto — è tutto il senso dell'effetto).
        val small = Bitmap.createScaledBitmap(bitmap, smallWidth, smallHeight, true)
        val blocky = Bitmap.createScaledBitmap(small, bitmap.width, bitmap.height, false)
        canvas.drawBitmap(blocky, 0f, 0f, null)
    }

    override fun clone(): AdaptiveFilter = PixelateFilter().also(::copyParametersTo)
}
