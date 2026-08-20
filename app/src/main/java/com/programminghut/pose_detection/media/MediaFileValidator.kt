package com.programminghut.pose_detection.media

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import kotlin.math.abs

data class VideoValidationResult(
    val isValid: Boolean,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoSamples: Int,
    val reason: String? = null
)

/** Structural and decode validation run before an export is published. */
object MediaFileValidator {
    fun validate(file: File, expectedDurationMs: Long): VideoValidationResult {
        if (!file.isFile || file.length() < 1_024L) {
            return VideoValidationResult(false, 0L, 0, 0, 0, "Output file is empty")
        }

        val extractor = MediaExtractor()
        var retriever: MediaMetadataRetriever? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var videoTrack = -1
            var width = 0
            var height = 0
            var formatDurationUs = 0L
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = index
                    width = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                    height = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                    formatDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                }
            }
            if (videoTrack < 0 || width <= 0 || height <= 0) {
                return VideoValidationResult(false, 0L, width, height, 0, "Missing valid video track")
            }

            extractor.selectTrack(videoTrack)
            var samples = 0
            var previousPts = -1L
            while (true) {
                val pts = extractor.sampleTime
                if (pts < 0L) break
                if (previousPts >= 0L && pts <= previousPts) {
                    return VideoValidationResult(false, 0L, width, height, samples, "Non-monotonic video timestamps")
                }
                previousPts = pts
                samples++
                if (!extractor.advance()) break
            }
            if (samples < 2) {
                return VideoValidationResult(false, 0L, width, height, samples, "Video has fewer than two samples")
            }

            retriever = MediaMetadataRetriever().apply { setDataSource(file.absolutePath) }
            val metadataDurationMs = retriever
                ?.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?: (formatDurationUs / 1_000L)
            if (metadataDurationMs <= 0L) {
                return VideoValidationResult(false, 0L, width, height, samples, "Video duration is missing")
            }
            val durationToleranceMs = maxOf(900L, expectedDurationMs / 5L)
            if (expectedDurationMs > 0L && abs(metadataDurationMs - expectedDurationMs) > durationToleranceMs) {
                return VideoValidationResult(false, metadataDurationMs, width, height, samples, "Unexpected video duration")
            }

            val first = retriever?.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val middle = retriever?.getFrameAtTime(metadataDurationMs * 500L, MediaMetadataRetriever.OPTION_CLOSEST)
            val decoded = first != null && middle != null
            first?.recycle()
            middle?.recycle()
            if (!decoded) {
                VideoValidationResult(false, metadataDurationMs, width, height, samples, "Could not decode validation frames")
            } else {
                VideoValidationResult(true, metadataDurationMs, width, height, samples)
            }
        } catch (error: Exception) {
            VideoValidationResult(false, 0L, 0, 0, 0, error.message ?: error.javaClass.simpleName)
        } finally {
            try { retriever?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }
}
