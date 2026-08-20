package com.programminghut.pose_detection.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import com.programminghut.pose_detection.R
import com.programminghut.pose_detection.effects.AdaptiveFilter

/**
 * Live mini-preview for a filter (docs/02 4ter, docs/03 I5): renders the filter's
 * real `apply()` on a small shared sample image (a synthetic calibration figure,
 * not a photo — see `ensureSample()`), refreshed on a timer while
 * attached. Always accurate to the current parameters and to Drop Curve-driven
 * motion, unlike a pre-rendered thumbnail. Used both in the params panel (large)
 * and in the active-filter stack cards (small, replacing a static icon) — the
 * sample bitmap and the one-time pose detection are shared statically across
 * every instance so N active filters don't each decode/infer their own copy.
 */
class FilterPreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var filter: AdaptiveFilter? = null
        set(value) {
            field = value
            invalidate()
        }

    /**
     * Il media reale del progetto aperto, non il campione statico condiviso (docs/03
     * Piano v7 K4, punto 4): usato solo dal pannello parametri (una preview alla
     * volta, può permettersi il costo) — le card dello stack restano sul campione
     * condiviso, per non moltiplicare quel costo per ogni istanza attiva mostrata
     * insieme. `null` = comportamento invariato prima di K4.
     */
    var overrideSource: Bitmap? = null
        set(value) {
            field = value
            output = null // dimensioni potenzialmente diverse, il buffer va ricreato
            invalidate()
        }
    var overridePose: FloatArray? = null
        set(value) {
            field = value
            invalidate()
        }

    private val handler = Handler(Looper.getMainLooper())
    private var output: Bitmap? = null
    private var outputCanvas: Canvas? = null
    private val destRect = RectF()

    private val tickRunnable = object : Runnable {
        override fun run() {
            invalidate()
            handler.postDelayed(this, REFRESH_INTERVAL_MS)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureSample(resources)
        handler.postDelayed(tickRunnable, REFRESH_INTERVAL_MS)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(tickRunnable)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val activeFilter = filter ?: return
        val sample = overrideSource ?: sampleBitmap ?: return
        val pose = if (overrideSource != null) overridePose else sharedPoseKeypoints
        if (width <= 0 || height <= 0) return

        var buffer = output
        if (buffer == null || buffer.width != sample.width || buffer.height != sample.height) {
            buffer = Bitmap.createBitmap(sample.width, sample.height, Bitmap.Config.ARGB_8888)
            output = buffer
            outputCanvas = Canvas(buffer)
        }
        val bufferCanvas = outputCanvas ?: return
        bufferCanvas.drawBitmap(sample, 0f, 0f, null)
        try {
            activeFilter.apply(bufferCanvas, sample, pose)
        } catch (_: Exception) {
            // A filter mid-parameter-edit failing to render a preview must never crash the host.
        }

        // Fit within the view bounds preserving aspect ratio (letterbox), never stretch
        // (docs/03 Piano v5 J3 — the view's declared size rarely matches the sample's
        // own ratio, e.g. a 34dp-square card vs. a landscape photo).
        val viewRatio = width.toFloat() / height.toFloat()
        val bufferRatio = buffer.width.toFloat() / buffer.height.toFloat()
        if (bufferRatio > viewRatio) {
            val fittedHeight = width / bufferRatio
            val top = (height - fittedHeight) / 2f
            destRect.set(0f, top, width.toFloat(), top + fittedHeight)
        } else {
            val fittedWidth = height * bufferRatio
            val left = (width - fittedWidth) / 2f
            destRect.set(left, 0f, left + fittedWidth, height.toFloat())
        }
        canvas.drawBitmap(buffer, null, destRect, null)
    }

    companion object {
        private const val SAMPLE_WIDTH = 240
        private const val REFRESH_INTERVAL_MS = 120L

        @Volatile private var sampleBitmap: Bitmap? = null

        /** Pose for the shared sample, computed once by the hosting Activity (which already
         * owns the pose model) via [providePoseKeypoints]. Null until provided, or if the
         * model found no pose in the sample image — pose-dependent filters simply preview
         * the untouched sample in that case, same as before I5. The synthetic calibration
         * figure (20 agosto 2026) is flat-color, not a photo — MoveNet may find no pose in
         * it at all, which this null-handling already covers gracefully either way. */
        @Volatile private var sharedPoseKeypoints: FloatArray? = null

        @Synchronized
        private fun ensureSample(resources: Resources) {
            if (sampleBitmap != null) return
            // Synthetic mannequin/calibration figure, not a photo of anyone — replaced
            // 20 agosto 2026 (the original `base.jpeg` was a real personal photo, never
            // meant to ship as an app asset).
            val source = BitmapFactory.decodeResource(resources, R.drawable.sample_calibration_figure)
            val scale = SAMPLE_WIDTH.toFloat() / source.width
            sampleBitmap = Bitmap.createScaledBitmap(source, SAMPLE_WIDTH, (source.height * scale).toInt(), true).also {
                if (it !== source) source.recycle()
            }
        }

        /** Returns the shared sample bitmap, decoding it first if needed — used by the
         * Activity to run pose detection on the exact bitmap these previews render. */
        @Synchronized
        fun sampleBitmapFor(resources: Resources): Bitmap {
            ensureSample(resources)
            return sampleBitmap!!
        }

        fun providePoseKeypoints(keypoints: FloatArray?) {
            sharedPoseKeypoints = keypoints
        }
    }
}
