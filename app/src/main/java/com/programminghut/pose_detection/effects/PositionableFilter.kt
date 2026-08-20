package com.programminghut.pose_detection.effects

/** A filter with an anchor expressed in source-normalized coordinates. */
interface PositionableFilter {
    fun setNormalizedPosition(x: Float, y: Float)
    fun normalizedPosition(): Pair<Float, Float>
}
