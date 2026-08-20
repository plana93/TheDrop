package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, J7 (point 2): a recording must never span more than one lap of the
 * (always-looping, docs/02 §2) playback — otherwise samples from the next lap would be
 * appended after the first lap's, breaking `RecordedMotion`'s sorted-by-position
 * assumption. A 1-second playback duration keeps this test fast: the loop wraps well
 * within the wait below.
 */
@RunWith(AndroidJUnit4::class)
class MotionRecordingAutoStopTest {

    @Test
    fun recordingMovement_acrossALoopWrap_stopsAutomatically() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtureUri = Uri.parse("android.resource://${context.packageName}/${R.drawable.dot_small}")
        val intent = Intent(context, UrbanCameraActivityRefactored::class.java).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("isMediaPlayback", true)
            putExtra("mediaPlaybackUri", fixtureUri.toString())
            putExtra("playbackFromImage", true)
            putExtra("playbackDurationSeconds", 1)
            putExtra("sourceName", "FIXTURE/01")
        }

        ActivityScenario.launch<UrbanCameraActivityRefactored>(intent).use { scenario ->
            Thread.sleep(300)

            scenario.onActivity {
                FilterManager.restoreLayers(emptyList())
                val target = FilterManager.getAvailableFilters().first { it.id == "signal_target" }
                FilterManager.activateFilter(target)
            }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                activity.findViewById<MaterialButton>(R.id.targetModeButton).performClick()
            }
            Thread.sleep(200)

            var recordButtonTextWhileRecording = ""
            scenario.onActivity { activity ->
                val recordButton = activity.findViewById<MaterialButton>(R.id.recordMotionButton)
                recordButton.performClick() // starts playback (if not running) + recording
                recordButtonTextWhileRecording = recordButton.text.toString()
            }
            org.junit.Assert.assertTrue(
                "Record button should show a recording state right after starting",
                recordButtonTextWhileRecording.contains("STOP")
            )

            // Let the 1-second loop wrap at least once.
            Thread.sleep(1_800)

            scenario.onActivity { activity ->
                val recordButton = activity.findViewById<MaterialButton>(R.id.recordMotionButton)
                assertFalse(
                    "Recording should have auto-stopped once the loop wrapped: button still read '${recordButton.text}'",
                    recordButton.text.toString().contains("STOP")
                )
            }
        }
    }
}
