package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke test for the import-first flow described in docs/01 and docs/03:
 * picking a photo must open the editor without crashing. Uses a small
 * bundled drawable as the "imported" fixture so the test needs no gallery
 * permission and no real device media.
 */
@RunWith(AndroidJUnit4::class)
class ImportSmokeTest {

    @Test
    fun homeLaunchesWithoutCrash() {
        ActivityScenario.launch(UrbanCameraSelectionActivity::class.java).use { scenario ->
            assertTrue(
                "Home should reach RESUMED",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }

    @Test
    fun editorLaunchesWithImportedPhoto() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtureUri = Uri.parse("android.resource://${context.packageName}/${R.drawable.dot_small}")

        val intent = Intent(context, UrbanCameraActivityRefactored::class.java).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("isMediaPlayback", true)
            putExtra("mediaPlaybackUri", fixtureUri.toString())
            putExtra("playbackFromImage", true)
            putExtra("playbackDurationSeconds", 8)
            putExtra("sourceName", "SMOKE/01")
        }

        ActivityScenario.launch<UrbanCameraActivityRefactored>(intent).use { scenario ->
            assertTrue(
                "Editor should reach RESUMED with a small imported photo",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }
}
