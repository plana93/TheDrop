package com.programminghut.pose_detection.effects

import com.programminghut.pose_detection.timeline.DropCurve

/**
 * Global frame clock to drive time-based animations deterministically during export.
 * Call setTimeMs(...) once per frame before rendering.
 */
object FrameClock {
    @Volatile
    var timeMs: Long = 0L
        private set

    @Volatile
    var projectTimeMs: Long = 0L
        private set

    @Volatile
    var energy: Float = 1f
        private set

    /** Normalized project position (0..1) as of the last [setProjectTimeMs] call. Layers
     * evaluate their own curve at this same point so every layer stays in sync with the
     * single real playback position, even though each gets a different resulting energy. */
    @Volatile
    var normalizedTime: Float = 0f
        private set

    val filtersEnabled: Boolean
        get() = energy > DropCurve.FILTERS_OFF_THRESHOLD

    /**
     * Set the current frame time in milliseconds. Named differently than the property
     * setter to avoid a JVM signature clash with the generated `setTimeMs` for the
     * `timeMs` var.
     */
    @Synchronized
    fun setFrameTimeMs(ms: Long) {
        timeMs = ms
        projectTimeMs = ms
        energy = 1f
    }

    /** Set preview/export time from the same immutable project curve. */
    @Synchronized
    fun setProjectTimeMs(positionMs: Long, durationMs: Long, curve: DropCurve) {
        projectTimeMs = positionMs.coerceAtLeast(0L)
        normalizedTime = if (durationMs > 0L) {
            projectTimeMs.toFloat() / durationMs.toFloat()
        } else {
            0f
        }
        energy = curve.energyAt(normalizedTime)
        timeMs = curve.creativeTimeMs(projectTimeMs, durationMs)
    }

    /**
     * Temporarily overrides [energy] for the duration of [block], then restores it.
     * Lets a layer apply its own effective energy (master × layer curve) to its filters
     * without changing how any individual filter reads the clock — every filter already
     * reads [energy] as a plain field, so this needs no per-filter changes.
     */
    @Synchronized
    fun withEnergyOverride(value: Float, block: () -> Unit) {
        val previous = energy
        energy = value
        try {
            block()
        } finally {
            energy = previous
        }
    }
}
