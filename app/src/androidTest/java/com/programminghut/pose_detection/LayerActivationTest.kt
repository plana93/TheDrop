package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Confirms the new layer-backed FilterManager (docs/03 G3) still does what a
 * tap on an effect library tile has always done: activate the filter into the
 * (now layer-backed) active stack. This is the single most-used interaction
 * in the editor and the one most exposed by the FilterManager rewrite. The
 * library now opens from a button as a dialog (docs/03 I1), not an always-
 * visible section — the test opens it the same way a real tap would.
 */
@RunWith(AndroidJUnit4::class)
class LayerActivationTest {

    @Test
    fun tappingAnEffectTile_activatesItIntoADefaultLayer() {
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
            Thread.sleep(300) // let the activity complete a layout pass

            scenario.onActivity { activity ->
                // Wipe layers entirely, not just deactivate — deactivateAll() leaves empty
                // layer containers behind, and now that I4d persists full layer structure
                // across app runs a prior test/session can leave more than one on this
                // device, which would make defaultLayer() (always the *last* layer) diverge
                // from what this test expects. restoreLayers(emptyList()) guarantees zero.
                FilterManager.restoreLayers(emptyList())
                activity.findViewById<View>(R.id.openEffectLibraryButton).performClick()
            }
            Thread.sleep(300) // let the dialog inflate and lay out

            val recycler = findViewInCurrentWindow(R.id.libraryAvailableFiltersRecycler) as RecyclerView
            val firstTile = recycler.getChildAt(0) ?: recycler.layoutManager?.findViewByPosition(0)
            requireNotNull(firstTile) { "Effect library should have at least one tile" }

            var activeCountAfterTap = -1
            var layerCountAfterTap = -1
            scenario.onActivity {
                firstTile.performClick()
                activeCountAfterTap = FilterManager.getActiveFilters().size
                layerCountAfterTap = FilterManager.getLayers().size
            }

            assertEquals("Tapping a tile should activate exactly one filter", 1, activeCountAfterTap)
            assertEquals("First activation should create exactly one default layer", 1, layerCountAfterTap)
            assertTrue(
                "Activity should stay resumed after activation re-renders the stack",
                scenario.state.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            )
        }
    }
}
