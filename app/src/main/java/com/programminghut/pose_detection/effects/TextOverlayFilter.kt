package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.programminghut.pose_detection.R

/**
 * docs/03 Piano v7 K6 (punto 7): testo come oggetto animabile — non un filtro che
 * trasforma i pixel sotto di lui, un elemento grafico sovrapposto che si comporta
 * come ogni altro oggetto dell'editor: istanza propria, parametri, curva,
 * [PositionableFilter] per il drag in TARGET MODE, [RecordedMotion] per registrarne
 * il movimento (H4) — nessuna infrastruttura nuova, la stessa che già serve
 * `SignalTargetFilter`/`GlyphFieldFilter`.
 */
class TextOverlayFilter : AdaptiveFilter(
    id = "text_overlay",
    name = "Text",
    iconResId = R.drawable.ic_filter,
    description = "Testo sovrapposto, trascinabile, ruotabile e scalabile — con banda colorata opzionale.",
    category = FilterCategory.TYPE
), PositionableFilter {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val backgroundPaint = Paint()
    private val textBounds = Rect()

    init {
        parameters["text"] = FilterParameter.Text(
            "text", "Testo", "Il testo da mostrare", "TEXT"
        )
        parameters["style"] = FilterParameter.Choice(
            "style", "Stile", "Font e spessore del testo", 0,
            listOf("Monospace Bold", "Sans Black", "Serif")
        )
        parameters["fontSize"] = FilterParameter.Slider(
            "fontSize", "Dimensione", "Dimensione del testo in pixel", 64f, 16f, 240f, 4f
        )
        parameters["textColor"] = FilterParameter.ColorRGB(
            "textColor", "Colore testo", "Colore del testo", 242, 242, 233
        )
        parameters["backgroundEnabled"] = FilterParameter.Toggle(
            "backgroundEnabled", "Banda colorata", "Aggiunge una banda dietro al testo", false
        )
        parameters["backgroundColor"] = FilterParameter.ColorRGB(
            "backgroundColor", "Colore banda", "Colore della banda dietro al testo", 157, 255, 0
        )
        parameters["backgroundOpacity"] = FilterParameter.Slider(
            "backgroundOpacity", "Opacità banda", "Opacità della banda", 255f, 40f, 255f, 5f
        )
        parameters["rotation"] = FilterParameter.Slider(
            "rotation", "Rotazione", "Rotazione in gradi", 0f, -180f, 180f, 5f
        )
        parameters["scale"] = FilterParameter.Slider(
            "scale", "Scala", "Fattore di scala del testo", 1f, 0.3f, 3f, 0.1f
        )
        // docs/03 Piano v7 K4 (punto 4): posizione in fondo — si trascina a dito in
        // TARGET MODE (PositionableFilter sotto), gli slider sono la via di riserva.
        parameters["centerX"] = FilterParameter.Slider(
            "centerX", "Posizione X", "Centro orizzontale normalizzato", 0.5f, 0f, 1f, 0.01f
        )
        parameters["centerY"] = FilterParameter.Slider(
            "centerY", "Posizione Y", "Centro verticale normalizzato", 0.5f, 0f, 1f, 0.01f
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val text = (parameters["text"] as FilterParameter.Text).value
        if (text.isBlank()) return

        val fontSize = slider("fontSize")
        val textColor = parameters["textColor"] as FilterParameter.ColorRGB
        val backgroundEnabled = (parameters["backgroundEnabled"] as FilterParameter.Toggle).enabled
        val backgroundColor = parameters["backgroundColor"] as FilterParameter.ColorRGB
        val backgroundOpacity = slider("backgroundOpacity").toInt().coerceIn(0, 255)
        val rotation = slider("rotation")
        val scale = slider("scale")
        val cx = slider("centerX") * bitmap.width
        val cy = slider("centerY") * bitmap.height

        textPaint.typeface = typefaceFor((parameters["style"] as FilterParameter.Choice).selectedIndex)
        textPaint.textSize = fontSize
        textPaint.color = textColor.getColor()
        textPaint.getTextBounds(text, 0, text.length, textBounds)
        val textWidth = textPaint.measureText(text)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotation)
        canvas.scale(scale, scale)

        if (backgroundEnabled) {
            val padding = fontSize * 0.3f
            backgroundPaint.color = Color.argb(backgroundOpacity, backgroundColor.red, backgroundColor.green, backgroundColor.blue)
            canvas.drawRect(
                -textWidth / 2f - padding,
                textBounds.top - padding,
                textWidth / 2f + padding,
                textBounds.bottom + padding,
                backgroundPaint
            )
        }

        canvas.drawText(text, -textWidth / 2f, -textBounds.exactCenterY(), textPaint)
        canvas.restore()
    }

    override fun setNormalizedPosition(x: Float, y: Float) {
        updateParameter("centerX", x.coerceIn(0f, 1f))
        updateParameter("centerY", y.coerceIn(0f, 1f))
    }

    override fun normalizedPosition(): Pair<Float, Float> = slider("centerX") to slider("centerY")

    override fun clone(): AdaptiveFilter = TextOverlayFilter().also(::copyParametersTo)

    private fun slider(key: String) = (parameters[key] as FilterParameter.Slider).value

    // Typeface.create(family, weight, italic) — pesi oltre BOLD — richiede API 28+;
    // questo progetto ha minSdk 24, quindi solo gli stili classici (NORMAL/BOLD/
    // ITALIC/BOLD_ITALIC), disponibili da sempre.
    private fun typefaceFor(styleIndex: Int): Typeface = when (styleIndex) {
        1 -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        2 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        else -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
}
