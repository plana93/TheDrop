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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, I4: the concrete complaint that started this wave was "non mi
 * permette di mettere più filtri ripetuti". Tapping the same library tile twice must
 * create two independent active instances — visible as a counter badge on the tile
 * ("×2") and as numbered cards in the stack ("NAME #1"/"NAME #2", docs/02 4sexies).
 */
@RunWith(AndroidJUnit4::class)
class RepeatedFilterInstancesTest {

    @Test
    fun tappingTheSameLibraryTileTwice_createsTwoIndependentInstances() {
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
                // A real device can carry a persisted multi-layer project from a prior
                // session (I4d actually round-trips layer structure now) — deactivateAll()
                // only empties layers, it doesn't remove them, and a stray extra layer
                // would make defaultLayer() (always the *last* layer) diverge from
                // currentLayerIndex (always 0), which is exactly the bug this guards
                // against. Wipe to a true blank slate instead.
                FilterManager.restoreLayers(emptyList())
                activity.findViewById<View>(R.id.openEffectLibraryButton).performClick()
            }
            Thread.sleep(300)

            val libraryRecycler = findViewInCurrentWindow(R.id.libraryAvailableFiltersRecycler) as RecyclerView
            val firstTile = libraryRecycler.getChildAt(0) ?: libraryRecycler.layoutManager?.findViewByPosition(0)
            requireNotNull(firstTile) { "Effect library should have at least one tile" }

            scenario.onActivity {
                firstTile.performClick() // first instance
                firstTile.performClick() // second instance of the same type
            }
            Thread.sleep(300)

            // Model-level: two distinct objects, same type, different instance identity.
            val active = FilterManager.getActiveFilters()
            assertEquals(2, active.size)
            assertEquals(active[0].id, active[1].id)
            assertNotEquals(
                "Two activations of the same tile must not share an instanceId",
                active[0].instanceId, active[1].instanceId
            )
            assertEquals(2, FilterManager.activeInstanceCountFor(active[0].id))

            // UI: the tile shows a counter badge, not a boolean dot. Re-fetch the tile
            // rather than reuse the pre-click reference — notifyDataSetChanged() after
            // activation is not guaranteed to rebind the exact same View object.
            val refreshedTile = libraryRecycler.getChildAt(0) ?: libraryRecycler.layoutManager?.findViewByPosition(0)
            requireNotNull(refreshedTile) { "Tile should still be there after activating twice" }
            val badge = refreshedTile.findViewById<TextView>(R.id.activeIndicator)
            assertTrue(badge.isShown)
            assertEquals("×2", badge.text.toString())

            // UI: the stack shows both instances, numbered.
            val closeButton = findViewInCurrentWindow(R.id.closeEffectLibraryButton)
            scenario.onActivity { closeButton.performClick() }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                val stack = activity.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
                assertEquals(2, stack.adapter?.itemCount)
                val firstCardName = (stack.getChildAt(0) as? android.view.ViewGroup)
                    ?.findViewById<TextView>(R.id.filterName)?.text.toString()
                val secondCardName = (stack.getChildAt(1) as? android.view.ViewGroup)
                    ?.findViewById<TextView>(R.id.filterName)?.text.toString()
                assertTrue("First card should be numbered #1: was '$firstCardName'", firstCardName.endsWith("#1"))
                assertTrue("Second card should be numbered #2: was '$secondCardName'", secondCardName.endsWith("#2"))
            }
        }
    }
}
