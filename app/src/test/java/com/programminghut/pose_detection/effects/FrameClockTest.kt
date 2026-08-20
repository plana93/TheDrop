package com.programminghut.pose_detection.effects

import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameClockTest {
    @Test
    fun `off energy bypasses filters without changing the curve`() {
        val curve = DropCurve.create(listOf(DropPoint(0f, 0f), DropPoint(1f, 0f)))

        FrameClock.setProjectTimeMs(500L, 1_000L, curve)

        assertFalse(FrameClock.filtersEnabled)
    }

    @Test
    fun `energy above threshold restores filters`() {
        val curve = DropCurve.create(listOf(DropPoint(0f, 1f), DropPoint(1f, 1f)))

        FrameClock.setProjectTimeMs(500L, 1_000L, curve)

        assertTrue(FrameClock.filtersEnabled)
    }

    @Test
    fun `withEnergyOverride applies value during block and restores it after`() {
        val curve = DropCurve.create(listOf(DropPoint(0f, 1f), DropPoint(1f, 1f)))
        FrameClock.setProjectTimeMs(0L, 1_000L, curve)
        val before = FrameClock.energy

        var duringBlock = -1f
        FrameClock.withEnergyOverride(4.5f) {
            duringBlock = FrameClock.energy
        }

        assertEquals(4.5f, duringBlock, 0.0001f)
        assertEquals(before, FrameClock.energy, 0.0001f)
    }

    @Test
    fun `withEnergyOverride restores previous energy even if block throws`() {
        val curve = DropCurve.create(listOf(DropPoint(0f, 1f), DropPoint(1f, 1f)))
        FrameClock.setProjectTimeMs(0L, 1_000L, curve)
        val before = FrameClock.energy

        try {
            FrameClock.withEnergyOverride(9f) { throw IllegalStateException("boom") }
        } catch (_: IllegalStateException) {
            // expected
        }

        assertEquals(before, FrameClock.energy, 0.0001f)
    }
}
