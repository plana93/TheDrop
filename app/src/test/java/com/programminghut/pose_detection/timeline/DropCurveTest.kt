package com.programminghut.pose_detection.timeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DropCurveTest {
    @Test
    fun `interpolates energy between points`() {
        val curve = DropCurve.create(
            listOf(DropPoint(0f, 0.5f), DropPoint(1f, 1.5f))
        )

        assertEquals(1f, curve.energyAt(0.5f), 0.0001f)
    }

    @Test
    fun `clamps time and energy to the supported domain`() {
        val curve = DropCurve.create(
            listOf(DropPoint(-2f, -1f), DropPoint(3f, 9f))
        )

        assertEquals(DropCurve.MIN_ENERGY, curve.energyAt(-1f), 0.0001f)
        assertEquals(DropCurve.MAX_ENERGY, curve.energyAt(2f), 0.0001f)
    }

    @Test
    fun `flat curve keeps creative clock aligned with project time`() {
        val curve = DropCurve.preset(DropPreset.FLAT)

        assertEquals(2_500L, curve.creativeTimeMs(2_500L, 5_000L))
    }

    @Test
    fun `drop preset creates a clear energy peak`() {
        val curve = DropCurve.preset(DropPreset.DROP_01)

        assertTrue(curve.energyAt(0.76f) > curve.energyAt(0.50f) * 3f)
        assertTrue(curve.energyAt(0.76f) > curve.energyAt(0.90f) * 3f)
    }

    @Test
    fun `moving endpoints keeps timeline boundaries fixed`() {
        val curve = DropCurve.preset(DropPreset.BUILD)
            .movePoint(0, 0.4f, 0.8f)
            .movePoint(2, 0.6f, 1.8f)

        assertEquals(0f, curve.points.first().time, 0f)
        assertEquals(1f, curve.points.last().time, 0f)
    }

    @Test
    fun `energy can enter and leave the filters off zone`() {
        val curve = DropCurve.create(
            listOf(
                DropPoint(0f, 0f),
                DropPoint(0.5f, 0.1f),
                DropPoint(1f, 1f)
            )
        )

        assertTrue(!curve.filtersEnabledAt(0.5f))
        assertTrue(curve.filtersEnabledAt(1f))
    }

    @Test
    fun `adds a point without changing the interpolated shape`() {
        val curve = DropCurve.create(listOf(DropPoint(0f, 0f), DropPoint(1f, 2f)))
        val expanded = curve.addPoint(0.5f)

        assertEquals(3, expanded.points.size)
        assertEquals(1f, expanded.points[1].energy, 0.0001f)
    }

    @Test
    fun `does not remove curve endpoints`() {
        val curve = DropCurve.preset(DropPreset.BUILD)

        assertEquals(curve.points, curve.removePoint(0).points)
        assertEquals(curve.points, curve.removePoint(curve.points.lastIndex).points)
    }

    @Test
    fun `removes an internal control point`() {
        val curve = DropCurve.preset(DropPreset.BUILD)

        assertEquals(curve.points.size - 1, curve.removePoint(1).points.size)
    }

    // docs/03 Piano v5 I4: serialize()/deserialize() round-trip for persistence, no JSON dependency.

    @Test
    fun `serialize then deserialize round-trips every point`() {
        val curve = DropCurve.preset(DropPreset.PULSE)

        val restored = DropCurve.deserialize(curve.serialize())

        assertEquals(curve.points, restored.points)
    }

    @Test
    fun `deserialize falls back to FLAT on blank or malformed input`() {
        assertEquals(DropCurve.preset(DropPreset.FLAT).points, DropCurve.deserialize("").points)
        assertEquals(DropCurve.preset(DropPreset.FLAT).points, DropCurve.deserialize("not a curve").points)
        assertEquals(DropCurve.preset(DropPreset.FLAT).points, DropCurve.deserialize("0.5").points)
    }
}
