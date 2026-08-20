package com.programminghut.pose_detection.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPoint
import com.programminghut.pose_detection.timeline.DropPreset
import kotlin.math.abs
import kotlin.math.sqrt

/** TheDrop-specific envelope editor. No generic chart dependency models this interaction. */
class DropCurveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val ink = Color.rgb(7, 8, 7)
    private val paper = Color.rgb(242, 242, 233)
    private val acid = Color.rgb(157, 255, 0)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(55, 242, 242, 233)
        strokeWidth = density
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = acid
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeJoin = Paint.Join.MITER
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(32, 157, 255, 0)
        style = Paint.Style.FILL
    }
    private val pointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = paper
        style = Paint.Style.FILL
    }
    private val playheadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 255, 79, 61)
        strokeWidth = 2f * density
    }
    private val offBandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(72, 255, 79, 61)
        style = Paint.Style.FILL
    }
    private val selectedPointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = acid
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(170, 242, 242, 233)
        textSize = 9f * density
        typeface = android.graphics.Typeface.MONOSPACE
    }

    private val plot = RectF()
    private var curve = DropCurve.preset(DropPreset.DROP_01)
    private var playhead = 0f
    private var draggedPoint = -1
    private var selectedPoint = -1

    var allowPointCreation: Boolean = false
    var onRequestExpand: (() -> Unit)? = null
    var onPointSelected: ((Int) -> Unit)? = null

    var onCurveChanged: ((DropCurve) -> Unit)? = null

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean = true

            override fun onLongPress(event: MotionEvent) {
                if (draggedPoint < 0) onRequestExpand?.invoke()
            }

            override fun onDoubleTap(event: MotionEvent): Boolean {
                if (!allowPointCreation || !plot.contains(event.x, event.y)) return false
                addPointAt(event.x, event.y)
                return true
            }
        }
    )

    fun setCurve(value: DropCurve) {
        curve = value
        selectedPoint = selectedPoint.coerceAtMost(curve.points.lastIndex)
        invalidate()
    }

    fun getCurve(): DropCurve = curve

    fun setPlayhead(normalizedPosition: Float) {
        playhead = normalizedPosition.coerceIn(0f, 1f)
        invalidate()
    }

    fun addPointAtPlayhead(): Boolean {
        val before = curve.points.size
        val time = playhead.coerceIn(DropCurve.MIN_POINT_GAP, 1f - DropCurve.MIN_POINT_GAP)
        curve = curve.addPoint(time)
        if (curve.points.size == before) return false
        selectedPoint = curve.points.indexOfFirst { abs(it.time - time) < DropCurve.MIN_POINT_GAP }
        onPointSelected?.invoke(selectedPoint)
        onCurveChanged?.invoke(curve)
        invalidate()
        return true
    }

    fun removeSelectedPoint(): Boolean {
        if (selectedPoint <= 0 || selectedPoint >= curve.points.lastIndex) return false
        val updated = curve.removePoint(selectedPoint)
        if (updated.points.size == curve.points.size) return false
        curve = updated
        selectedPoint = -1
        onPointSelected?.invoke(-1)
        onCurveChanged?.invoke(curve)
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(ink)
        plot.set(32f * density, 14f * density, width - 12f * density, height - 24f * density)
        if (plot.width() <= 0f || plot.height() <= 0f) return

        for (index in 0..8) {
            val x = plot.left + plot.width() * index / 8f
            canvas.drawLine(x, plot.top, x, plot.bottom, gridPaint)
        }
        for (index in 0..4) {
            val y = plot.top + plot.height() * index / 4f
            canvas.drawLine(plot.left, y, plot.right, y, gridPaint)
        }


        val offRatio = sqrt(DropCurve.FILTERS_OFF_THRESHOLD / DropCurve.MAX_ENERGY)
        val offTop = plot.bottom - offRatio * plot.height()
        canvas.drawRect(plot.left, offTop, plot.right, plot.bottom, offBandPaint)
        canvas.drawText("FILTERS OFF", plot.left + 5f * density, plot.bottom - 5f * density, labelPaint)

        val line = Path()
        curve.points.forEachIndexed { index, point ->
            val x = xFor(point)
            val y = yFor(point)
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        val fill = Path(line).apply {
            lineTo(plot.right, plot.bottom)
            lineTo(plot.left, plot.bottom)
            close()
        }
        canvas.drawPath(fill, fillPaint)
        canvas.drawPath(line, linePaint)

        curve.points.forEachIndexed { index, point ->
            val half = if (index == draggedPoint) 6f * density else 4f * density
            canvas.drawRect(xFor(point) - half, yFor(point) - half, xFor(point) + half, yFor(point) + half, pointPaint)
            if (index == selectedPoint) {
                val selectionHalf = half + 4f * density
                canvas.drawRect(
                    xFor(point) - selectionHalf,
                    yFor(point) - selectionHalf,
                    xFor(point) + selectionHalf,
                    yFor(point) + selectionHalf,
                    selectedPointPaint
                )
            }
        }

        val playheadX = plot.left + plot.width() * playhead
        canvas.drawLine(playheadX, plot.top, playheadX, plot.bottom, playheadPaint)
        canvas.drawText("ENERGY", 4f * density, plot.top + 8f * density, labelPaint)
        canvas.drawText("TIME  →", plot.right - 48f * density, height - 6f * density, labelPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                draggedPoint = nearestPoint(event.x, event.y)
                selectedPoint = draggedPoint
                onPointSelected?.invoke(selectedPoint)
                if (draggedPoint >= 0) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    updateDraggedPoint(event.x, event.y)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggedPoint >= 0) updateDraggedPoint(event.x, event.y)
                return draggedPoint >= 0
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                draggedPoint = -1
                invalidate()
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun nearestPoint(x: Float, y: Float): Int {
        val radius = 28f * density
        var best = -1
        var bestDistance = Float.MAX_VALUE
        curve.points.forEachIndexed { index, point ->
            val distance = abs(xFor(point) - x) + abs(yFor(point) - y)
            if (distance < radius && distance < bestDistance) {
                best = index
                bestDistance = distance
            }
        }
        return best
    }

    private fun updateDraggedPoint(x: Float, y: Float) {
        val time = ((x - plot.left) / plot.width()).coerceIn(0f, 1f)
        val ratio = (1f - (y - plot.top) / plot.height()).coerceIn(0f, 1f)
        // Quadratic mapping leaves usable vertical space around 0..1x while still reaching 6x.
        val energy = DropCurve.MAX_ENERGY * ratio * ratio
        curve = curve.movePoint(draggedPoint, time, energy)
        onCurveChanged?.invoke(curve)
        invalidate()
    }

    private fun xFor(point: DropPoint) = plot.left + point.time * plot.width()

    private fun yFor(point: DropPoint): Float {
        val ratio = sqrt((point.energy / DropCurve.MAX_ENERGY).coerceIn(0f, 1f))
        return plot.bottom - ratio * plot.height()
    }

    private fun addPointAt(x: Float, y: Float) {
        val time = ((x - plot.left) / plot.width()).coerceIn(0f, 1f)
        val ratio = (1f - (y - plot.top) / plot.height()).coerceIn(0f, 1f)
        val updated = curve.addPoint(time, DropCurve.MAX_ENERGY * ratio * ratio)
        if (updated.points.size == curve.points.size) return
        curve = updated
        selectedPoint = curve.points.indexOfFirst { abs(it.time - time) < DropCurve.MIN_POINT_GAP }
        onPointSelected?.invoke(selectedPoint)
        onCurveChanged?.invoke(curve)
        invalidate()
    }
}
