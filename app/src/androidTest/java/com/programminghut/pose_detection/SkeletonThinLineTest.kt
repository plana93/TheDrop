package com.programminghut.pose_detection

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programminghut.pose_detection.effects.FilterParameter
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.effects.SkeletonFilter
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K2 (punto 2): il fondatore ha chiesto esplicitamente di verificare
 * che i valori bassi del nuovo minimo di `lineWidth` (0.5f, prima 2f) restino visibili
 * "alle diverse risoluzioni di preview ed export" — questo filtro disegna con uno
 * `strokeWidth` in pixel assoluti, mai scalato rispetto alla dimensione del canvas, per
 * cui la stessa linea è relativamente più sottile su un canvas grande (export) che su
 * uno piccolo (preview). Verificato su entrambe le taglie, non solo su una.
 */
@RunWith(AndroidJUnit4::class)
class SkeletonThinLineTest {

    private fun keypointsForShoulderLine(width: Int, height: Int): FloatArray {
        val keypoints = FloatArray(51)
        // Connection(5, 6, null) — "spalle", la connessione più semplice in modalità
        // Normale: due punti, nessuna logica di curvatura sinistra/destra da orchestrare.
        keypoints[5 * 3] = width * 0.25f
        keypoints[5 * 3 + 1] = height * 0.5f
        keypoints[5 * 3 + 2] = 1f
        keypoints[6 * 3] = width * 0.75f
        keypoints[6 * 3 + 1] = height * 0.5f
        keypoints[6 * 3 + 2] = 1f
        return keypoints
    }

    private fun paintedPixelCount(size: Int): Int {
        val filter = SkeletonFilter()
        (filter.parameters["lineWidth"] as FilterParameter.Slider).value = 0.5f
        (filter.parameters["glowEffect"] as FilterParameter.Toggle).enabled = false

        FrameClock.setFrameTimeMs(0L)

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLACK)
        filter.apply(Canvas(bitmap), bitmap, keypointsForShoulderLine(size, size))

        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        return pixels.count { it != Color.BLACK.toInt() }
    }

    @Test
    fun minimumLineWidth_staysVisibleOnASmallPreviewSizedCanvas() {
        assertTrue("A 0.5px stroke must still paint visible pixels on a 400x400 canvas", paintedPixelCount(400) > 0)
    }

    @Test
    fun minimumLineWidth_staysVisibleOnALargeExportSizedCanvas() {
        assertTrue("A 0.5px stroke must still paint visible pixels on a 2000x2000 canvas", paintedPixelCount(2000) > 0)
    }
}
