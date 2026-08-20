package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.programminghut.pose_detection.R
import kotlin.math.min
import kotlin.math.sin

/** A movable, time-modulated technical reticle for direct canvas interaction. */
class SignalTargetFilter : AdaptiveFilter(
    id = "signal_target",
    name = "Signal Target",
    iconResId = R.drawable.ic_glow_dots,
    description = "Un bersaglio tecnico trascinabile sul canvas, modulato dalla Drop Curve.",
    category = FilterCategory.TARGET
), PositionableFilter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }

    init {
        // docs/03 Piano v7 K4 (punto 4): l'aspetto prima della posizione — centerX/Y
        // si trascinano comunque a dito in TARGET MODE (PositionableFilter sotto),
        // gli slider sono la via di riserva, non la prima cosa da regolare.
        parameters["size"] = FilterParameter.Slider("size", "Dimensione", "Raggio del segnale", 130f, 30f, 420f, 10f)
        parameters["rings"] = FilterParameter.Slider("rings", "Anelli", "Numero di anelli", 4f, 1f, 12f, 1f)
        parameters["lineWidth"] = FilterParameter.Slider("lineWidth", "Spessore", "Spessore delle linee", 4f, 1f, 18f, 1f)
        parameters["color"] = FilterParameter.ColorRGB("color", "Colore", "Colore del segnale", 157, 255, 0)
        parameters["opacity"] = FilterParameter.Slider("opacity", "Opacità", "Opacità del segnale", 220f, 20f, 255f, 5f)
        parameters["pulse"] = FilterParameter.Slider("pulse", "Velocità pulse", "Velocità di espansione", 1.2f, 0f, 8f, 0.2f)
        parameters["centerX"] = FilterParameter.Slider("centerX", "Posizione X", "Centro orizzontale", 0.5f, 0f, 1f, 0.01f)
        parameters["centerY"] = FilterParameter.Slider("centerY", "Posizione Y", "Centro verticale", 0.5f, 0f, 1f, 0.01f)
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val x = slider("centerX") * bitmap.width
        val y = slider("centerY") * bitmap.height
        val maxRadius = slider("size").coerceAtMost(min(bitmap.width, bitmap.height) * 0.48f)
        val ringCount = slider("rings").toInt().coerceIn(1, 12)
        val color = parameters["color"] as FilterParameter.ColorRGB
        val alpha = slider("opacity").toInt().coerceIn(0, 255)
        val phase = (FrameClock.timeMs / 1_000f) * slider("pulse")
        val pulseOffset = ((sin(phase) + 1f) * 0.06f + 0.88f)

        paint.color = Color.argb(alpha, color.red, color.green, color.blue)
        paint.strokeWidth = slider("lineWidth")
        for (index in 1..ringCount) {
            val radius = maxRadius * index / ringCount * pulseOffset
            canvas.drawCircle(x, y, radius, paint)
        }
        val arm = maxRadius * 1.18f
        canvas.drawLine(x - arm, y, x - maxRadius * 0.35f, y, paint)
        canvas.drawLine(x + maxRadius * 0.35f, y, x + arm, y, paint)
        canvas.drawLine(x, y - arm, x, y - maxRadius * 0.35f, paint)
        canvas.drawLine(x, y + maxRadius * 0.35f, x, y + arm, paint)
        canvas.drawRect(x - 4f, y - 4f, x + 4f, y + 4f, paint)
    }

    override fun setNormalizedPosition(x: Float, y: Float) {
        updateParameter("centerX", x.coerceIn(0f, 1f))
        updateParameter("centerY", y.coerceIn(0f, 1f))
    }

    override fun normalizedPosition(): Pair<Float, Float> = slider("centerX") to slider("centerY")

    override fun clone(): AdaptiveFilter = SignalTargetFilter().also(::copyParametersTo)

    private fun slider(key: String) = (parameters[key] as FilterParameter.Slider).value
}
