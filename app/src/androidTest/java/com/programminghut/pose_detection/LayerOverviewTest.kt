package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.TextView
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
 * docs/03 Piano v5, J6: the overview deck (docs/02 4bis, deferred since H2) is reachable
 * from an explicit button, lists every layer, and tapping one selects it and returns to
 * the editing pager on that layer — "quale layer è attivo → cosa contiene → dove si
 * trova" at a glance. Drag-reorder and swipe delete/duplicate are exercised at the
 * `FilterManager` level (`FilterManagerTest`), not here — simulating a real drag/swipe
 * gesture in an instrumented test is unreliable; the wiring this test owns is the button,
 * the dialog, the adapter's rendering, and tap-to-select.
 */
@RunWith(AndroidJUnit4::class)
class LayerOverviewTest {

    @Test
    fun overview_listsLayersAndSelectingOneReturnsToItInTheEditingPager() {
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

            scenario.onActivity { activity ->
                FilterManager.restoreLayers(emptyList())
                val addLayerButton = activity.findViewById<View>(R.id.addLayerButton)
                addLayerButton.performClick() // LAYER 01
                addLayerButton.performClick() // LAYER 02, becomes current
            }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.layerOverviewButton).performClick()
            }
            Thread.sleep(300)

            val recycler = findViewInCurrentWindow(R.id.layerOverviewRecycler) as RecyclerView
            assertEquals(2, recycler.adapter?.itemCount)

            // Tap the first card (LAYER 01) — the pager was on LAYER 02 (index 1).
            val firstCard = recycler.getChildAt(0) ?: recycler.layoutManager?.findViewByPosition(0)
            requireNotNull(firstCard) { "Overview should show both layers" }
            val firstLayerId = FilterManager.getLayers()[0].id
            scenario.onActivity { firstCard.performClick() }
            Thread.sleep(300)

            // The dialog closes on select and the pager index label reflects LAYER 1 / 2.
            scenario.onActivity { activity ->
                val indexLabel = activity.findViewById<TextView>(R.id.layerPagerIndex)
                assertTrue(
                    "Pager should now show LAYER 1: was '${indexLabel.text}'",
                    indexLabel.text.toString().startsWith("LAYER 1")
                )
            }
            assertEquals(firstLayerId, FilterManager.getLayers()[0].id) // sanity: still the same layer
        }
    }
}
