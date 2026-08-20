package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, J1: the concrete bug behind "layers aren't really independent"
 * (point 1) — activating a filter from the library always landed in the *last* layer,
 * regardless of which layer was actually on screen. Creates two layers, pages back to
 * the first one, activates a filter from the library, and confirms it lands in the
 * layer actually being viewed.
 */
@RunWith(AndroidJUnit4::class)
class LayerTargetedActivationTest {

    @Test
    fun activatingFromTheLibrary_landsInTheLayerCurrentlyInView() {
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

            var firstLayerId = ""
            scenario.onActivity { activity ->
                FilterManager.restoreLayers(emptyList())
                val addLayerButton = activity.findViewById<View>(R.id.addLayerButton)
                addLayerButton.performClick() // LAYER 01, becomes current
                firstLayerId = FilterManager.getLayers()[0].id
                addLayerButton.performClick() // LAYER 02, becomes current — pager now on it
                // Page back to LAYER 01, the one this test will activate a filter into.
                activity.findViewById<ImageView>(R.id.layerPrevButton).performClick()
            }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.openEffectLibraryButton).performClick()
            }
            Thread.sleep(300)

            val libraryRecycler = findViewInCurrentWindow(R.id.libraryAvailableFiltersRecycler) as RecyclerView
            val firstTile = libraryRecycler.getChildAt(0) ?: libraryRecycler.layoutManager?.findViewByPosition(0)
            requireNotNull(firstTile) { "Effect library should have at least one tile" }
            scenario.onActivity { firstTile.performClick() }
            Thread.sleep(300)

            assertEquals(
                "The new instance should land in LAYER 01 (in view), not LAYER 02 (last created)",
                1, FilterManager.getLayers().first { it.id == firstLayerId }.filters.size
            )
            assertEquals(
                "LAYER 02 should stay empty — it was never in view when the tile was tapped",
                0, FilterManager.getLayers().first { it.id != firstLayerId }.filters.size
            )
        }
    }
}
