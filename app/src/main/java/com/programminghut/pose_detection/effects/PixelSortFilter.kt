package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.programminghut.pose_detection.R

/** Sorts runs of pixels above a brightness threshold along rows or columns — the definitive glitch/VJ streak look. */
class PixelSortFilter : AdaptiveFilter(
    id = "pixel_sort",
    name = "Pixel Sort",
    iconResId = R.drawable.ic_filter,
    description = "Ordina per luminosità le sequenze di pixel sopra soglia, creando le striature tipiche del glitch.",
    category = FilterCategory.DISTORT
) {
    init {
        parameters["threshold"] = FilterParameter.Slider(
            paramKey = "threshold",
            paramDisplayName = "Soglia",
            paramDescription = "Luminosità minima perché un pixel entri nell'ordinamento",
            value = 140f,
            min = 0f,
            max = 250f,
            step = 5f
        )
        parameters["direction"] = FilterParameter.Choice(
            paramKey = "direction",
            paramDisplayName = "Direzione",
            paramDescription = "Ordina lungo righe o colonne",
            selectedIndex = 0,
            options = listOf("Orizzontale", "Verticale")
        )
        parameters["descending"] = FilterParameter.Toggle(
            paramKey = "descending",
            paramDisplayName = "Inverti ordine",
            paramDescription = "Ordina dal più chiaro al più scuro",
            enabled = false
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val baseThreshold = (parameters["threshold"] as FilterParameter.Slider).value
        val vertical = (parameters["direction"] as FilterParameter.Choice).selectedIndex == 1
        val descending = (parameters["descending"] as FilterParameter.Toggle).enabled
        // Higher Drop Curve energy lowers the threshold: more of the frame sorts as the drop builds.
        val energy = FrameClock.energy.coerceIn(0f, 2.5f)
        val threshold = (baseThreshold - energy * 30f).coerceIn(0f, 255f)

        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        if (vertical) {
            val column = IntArray(height)
            for (x in 0 until width) {
                for (y in 0 until height) column[y] = pixels[y * width + x]
                sortRuns(column, threshold, descending)
                for (y in 0 until height) pixels[y * width + x] = column[y]
            }
        } else {
            val row = IntArray(width)
            for (y in 0 until height) {
                val base = y * width
                for (x in 0 until width) row[x] = pixels[base + x]
                sortRuns(row, threshold, descending)
                for (x in 0 until width) pixels[base + x] = row[x]
            }
        }

        canvas.drawBitmap(Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888), 0f, 0f, null)
    }

    /** Sorts contiguous runs of pixels whose luminance is >= [threshold], leaving darker gaps untouched. */
    private fun sortRuns(line: IntArray, threshold: Float, descending: Boolean) {
        var start = -1
        for (i in line.indices) {
            val bright = luminance(line[i]) >= threshold
            if (bright && start < 0) {
                start = i
            } else if (!bright && start >= 0) {
                sortRange(line, start, i, descending)
                start = -1
            }
        }
        if (start >= 0) sortRange(line, start, line.size, descending)
    }

    private fun sortRange(line: IntArray, from: Int, to: Int, descending: Boolean) {
        if (to - from < 2) return
        val slice = line.copyOfRange(from, to)
        val sorted = if (descending) slice.sortedByDescending { luminance(it) } else slice.sortedBy { luminance(it) }
        for (i in sorted.indices) line[from + i] = sorted[i]
    }

    private fun luminance(pixel: Int): Float =
        Color.red(pixel) * 0.2126f + Color.green(pixel) * 0.7152f + Color.blue(pixel) * 0.0722f

    override fun clone(): AdaptiveFilter = PixelSortFilter().also(::copyParametersTo)
}
