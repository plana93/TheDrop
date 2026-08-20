package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, J4 (point 5): the filter detail dialog offers RESET / REMOVE /
 * CLOSE. REMOVE must deactivate that specific instance — the concrete "no natural way
 * to delete a filter" complaint, together with J2's swipe-to-remove fix.
 */
@RunWith(AndroidJUnit4::class)
class FilterRemoveButtonTest {

    @Test
    fun removeButton_deactivatesTheInstanceBeingEdited() {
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
                FilterManager.restoreLayers(emptyList())
                val prototype = FilterManager.getAvailableFilters().first { it.id == "signal_target" }
                FilterManager.activateFilter(prototype)
            }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                val stack = activity.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
                val stackCard = stack.getChildAt(0) ?: stack.layoutManager?.findViewByPosition(0)
                requireNotNull(stackCard) { "Stack should show the just-activated filter" }
                stackCard.performLongClick() // opens FilterParamsBottomSheet
            }
            Thread.sleep(300)

            val removeButton = findViewInCurrentWindow(R.id.removeButton) as MaterialButton
            scenario.onActivity { removeButton.performClick() }
            Thread.sleep(300)

            assertTrue(
                "REMOVE should deactivate the instance, leaving the active stack empty",
                FilterManager.getActiveFilters().isEmpty()
            )
            assertTrue(
                "Activity should survive removal",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }
}
