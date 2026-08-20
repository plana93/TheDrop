package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 H3: tapping a card in the active-filter stack selects it (highlights it and
 * makes it the TARGET-mode filter) instead of opening its parameters — long-press does
 * that instead. This only shows up with two positionable filters active at once; a
 * single-positionable-filter project can't tell "explicit selection" from "the only
 * candidate" apart, which is exactly why the older tests never caught the tap/long-press
 * conflation this replaces.
 *
 * Verifies selection via `View.isSelected` (`ActiveFiltersAdapter` sets it from
 * `selectedFilter`), not the TARGET button's text — docs/03 Piano v5 J5 compacted that
 * button down to a plain "TARGET"/"● TARGETING" label, it no longer names the filter.
 */
@RunWith(AndroidJUnit4::class)
class FilterSelectionTest {

    @Test
    fun tappingAStackCard_selectsItAndDeselectsTheOthers() {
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
                val target = FilterManager.getAvailableFilters().first { it.id == "signal_target" }
                val glyph = FilterManager.getAvailableFilters().first { it.id == "glyph_field" }
                FilterManager.activateFilter(target)
                FilterManager.activateFilter(glyph)
            }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                val stack = activity.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
                val firstCard = stack.getChildAt(0) ?: stack.layoutManager?.findViewByPosition(0)
                requireNotNull(firstCard) { "Active stack should show both activated filters" }
                firstCard.performClick()
            }
            // notifyDataSetChanged() (called by selectFilter() -> setSelectedFilter())
            // schedules a rebind on the next layout pass, it doesn't rebind synchronously
            // within performClick() — checking isSelected in the same onActivity block
            // that clicked would still see the pre-click bind. Give it a real frame.
            Thread.sleep(300)

            var firstCardSelected = false
            var secondCardSelected = true
            scenario.onActivity { activity ->
                val stack = activity.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
                val firstCard = stack.getChildAt(0) ?: stack.layoutManager?.findViewByPosition(0)
                firstCardSelected = firstCard?.isSelected ?: false
                val secondCard = stack.getChildAt(1) ?: stack.layoutManager?.findViewByPosition(1)
                secondCardSelected = secondCard?.isSelected ?: false
            }

            assertTrue("Tapping the first card should select it", firstCardSelected)
            assertFalse("Selecting the first card should deselect the second", secondCardSelected)
            assertTrue(
                "Activity should survive selection",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }
}
