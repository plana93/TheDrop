package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import com.programminghut.pose_detection.effects.RoiZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * docs/03 Piano v5, J9 (punto 11 e 18 — "preferire azione diretta, niente controlli
 * inutili"): il dettaglio filtro deve mostrare "Zona (ROI)" per un filtro AI, e i
 * quattro slider del rettangolo solo quando la zona scelta è "Rettangolo" — non
 * sempre, altrimenti sono esattamente il disordine che il punto 18 chiedeva di
 * evitare. `FilterParamsBottomSheet` non assegna id ai controlli generati
 * dinamicamente (uno per tipo di parametro, riusati da ogni filtro), quindi qui si
 * naviga l'albero delle view per testo/tipo invece che per id.
 */
@RunWith(AndroidJUnit4::class)
class FilterRoiZoneUiTest {

    private fun findAllByType(root: View, type: Class<*>, into: MutableList<View>) {
        if (type.isInstance(root)) into.add(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) findAllByType(root.getChildAt(i), type, into)
        }
    }

    private fun textViewsContaining(root: View, needle: String): List<TextView> {
        val all = mutableListOf<View>()
        findAllByType(root, TextView::class.java, all)
        return all.filterIsInstance<TextView>().filter { it.text.toString().contains(needle) }
    }

    /**
     * `parametersContainer`'s direct children are one self-contained block per
     * parameter (label + description + control, see `FilterParamsBottomSheet`'s
     * `create*View` methods) — SkeletonFilter alone has two Choice params
     * ("Modalità Scheletro" and "Zona (ROI)"), so picking "the first Spinner"
     * would silently grab the wrong one. Scope the search to the block whose own
     * label matches.
     */
    private fun spinnerInBlockLabeled(container: ViewGroup, label: String): Spinner {
        for (i in 0 until container.childCount) {
            val block = container.getChildAt(i)
            if (textViewsContaining(block, label).isNotEmpty()) {
                val spinners = mutableListOf<View>()
                findAllByType(block, Spinner::class.java, spinners)
                return spinners.first() as Spinner
            }
        }
        throw AssertionError("No parameter block labeled \"$label\" found")
    }

    @Test
    fun roiRectSliders_areHiddenUntilRectangleIsChosen_thenAppear() {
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
                val prototype = FilterManager.getAvailableFilters().first { it.id == "skeleton" }
                FilterManager.activateFilter(prototype)
            }
            Thread.sleep(300)

            scenario.onActivity { activity ->
                val stack = activity.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
                val stackCard = stack.getChildAt(0) ?: stack.layoutManager?.findViewByPosition(0)
                requireNotNull(stackCard) { "Stack should show the just-activated Skeleton filter" }
                stackCard.performLongClick() // opens FilterParamsBottomSheet
            }
            Thread.sleep(300)

            val container = findViewInCurrentWindow(R.id.parametersContainer)
            assertTrue(
                "The ROI zone selector must be offered for a pose-driven filter",
                textViewsContaining(container, "Zona (ROI)").isNotEmpty()
            )
            assertTrue(
                "Rect sliders must stay hidden while the default zone (full frame) is selected",
                textViewsContaining(container, "Rettangolo:").isEmpty()
            )

            val roiSpinner = spinnerInBlockLabeled(container as ViewGroup, "Zona (ROI)")
            scenario.onActivity { roiSpinner.setSelection(RoiZone.RECT, true) }
            Thread.sleep(400) // buildParametersUI() rebuild is posted synchronously but let layout settle

            val containerAfter = findViewInCurrentWindow(R.id.parametersContainer)
            assertFalse(
                "Picking \"Rettangolo\" must reveal the rect sliders",
                textViewsContaining(containerAfter, "Rettangolo:").isEmpty()
            )
        }
    }
}
