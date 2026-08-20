package com.programminghut.pose_detection.ui

/** Maps a touch in an ImageView using fitCenter back to source-normalized space. */
object PreviewCoordinateMapper {
    fun mapFitCenter(
        touchX: Float,
        touchY: Float,
        viewWidth: Int,
        viewHeight: Int,
        sourceWidth: Int,
        sourceHeight: Int
    ): Pair<Float, Float>? {
        if (viewWidth <= 0 || viewHeight <= 0 || sourceWidth <= 0 || sourceHeight <= 0) return null
        val scale = minOf(viewWidth.toFloat() / sourceWidth, viewHeight.toFloat() / sourceHeight)
        val displayedWidth = sourceWidth * scale
        val displayedHeight = sourceHeight * scale
        val left = (viewWidth - displayedWidth) / 2f
        val top = (viewHeight - displayedHeight) / 2f
        if (touchX < left || touchX > left + displayedWidth || touchY < top || touchY > top + displayedHeight) {
            return null
        }
        return ((touchX - left) / displayedWidth).coerceIn(0f, 1f) to
            ((touchY - top) / displayedHeight).coerceIn(0f, 1f)
    }
}
