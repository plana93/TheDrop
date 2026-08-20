package com.programminghut.pose_detection.effects

/** One sampled touch position during a motion recording (docs/03 H4). */
data class MotionSample(val positionMs: Long, val x: Float, val y: Float)

/**
 * A continuously-sampled touch performance, not discrete keyframes the user
 * places by hand (docs/02 4quater): the gesture itself, recorded while the
 * timeline advances, becomes the animation. Evaluated by presentation
 * timestamp — same principle as [com.programminghut.pose_detection.timeline.DropCurve] —
 * so preview and export replay identically.
 */
data class RecordedMotion(val samples: List<MotionSample>) {

    /** Interpolated normalized position at [positionMs], or null if nothing was recorded. */
    fun positionAt(positionMs: Long): Pair<Float, Float>? {
        if (samples.isEmpty()) return null
        val first = samples.first()
        if (samples.size == 1 || positionMs <= first.positionMs) return first.x to first.y
        val last = samples.last()
        if (positionMs >= last.positionMs) return last.x to last.y

        val rightIndex = samples.indexOfFirst { it.positionMs >= positionMs }
        if (rightIndex <= 0) return first.x to first.y
        val left = samples[rightIndex - 1]
        val right = samples[rightIndex]
        val span = right.positionMs - left.positionMs
        val amount = if (span <= 0L) 0f else (positionMs - left.positionMs).toFloat() / span.toFloat()
        return (left.x + (right.x - left.x) * amount) to (left.y + (right.y - left.y) * amount)
    }

    /** Plain-text round-trip for persistence and undo/redo snapshots (docs/03 Piano v5 I6). */
    fun serialize(): String = samples.joinToString(";") { "${it.positionMs},${it.x},${it.y}" }

    companion object {
        /** Inverse of [serialize]. Null on blank/malformed input — a bad saved recording
         * must never crash a restore, same principle as `DropCurve.deserialize`. */
        fun deserialize(serialized: String): RecordedMotion? {
            if (serialized.isBlank()) return null
            return try {
                val samples = serialized.split(";").map { entry ->
                    val (positionMs, x, y) = entry.split(",")
                    MotionSample(positionMs.toLong(), x.toFloat(), y.toFloat())
                }
                if (samples.isEmpty()) null else RecordedMotion(samples)
            } catch (_: Exception) {
                null
            }
        }
    }
}
