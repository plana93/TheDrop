package com.programminghut.pose_detection.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PreviewCoordinateMapperTest {
    @Test
    fun `maps center of portrait source`() {
        val point = PreviewCoordinateMapper.mapFitCenter(500f, 500f, 1000, 1000, 500, 1000)

        assertEquals(0.5f, point!!.first, 0.0001f)
        assertEquals(0.5f, point.second, 0.0001f)
    }

    @Test
    fun `ignores a touch inside fitCenter letterbox`() {
        val point = PreviewCoordinateMapper.mapFitCenter(100f, 500f, 1000, 1000, 500, 1000)

        assertNull(point)
    }

    @Test
    fun `maps landscape source edges`() {
        val point = PreviewCoordinateMapper.mapFitCenter(1000f, 500f, 1000, 1000, 1000, 500)

        assertEquals(1f, point!!.first, 0.0001f)
        assertEquals(0.5f, point.second, 0.0001f)
    }
}
