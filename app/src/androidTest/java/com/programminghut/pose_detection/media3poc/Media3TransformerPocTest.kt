package com.programminghut.pose_detection.media3poc

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Contrast
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.R
import com.programminghut.pose_detection.media.MediaFileValidator
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Isolated proof of concept for docs/03_STATO_TECNICO_E_ROADMAP.md Fase 2
 * ("Migrare a Media3 Transformer con un solo effetto rappresentativo").
 *
 * Exercises the real Transformer pipeline end to end on-device: image input
 * (the same `dot_small` fixture as ImportSmokeTest), one built-in GL color
 * effect, encode to MP4, structural validation via the existing
 * MediaFileValidator. Nothing in the live app calls this yet — it only proves
 * the dependency, the toolchain, and the export path work together before any
 * production code is rewritten to depend on them.
 */
@RunWith(AndroidJUnit4::class)
class Media3TransformerPocTest {

    @Test
    fun exportsImageToVideoWithContrastEffect() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val outputFile = File(context.cacheDir, "media3_poc_output.mp4")
        outputFile.delete()

        val fixtureUri = Uri.parse("android.resource://${context.packageName}/${R.drawable.dot_small}")
        // Media3 routes to ImageAssetLoader based on this declared MIME type, not by
        // sniffing the URI: without it the default asset loader expects a video track
        // and fails with "no track to output" on a still image.
        val imageMediaItem = MediaItem.Builder()
            .setUri(fixtureUri)
            .setMimeType(MimeTypes.IMAGE_PNG)
            .build()
        val editedMediaItem = EditedMediaItem.Builder(imageMediaItem)
            .setDurationUs(3_000_000L)
            .setFrameRate(30)
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(
                        // dot_small is 113x115: odd dimensions the hardware encoder
                        // rejects (YUV420 needs even width/height). Any source photo
                        // can have odd pixel dimensions, so forcing an even output
                        // size is required pipeline behavior, not a fixture-only fix.
                        Presentation.createForWidthAndHeight(320, 320, Presentation.LAYOUT_SCALE_TO_FIT),
                        Contrast(0.5f)
                    )
                )
            )
            .build()

        val completionLatch = CountDownLatch(1)
        var exportException: ExportException? = null

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        completionLatch.countDown()
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exception: ExportException
                    ) {
                        exportException = exception
                        completionLatch.countDown()
                    }
                })
                .build()
            transformer.start(editedMediaItem, outputFile.absolutePath)
        }

        val finished = completionLatch.await(30, TimeUnit.SECONDS)
        assertTrue("Transformer export timed out", finished)
        exportException?.let { error ->
            android.util.Log.e("Media3Poc", "Export failed: ${error.errorCodeName}", error)
            var cause: Throwable? = error.cause
            while (cause != null) {
                android.util.Log.e("Media3Poc", "Caused by: ${cause.javaClass.name}: ${cause.message}")
                cause = cause.cause
            }
        }
        assertTrue(
            "Transformer export failed [${exportException?.errorCodeName}]: ${exportException?.cause}",
            exportException == null
        )

        val result = MediaFileValidator.validate(outputFile, expectedDurationMs = 3_000L)
        assertTrue("Exported file failed validation: ${result.reason}", result.isValid)

        outputFile.delete()
    }
}
