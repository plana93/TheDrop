package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the RECORD MOVEMENT toggle (docs/03 H4) added to TARGET mode: it
 * must appear once a positionable filter is active, and toggling it on/off
 * must not crash — the recording buffer and FilterManager.applyFilters()'s
 * new recordedMotion lookup are new code paths no other test exercises.
 */
@RunWith(AndroidJUnit4::class)
class MotionRecordingTest {

    @Test
    fun togglingRecordMovement_afterActivatingAPositionableFilter_doesNotCrash() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtureUri = Uri.parse("android.resource://${context.packageName}/${R.drawable.dot_small}")
        val intent = Intent(context, UrbanCameraActivityRefactored::class.java).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("isMediaPlayback", true)
            putExtra("mediaPlaybackUri", fixtureUri.toString())
            putExtra("playbackFromImage", true)
            putExtra("playbackDurationSeconds", 8)
            putExtra("sourceName", "FIXTURE/01")
        }

        ActivityScenario.launch<UrbanCameraActivityRefactored>(intent).use { scenario ->
            Thread.sleep(300)

            scenario.onActivity {
                // restoreLayers(emptyList()), not deactivateAll(): a prior test/session can
                // leave persisted multi-layer state on a real device now that I4d round-trips
                // full layer structure — deactivateAll() only empties layers, doesn't remove them.
                FilterManager.restoreLayers(emptyList())
                // signal_target is always in the pool and is PositionableFilter.
                val target = FilterManager.getAvailableFilters().first { it.id == "signal_target" }
                FilterManager.activateFilter(target)
            }
            // Let onFilterActivated's runOnUiThread refresh (layers, target button) settle.
            Thread.sleep(300)

            scenario.onActivity { activity ->
                val targetButton = activity.findViewById<MaterialButton>(R.id.targetModeButton)
                targetButton.performClick() // enter TARGET mode, reveals RECORD button
            }
            Thread.sleep(200)

            var recordButtonTextWhileRecording = ""
            scenario.onActivity { activity ->
                val recordButton = activity.findViewById<MaterialButton>(R.id.recordMotionButton)
                recordButton.performClick() // start recording
                recordButtonTextWhileRecording = recordButton.text.toString()
            }
            assertTrue(
                "Record button should show a recording state",
                recordButtonTextWhileRecording.contains("STOP")
            )

            scenario.onActivity { activity ->
                val recordButton = activity.findViewById<MaterialButton>(R.id.recordMotionButton)
                recordButton.performClick() // stop recording (buffer too short to commit, that's fine)
            }

            assertTrue(
                "Activity should survive starting and stopping a recording",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }
}
