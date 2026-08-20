package com.programminghut.pose_detection.effects

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * docs/03 Piano v7 K3 (punto 3): questa è l'aritmetica che decide se "ROI LEFT trova
 * Person A, ROI RIGHT trova Person B" funziona davvero — il modello vero (MoveNet) è
 * una scatola nera non iniettabile in un test, ma il ritaglio e il rimappaggio delle
 * coordinate sono puri e vanno verificati con precisione qui, non solo osservati a
 * schermo su un device.
 */
class RoiPoseMapperTest {

    @Test
    fun `null roi crops to the full frame`() {
        val crop = RoiPoseMapper.cropBoundsFor(null, sourceWidth = 400, sourceHeight = 300)

        assertEquals(0, crop.left)
        assertEquals(0, crop.top)
        assertEquals(400, crop.right)
        assertEquals(300, crop.bottom)
    }

    @Test
    fun `left half roi crops to exactly the left half`() {
        // RoiZone.LEFT on a 400x300 frame
        val crop = RoiPoseMapper.cropBoundsFor(
            roiLeft = 0f, roiTop = 0f, roiRight = 200f, roiBottom = 300f, sourceWidth = 400, sourceHeight = 300
        )

        assertEquals(0, crop.left)
        assertEquals(200, crop.right)
        assertEquals(200, crop.width)
        assertEquals(300, crop.height)
    }

    @Test
    fun `right half roi crops to exactly the right half`() {
        // RoiZone.RIGHT on the same frame
        val crop = RoiPoseMapper.cropBoundsFor(
            roiLeft = 200f, roiTop = 0f, roiRight = 400f, roiBottom = 300f, sourceWidth = 400, sourceHeight = 300
        )

        assertEquals(200, crop.left)
        assertEquals(400, crop.right)
        assertEquals(200, crop.width)
    }

    @Test
    fun `an out-of-bounds roi never collapses to a zero or negative sized crop`() {
        val crop = RoiPoseMapper.cropBoundsFor(
            roiLeft = -500f, roiTop = -500f, roiRight = 5000f, roiBottom = 5000f, sourceWidth = 400, sourceHeight = 300
        )

        assert(crop.width > 0) { "width was ${crop.width}" }
        assert(crop.height > 0) { "height was ${crop.height}" }
        assert(crop.right <= 400)
        assert(crop.bottom <= 300)
    }

    @Test
    fun `full frame remap with no downscale passes keypoints through unchanged`() {
        val crop = RoiPoseMapper.CropBounds(left = 0, top = 0, right = 400, bottom = 300)
        val keypoints = floatArrayOf(120f, 80f, 0.9f)

        val remapped = RoiPoseMapper.remapToFullFrame(keypoints, crop, modelInputWidth = 400, modelInputHeight = 300)

        assertEquals(120f, remapped[0], 0.001f)
        assertEquals(80f, remapped[1], 0.001f)
        assertEquals(0.9f, remapped[2], 0.001f) // confidence untouched
    }

    @Test
    fun `right half crop remap offsets keypoints by the crop origin`() {
        // A person detected at crop-local (10, 20) inside the RIGHT half (origin x=200)
        // of a 400-wide frame must land at full-frame (210, 20) — this is exactly the
        // "Person B" case from the founder's example: without the offset, two
        // independent ROI-scoped skeletons would draw on top of each other at the
        // same crop-local coordinates instead of each in their own half.
        val crop = RoiPoseMapper.CropBounds(left = 200, top = 0, right = 400, bottom = 300)
        val keypoints = floatArrayOf(10f, 20f, 1f)

        val remapped = RoiPoseMapper.remapToFullFrame(keypoints, crop, modelInputWidth = 200, modelInputHeight = 300)

        assertEquals(210f, remapped[0], 0.001f)
        assertEquals(20f, remapped[1], 0.001f)
    }

    @Test
    fun `downscaled model input is scaled back up before the crop offset is applied`() {
        // Preview-resolution capping (founder-approved mitigation): a 200x200 crop fed
        // to the model at 100x100 means every model-space pixel is worth 2 crop-space
        // pixels — get this backwards and every ROI-scoped skeleton in preview would be
        // subtly misaligned from where the finger/eye actually sees the person.
        val crop = RoiPoseMapper.CropBounds(left = 50, top = 50, right = 250, bottom = 250)
        val keypoints = floatArrayOf(50f, 50f, 1f) // dead center of a 100x100 model input

        val remapped = RoiPoseMapper.remapToFullFrame(keypoints, crop, modelInputWidth = 100, modelInputHeight = 100)

        // model-local (50,50) -> crop-local (100,100) [x2 scale-back] -> full-frame (150,150) [+50,+50 offset]
        assertEquals(150f, remapped[0], 0.001f)
        assertEquals(150f, remapped[1], 0.001f)
    }

    @Test
    fun `multiple keypoints and confidences all remap independently`() {
        val crop = RoiPoseMapper.CropBounds(left = 100, top = 0, right = 300, bottom = 200)
        val keypoints = floatArrayOf(
            0f, 0f, 0.5f,
            50f, 50f, 0.8f
        )

        val remapped = RoiPoseMapper.remapToFullFrame(keypoints, crop, modelInputWidth = 200, modelInputHeight = 200)

        assertEquals(100f, remapped[0], 0.001f) // (0,0) + offset(100,0)
        assertEquals(0f, remapped[1], 0.001f)
        assertEquals(0.5f, remapped[2], 0.001f)
        assertEquals(150f, remapped[3], 0.001f) // (50,50) + offset(100,0)
        assertEquals(50f, remapped[4], 0.001f)
        assertEquals(0.8f, remapped[5], 0.001f)
    }
}
