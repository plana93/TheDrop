package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import com.programminghut.pose_detection.ui.FilterPreviewView
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v7 K4 (punto 4): the filter detail panel's preview must render the
 * project's own current frame, not the static shared sample image every other
 * preview (stack cards, catalog) uses — `FilterPreviewView.overrideSource` is how
 * `FilterParamsBottomSheet` plugs that in.
 */
@RunWith(AndroidJUnit4::class)
class FilterPreviewRealMediaTest {

    @Test
    fun paramsSheetPreview_usesTheRealProjectFrame_notTheSharedSample() {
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

            val preview = findViewInCurrentWindow(R.id.filterPreview) as FilterPreviewView
            val overrideSource = preview.overrideSource
            assertNotNull("The params sheet preview must have a real-media override set", overrideSource)
            assertTrue(
                "The override must be a real bitmap with real dimensions, not a placeholder",
                overrideSource!!.width > 0 && overrideSource.height > 0
            )
        }
    }
}
