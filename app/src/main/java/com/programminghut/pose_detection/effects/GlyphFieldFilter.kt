package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.programminghut.pose_detection.R
import kotlin.math.max

/** Converts a movable image region into a deterministic field of code-like glyphs. */
class GlyphFieldFilter : AdaptiveFilter(
    id = "glyph_field",
    name = "Glyph Field",
    iconResId = R.drawable.ic_filter,
    description = "Trasforma una regione dell'immagine in numeri, lettere, HEX o ASCII. Spostala con TARGET MODE.",
    category = FilterCategory.TYPE
), PositionableFilter {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
    }
    private val backgroundPaint = Paint()

    init {
        // docs/03 Piano v7 K4 (punto 4): l'aspetto (alfabeto, colore, opacità,
        // contrasto, inversione, velocità) prima della geometria della regione — la
        // regione si può anche solo trascinare in TARGET MODE (PositionableFilter
        // sotto), gli slider di posizione/dimensione sono la via di riserva.
        parameters["glyphSet"] = FilterParameter.Choice(
            "glyphSet", "Glyph set", "Scegli l'alfabeto visuale", 0,
            listOf("01", "HEX", "A–Z", "ASCII")
        )
        parameters["glyphColor"] = FilterParameter.ColorRGB(
            "glyphColor", "Colore glyph", "Colore del campo tipografico", 157, 255, 0
        )
        parameters["opacity"] = FilterParameter.Slider(
            "opacity", "Opacità glyph", "Opacità dei caratteri", 235f, 20f, 255f, 5f
        )
        parameters["contrast"] = FilterParameter.Slider(
            "contrast", "Contrasto glyph", "Aumenta la separazione tra livelli", 1.2f, 0.5f, 3f, 0.1f
        )
        parameters["invert"] = FilterParameter.Toggle(
            "invert", "Inverti", "Scambia zone chiare e scure", false
        )
        parameters["motion"] = FilterParameter.Slider(
            "motion", "Velocità codice", "Fa scorrere l'alfabeto nel tempo", 1f, 0f, 8f, 0.25f
        )
        parameters["glyphSize"] = FilterParameter.Slider(
            "glyphSize", "Dimensione glyph", "Dimensione delle celle in pixel", 24f, 12f, 72f, 2f
        )
        parameters["backgroundAlpha"] = FilterParameter.Slider(
            "backgroundAlpha", "Fondo", "Opacità del fondo dietro ai glyph", 210f, 0f, 255f, 5f
        )
        parameters["regionWidth"] = FilterParameter.Slider(
            "regionWidth", "Larghezza regione", "Percentuale della sorgente trasformata", 0.58f, 0.15f, 1f, 0.05f
        )
        parameters["regionHeight"] = FilterParameter.Slider(
            "regionHeight", "Altezza regione", "Percentuale della sorgente trasformata", 0.58f, 0.15f, 1f, 0.05f
        )
        parameters["centerX"] = FilterParameter.Slider(
            "centerX", "Posizione X", "Centro orizzontale normalizzato", 0.5f, 0f, 1f, 0.01f
        )
        parameters["centerY"] = FilterParameter.Slider(
            "centerY", "Posizione Y", "Centro verticale normalizzato", 0.5f, 0f, 1f, 0.01f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val centerX = slider("centerX")
        val centerY = slider("centerY")
        val widthFraction = slider("regionWidth")
        val heightFraction = slider("regionHeight")
        val regionWidth = (bitmap.width * widthFraction).toInt().coerceIn(2, bitmap.width)
        val regionHeight = (bitmap.height * heightFraction).toInt().coerceIn(2, bitmap.height)
        val left = (bitmap.width * centerX - regionWidth / 2f).toInt().coerceIn(0, bitmap.width - regionWidth)
        val top = (bitmap.height * centerY - regionHeight / 2f).toInt().coerceIn(0, bitmap.height - regionHeight)
        val region = Rect(left, top, left + regionWidth, top + regionHeight)

        val glyphSize = slider("glyphSize").coerceAtLeast(10f)
        val columns = (regionWidth / glyphSize).toInt().coerceIn(2, 96)
        val rows = (regionHeight / glyphSize).toInt().coerceIn(2, 128)
        val sampled = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888)
        val sampleCanvas = Canvas(sampled)
        sampleCanvas.drawBitmap(bitmap, region, Rect(0, 0, columns, rows), null)
        val pixels = IntArray(columns * rows)
        sampled.getPixels(pixels, 0, columns, 0, 0, columns, rows)
        sampled.recycle()

        val color = parameters["glyphColor"] as FilterParameter.ColorRGB
        val opacity = slider("opacity").toInt().coerceIn(0, 255)
        val backgroundAlpha = slider("backgroundAlpha").toInt().coerceIn(0, 255)
        val contrast = slider("contrast")
        val invert = (parameters["invert"] as FilterParameter.Toggle).enabled
        val ramp = glyphRamp()
        val motion = slider("motion")
        val offset = ((FrameClock.timeMs / 80L) * motion).toInt()

        backgroundPaint.color = Color.argb(backgroundAlpha, 7, 8, 7)
        canvas.drawRect(RectF(region), backgroundPaint)
        textPaint.color = Color.argb(opacity, color.red, color.green, color.blue)
        textPaint.textSize = regionHeight.toFloat() / rows * 1.05f
        val cellWidth = regionWidth.toFloat() / columns
        val rowHeight = regionHeight.toFloat() / rows
        textPaint.textScaleX = 1f
        val glyphWidth = max(1f, textPaint.measureText("M"))
        textPaint.textScaleX = max(0.35f, cellWidth / glyphWidth)

        canvas.save()
        canvas.clipRect(region)
        for (row in 0 until rows) {
            val line = StringBuilder(columns)
            for (column in 0 until columns) {
                val pixel = pixels[row * columns + column]
                var luminance = (Color.red(pixel) * 0.2126f +
                    Color.green(pixel) * 0.7152f + Color.blue(pixel) * 0.0722f) / 255f
                luminance = ((luminance - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                if (invert) luminance = 1f - luminance
                val baseIndex = (luminance * (ramp.length - 1)).toInt()
                line.append(ramp[(baseIndex + offset + row + column) % ramp.length])
            }
            canvas.drawText(line.toString(), region.left.toFloat(), region.top + (row + 0.88f) * rowHeight, textPaint)
        }
        canvas.restore()
    }

    override fun setNormalizedPosition(x: Float, y: Float) {
        updateParameter("centerX", x.coerceIn(0f, 1f))
        updateParameter("centerY", y.coerceIn(0f, 1f))
    }

    override fun normalizedPosition(): Pair<Float, Float> = slider("centerX") to slider("centerY")

    override fun clone(): AdaptiveFilter = GlyphFieldFilter().also(::copyParametersTo)

    private fun slider(key: String) = (parameters[key] as FilterParameter.Slider).value

    private fun glyphRamp(): String = when (
        (parameters["glyphSet"] as FilterParameter.Choice).getSelectedOption()
    ) {
        "01" -> "01001101"
        "HEX" -> "0123456789ABCDEF"
        "A–Z" -> "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        else -> " .:-=+*#%@"
    }
}
