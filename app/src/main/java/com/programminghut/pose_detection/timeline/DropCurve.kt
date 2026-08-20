package com.programminghut.pose_detection.timeline

import kotlin.math.max
import kotlin.math.min

/**
 * A control point on TheDrop's creative timeline.
 *
 * [time] is normalized in 0..1. [energy] is a speed multiplier for time-based
 * effects. Keeping this model free from Android makes preview and export share
 * exactly the same evaluator.
 */
data class DropPoint(
    val time: Float,
    val energy: Float
)

enum class DropPreset(val label: String) {
    DROP_01("DROP/01"),
    BUILD("BUILD"),
    PULSE("PULSE"),
    FLAT("FLAT")
}

class DropCurve private constructor(
    val points: List<DropPoint>
) {
    fun filtersEnabledAt(normalizedTime: Float): Boolean =
        energyAt(normalizedTime) > FILTERS_OFF_THRESHOLD

    fun energyAt(normalizedTime: Float): Float {
        val t = normalizedTime.coerceIn(0f, 1f)
        val rightIndex = points.indexOfFirst { it.time >= t }
        if (rightIndex <= 0) return points.first().energy

        val left = points[rightIndex - 1]
        val right = points[rightIndex]
        val segment = right.time - left.time
        if (segment <= 0f) return right.energy

        val amount = (t - left.time) / segment
        return left.energy + (right.energy - left.energy) * amount
    }

    /**
     * Integrates the energy envelope from 0 to [normalizedTime]. The resulting
     * value is used as a deterministic creative clock: a higher curve makes
     * effects evolve faster without changing the source media duration.
     */
    fun integratedEnergyAt(normalizedTime: Float): Float {
        val end = normalizedTime.coerceIn(0f, 1f)
        if (end <= 0f) return 0f

        var area = 0f
        for (index in 0 until points.lastIndex) {
            val left = points[index]
            val right = points[index + 1]
            if (end <= left.time) break

            val segmentEnd = min(end, right.time)
            val width = segmentEnd - left.time
            if (width > 0f) {
                val endEnergy = energyAt(segmentEnd)
                area += width * (left.energy + endEnergy) / 2f
            }
            if (end <= right.time) break
        }
        return area
    }

    fun creativeTimeMs(positionMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        val normalizedTime = positionMs.toFloat() / durationMs.toFloat()
        return (integratedEnergyAt(normalizedTime) * durationMs).toLong()
    }

    fun movePoint(index: Int, time: Float, energy: Float): DropCurve {
        if (index !in points.indices) return this
        val previousTime = points.getOrNull(index - 1)?.time ?: 0f
        val nextTime = points.getOrNull(index + 1)?.time ?: 1f
        val fixedTime = when (index) {
            0 -> 0f
            points.lastIndex -> 1f
            else -> time.coerceIn(previousTime + MIN_POINT_GAP, nextTime - MIN_POINT_GAP)
        }
        val updated = points.toMutableList()
        updated[index] = DropPoint(fixedTime, energy.coerceIn(MIN_ENERGY, MAX_ENERGY))
        return create(updated)
    }

    fun addPoint(time: Float, energy: Float = energyAt(time)): DropCurve {
        if (points.size >= MAX_POINTS) return this
        val fixedTime = time.coerceIn(MIN_POINT_GAP, 1f - MIN_POINT_GAP)
        if (points.any { kotlin.math.abs(it.time - fixedTime) < MIN_POINT_GAP }) return this
        return create(points + DropPoint(fixedTime, energy.coerceIn(MIN_ENERGY, MAX_ENERGY)))
    }

    fun removePoint(index: Int): DropCurve {
        if (index <= 0 || index >= points.lastIndex) return this
        return create(points.filterIndexed { pointIndex, _ -> pointIndex != index })
    }

    /** Plain-text round-trip for persistence (docs/03 Piano v5 I4) — no JSON dependency needed yet. */
    fun serialize(): String = points.joinToString(";") { "${it.time},${it.energy}" }

    companion object {
        const val MIN_ENERGY = 0f
        const val MAX_ENERGY = 6f
        const val FILTERS_OFF_THRESHOLD = 0.15f
        const val MIN_POINT_GAP = 0.005f
        const val MAX_POINTS = 24

        fun create(input: List<DropPoint>): DropCurve {
            val sanitized = input
                .map {
                    DropPoint(
                        time = it.time.coerceIn(0f, 1f),
                        energy = it.energy.coerceIn(MIN_ENERGY, MAX_ENERGY)
                    )
                }
                .sortedBy { it.time }
                .fold(mutableListOf<DropPoint>()) { result, point ->
                    if (result.lastOrNull()?.time == point.time) {
                        result[result.lastIndex] = point
                    } else {
                        result.add(point)
                    }
                    result
                }

            val withStart = if (sanitized.firstOrNull()?.time != 0f) {
                listOf(DropPoint(0f, sanitized.firstOrNull()?.energy ?: 1f)) + sanitized
            } else {
                sanitized
            }
            val complete = if (withStart.lastOrNull()?.time != 1f) {
                withStart + DropPoint(1f, withStart.lastOrNull()?.energy ?: 1f)
            } else {
                withStart
            }
            return DropCurve(complete)
        }

        /** Inverse of [serialize]. Falls back to FLAT on any malformed/corrupt input — a
         * bad saved curve must never crash a restore (docs/03 Piano v5 I4). */
        fun deserialize(serialized: String): DropCurve {
            if (serialized.isBlank()) return preset(DropPreset.FLAT)
            return try {
                val points = serialized.split(";").map { entry ->
                    val (t, e) = entry.split(",")
                    DropPoint(t.toFloat(), e.toFloat())
                }
                if (points.isEmpty()) preset(DropPreset.FLAT) else create(points)
            } catch (_: Exception) {
                preset(DropPreset.FLAT)
            }
        }

        fun preset(preset: DropPreset): DropCurve = when (preset) {
            DropPreset.DROP_01 -> create(
                listOf(
                    DropPoint(0.00f, 0.30f),
                    DropPoint(0.45f, 0.50f),
                    DropPoint(0.70f, 0.95f),
                    DropPoint(0.76f, 2.35f),
                    DropPoint(0.84f, 0.70f),
                    DropPoint(1.00f, 0.35f)
                )
            )
            DropPreset.BUILD -> create(
                listOf(
                    DropPoint(0.00f, 0.25f),
                    DropPoint(0.55f, 0.80f),
                    DropPoint(1.00f, 2.10f)
                )
            )
            DropPreset.PULSE -> create(
                listOf(
                    DropPoint(0.00f, 0.35f),
                    DropPoint(0.18f, 1.90f),
                    DropPoint(0.34f, 0.40f),
                    DropPoint(0.52f, 2.15f),
                    DropPoint(0.70f, 0.45f),
                    DropPoint(0.86f, 2.30f),
                    DropPoint(1.00f, 0.35f)
                )
            )
            DropPreset.FLAT -> create(
                listOf(DropPoint(0f, 1f), DropPoint(1f, 1f))
            )
        }
    }
}
