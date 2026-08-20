package com.programminghut.pose_detection.effects

import android.graphics.RectF

/**
 * Pure coordinate math for the crop-before-detect ROI pipeline (docs/03 Piano v7 K3,
 * punto 3): the pose model must analyze *inside* a filter's own ROI zone, not the
 * full frame with the result clipped afterward — two Animated Skeleton instances
 * with LEFT/RIGHT zones must each find their own person. Kept separate from
 * `UrbanCameraActivityRefactored` (which owns the actual bitmap cropping and TFLite
 * call) so this arithmetic — the part most worth getting exactly right — is
 * unit-testable without a device or a real model. Takes plain floats rather than a
 * `RectF` at the boundary: this project's JVM unit tests stub the Android SDK
 * (`unitTests.returnDefaultValues = true`, `build.gradle`) and `RectF`'s fields don't
 * hold real constructor values under that stub — a `RectF`-typed API here would be
 * untestable off-device for exactly the reason this object exists.
 */
object RoiPoseMapper {

    /** Crop bounds in [0, sourceWidth) x [0, sourceHeight) pixel space — clamped so a
     * degenerate or out-of-bounds ROI never yields a zero/negative-sized crop. */
    data class CropBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
    }

    fun cropBoundsFor(roi: RectF?, sourceWidth: Int, sourceHeight: Int): CropBounds =
        if (roi == null) {
            CropBounds(0, 0, sourceWidth, sourceHeight)
        } else {
            cropBoundsFor(roi.left, roi.top, roi.right, roi.bottom, sourceWidth, sourceHeight)
        }

    fun cropBoundsFor(
        roiLeft: Float,
        roiTop: Float,
        roiRight: Float,
        roiBottom: Float,
        sourceWidth: Int,
        sourceHeight: Int
    ): CropBounds {
        val left = roiLeft.toInt().coerceIn(0, sourceWidth - 1)
        val top = roiTop.toInt().coerceIn(0, sourceHeight - 1)
        val right = roiRight.toInt().coerceIn(left + 1, sourceWidth)
        val bottom = roiBottom.toInt().coerceIn(top + 1, sourceHeight)
        return CropBounds(left, top, right, bottom)
    }

    /**
     * Remaps keypoints already scaled to [modelInputWidth]x[modelInputHeight] pixel
     * space — `detectPoseOnBitmap`'s own output convention, scaling by whatever
     * bitmap it was given — back into full-frame pixel space. Undoes both the
     * preview-resolution downscale (`modelInputWidth/Height` vs. `crop`'s own size)
     * and the crop's origin offset in one step. Confidence (every third element) is
     * a similarity score, not a coordinate — passed through untouched.
     */
    fun remapToFullFrame(
        keypoints: FloatArray,
        crop: CropBounds,
        modelInputWidth: Int,
        modelInputHeight: Int
    ): FloatArray {
        val scaleBackX = crop.width.toFloat() / modelInputWidth
        val scaleBackY = crop.height.toFloat() / modelInputHeight
        val remapped = FloatArray(keypoints.size)
        for (i in keypoints.indices step 3) {
            remapped[i] = keypoints[i] * scaleBackX + crop.left
            remapped[i + 1] = keypoints[i + 1] * scaleBackY + crop.top
            remapped[i + 2] = keypoints[i + 2]
        }
        return remapped
    }
}
