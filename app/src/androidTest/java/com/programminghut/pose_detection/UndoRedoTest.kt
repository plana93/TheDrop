package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.button.MaterialButton
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/01 "Sessione e attenzione": undo/redo is an explicit MVP requirement (docs/03
 * Piano v5 I6), not deferrable debt — activating a filter, then undoing, must remove it
 * again; redoing must bring it back. Verifies the discrete-action checkpoint wired into
 * the library tile tap, not the (deliberately out of scope) continuous-drag path.
 */
@RunWith(AndroidJUnit4::class)
class UndoRedoTest {

    @Test
    fun activatingAFilter_thenUndo_removesIt_thenRedo_bringsItBack() {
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
            }
            Thread.sleep(200)

            // Undo should be disabled with nothing to undo yet.
            scenario.onActivity { activity ->
                val undoButton = activity.findViewById<MaterialButton>(R.id.undoButton)
                assertFalse("Nothing to undo yet", undoButton.isEnabled)
            }

            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.openEffectLibraryButton).performClick()
            }
            Thread.sleep(300)

            val libraryRecycler = findViewInCurrentWindow(R.id.libraryAvailableFiltersRecycler)
                as androidx.recyclerview.widget.RecyclerView
            val firstTile = libraryRecycler.getChildAt(0) ?: libraryRecycler.layoutManager?.findViewByPosition(0)
            requireNotNull(firstTile) { "Effect library should have at least one tile" }
            scenario.onActivity { firstTile.performClick() }
            Thread.sleep(300)

            assertEquals(1, FilterManager.getActiveFilters().size)

            val closeButton = findViewInCurrentWindow(R.id.closeEffectLibraryButton)
            scenario.onActivity { closeButton.performClick() }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                activity.findViewById<MaterialButton>(R.id.undoButton).performClick()
            }
            Thread.sleep(300)

            assertTrue(
                "Undo should remove the just-activated filter",
                FilterManager.getActiveFilters().isEmpty()
            )

            scenario.onActivity { activity ->
                val redoButton = activity.findViewById<MaterialButton>(R.id.redoButton)
                assertTrue("Redo should be available after an undo", redoButton.isEnabled)
                redoButton.performClick()
            }
            Thread.sleep(300)

            assertEquals(
                "Redo should bring the filter back",
                1, FilterManager.getActiveFilters().size
            )
        }
    }
}
