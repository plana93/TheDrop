package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordedMotionTest {

    @Test
    fun `empty recording returns null at any position`() {
        val motion = RecordedMotion(emptyList())
        assertNull(motion.positionAt(500L))
    }

    @Test
    fun `single sample holds its position everywhere`() {
        val motion = RecordedMotion(listOf(MotionSample(1_000L, 0.3f, 0.7f)))

        assertEquals(0.3f to 0.7f, motion.positionAt(0L))
        assertEquals(0.3f to 0.7f, motion.positionAt(1_000L))
        assertEquals(0.3f to 0.7f, motion.positionAt(5_000L))
    }

    @Test
    fun `before the first sample clamps to the first sample`() {
        val motion = RecordedMotion(
            listOf(MotionSample(1_000L, 0.2f, 0.2f), MotionSample(2_000L, 0.8f, 0.8f))
        )
        assertEquals(0.2f to 0.2f, motion.positionAt(0L))
    }

    @Test
    fun `after the last sample clamps to the last sample`() {
        val motion = RecordedMotion(
            listOf(MotionSample(1_000L, 0.2f, 0.2f), MotionSample(2_000L, 0.8f, 0.8f))
        )
        assertEquals(0.8f to 0.8f, motion.positionAt(9_000L))
    }

    @Test
    fun `interpolates linearly between two surrounding samples`() {
        val motion = RecordedMotion(
            listOf(MotionSample(0L, 0f, 0f), MotionSample(1_000L, 1f, 1f))
        )
        val (x, y) = motion.positionAt(250L)!!
        assertEquals(0.25f, x, 0.0001f)
        assertEquals(0.25f, y, 0.0001f)
    }

    @Test
    fun `interpolates within the correct segment among many samples`() {
        val motion = RecordedMotion(
            listOf(
                MotionSample(0L, 0f, 0f),
                MotionSample(1_000L, 1f, 0f),
                MotionSample(2_000L, 1f, 1f),
                MotionSample(3_000L, 0f, 1f),
            )
        )
        // Halfway through the second segment (1000..2000): x stays 1, y goes 0 -> 0.5.
        val (x, y) = motion.positionAt(1_500L)!!
        assertEquals(1f, x, 0.0001f)
        assertEquals(0.5f, y, 0.0001f)
    }

    @Test
    fun `exact sample timestamps return that sample without interpolation drift`() {
        val motion = RecordedMotion(
            listOf(MotionSample(0L, 0.1f, 0.1f), MotionSample(500L, 0.9f, 0.9f))
        )
        assertEquals(0.1f to 0.1f, motion.positionAt(0L))
        assertEquals(0.9f to 0.9f, motion.positionAt(500L))
    }

    // docs/03 Piano v5 I6: serialize()/deserialize() round-trip, needed so undo/redo and
    // persistence don't silently drop a recorded performance.

    @Test
    fun `serialize then deserialize round-trips every sample`() {
        val motion = RecordedMotion(
            listOf(MotionSample(0L, 0.1f, 0.2f), MotionSample(250L, 0.5f, 0.6f), MotionSample(800L, 0.9f, 0.1f))
        )

        val restored = RecordedMotion.deserialize(motion.serialize())

        assertEquals(motion, restored)
    }

    @Test
    fun `deserialize returns null on blank or malformed input`() {
        assertEquals(null, RecordedMotion.deserialize(""))
        assertEquals(null, RecordedMotion.deserialize("not a recording"))
        assertEquals(null, RecordedMotion.deserialize("500"))
    }
}
