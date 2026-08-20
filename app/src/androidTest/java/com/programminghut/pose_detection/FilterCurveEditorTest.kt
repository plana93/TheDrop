package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPoint
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, I3: the layer curve is gone, replaced by a curve owned by each
 * filter. "ENERGY CURVE" in the filter params dialog must open the same generalized
 * expanded editor the master curve uses (I2) without crashing, and a filter whose own
 * curve is below the OFF threshold must render one more frame without crashing —
 * `applyFilters()`'s energy math moved from layer to filter, this is the one
 * behavior a JVM unit test can't cover (needs a real Canvas/Bitmap).
 */
@RunWith(AndroidJUnit4::class)
class FilterCurveEditorTest {

    @Test
    fun energyCurveButton_opensTheExpandedEditor_andAnOffFilterCurveStillRendersAFrame() {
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

            var target: com.programminghut.pose_detection.effects.AdaptiveFilter? = null
            scenario.onActivity {
                // restoreLayers(emptyList()), not deactivateAll(): a prior test/session can
                // leave persisted multi-layer state on a real device now that I4d round-trips
                // full layer structure — deactivateAll() only empties layers, doesn't remove them.
                FilterManager.restoreLayers(emptyList())
                val prototype = FilterManager.getAvailableFilters().first { it.id == "signal_target" }
                // activateFilter() clones (docs/03 Piano v5 I4) — the live instance is
                // the returned object, not the catalog prototype passed in.
                target = FilterManager.activateFilter(prototype)
            }
            Thread.sleep(300) // let the layer card / stack rebuild

            // layerFiltersRecycler lives in the activity's own window (not a dialog),
            // so a plain findViewById is enough — no need for Espresso here.
            scenario.onActivity { activity ->
                val stack = activity.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
                val stackCard = stack.getChildAt(0) ?: stack.layoutManager?.findViewByPosition(0)
                requireNotNull(stackCard) { "Stack should show the just-activated filter" }
                stackCard.performLongClick() // opens FilterParamsBottomSheet
            }
            Thread.sleep(300)

            // docs/03 Piano v5 J4: the button was replaced by a compact read-only curve
            // preview with a transparent tap overlay on top of it.
            val editCurveOverlay = findViewInCurrentWindow(R.id.filterCurveTapOverlay)
            scenario.onActivity { editCurveOverlay.performClick() }
            Thread.sleep(300)

            // The generalized dialog (I2) should now be showing with the filter's own title.
            val title = findViewInCurrentWindow(R.id.curveEditorTitle)
            assertTrue(title.isShown)

            val closeButton = findViewInCurrentWindow(R.id.closeCurveEditorButton)
            scenario.onActivity { closeButton.performClick() }
            Thread.sleep(200)

            // Set the filter's curve fully OFF and force one more render pass —
            // applyFilters() must skip it cleanly, not crash.
            scenario.onActivity {
                target?.curve = DropCurve.create(listOf(DropPoint(0f, 0f), DropPoint(1f, 0f)))
            }
            Thread.sleep(300)

            assertTrue(
                "Activity should survive an off-curve filter through a render pass",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }
}
