package com.programminghut.pose_detection.effects

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.programminghut.pose_detection.R
import kotlin.math.PI
import kotlin.math.sin

/** docs/03 Piano v7 K5 (punto 6): deforma l'immagine con un'onda sinusoidale animata,
 * via `canvas.drawBitmapMesh` — una griglia di vertici spostati, non un ricalcolo
 * pixel-per-pixel sulla CPU (stesso genere di tecnica economica già scelto per
 * l'increspatura d'acqua della home, K1, lì con AGSL perché serviva seguire un tocco;
 * qui basta una griglia fissa perché l'onda è uniforme su tutto il frame). */
class WaveDistortionFilter : AdaptiveFilter(
    id = "wave_distortion",
    name = "Wave",
    iconResId = R.drawable.ic_filter,
    description = "Deforma l'immagine con un'onda animata, orizzontale o verticale.",
    category = FilterCategory.DISTORT
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val meshDivisions = 24

    init {
        parameters["amplitude"] = FilterParameter.Slider(
            "amplitude", "Ampiezza", "Quanto si sposta l'immagine", 18f, 2f, 80f, 2f
        )
        parameters["frequency"] = FilterParameter.Slider(
            "frequency", "Frequenza", "Quante onde attraversano il frame", 3f, 0.5f, 10f, 0.5f
        )
        parameters["speed"] = FilterParameter.Slider(
            "speed", "Velocità", "Velocità di scorrimento dell'onda", 1.5f, 0f, 6f, 0.25f
        )
        parameters["direction"] = FilterParameter.Choice(
            "direction", "Direzione", "Asse lungo cui si propaga l'onda", 0, listOf("Orizzontale", "Verticale")
        )
    }

    override fun apply(canvas: Canvas, bitmap: Bitmap, poseKeypoints: FloatArray?) {
        val amplitude = (parameters["amplitude"] as FilterParameter.Slider).value
        val frequency = (parameters["frequency"] as FilterParameter.Slider).value
        val speed = (parameters["speed"] as FilterParameter.Slider).value
        val horizontal = (parameters["direction"] as FilterParameter.Choice).selectedIndex == 0
        val time = FrameClock.timeMs / 1000f

        val w = bitmap.width
        val h = bitmap.height
        val cols = meshDivisions
        val rows = meshDivisions
        val verts = FloatArray((cols + 1) * (rows + 1) * 2)
        var index = 0
        for (row in 0..rows) {
            val fy = row * h / rows.toFloat()
            for (col in 0..cols) {
                val fx = col * w / cols.toFloat()
                val phase = if (horizontal) (fy / h) else (fx / w)
                val wave = amplitude * sin(phase * frequency * 2 * PI + time * speed).toFloat()
                verts[index++] = if (horizontal) fx + wave else fx
                verts[index++] = if (horizontal) fy else fy + wave
            }
        }

        canvas.drawBitmapMesh(bitmap, cols, rows, verts, 0, null, 0, paint)
    }

    override fun clone(): AdaptiveFilter = WaveDistortionFilter().also(::copyParametersTo)
}
