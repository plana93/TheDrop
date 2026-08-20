package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the category-chip redesign of the effect library (docs/03,
 * "Debito tecnico" / "Motore effetti"): the catalog must narrow when a
 * category chip is tapped, and widen back on ALL, instead of staying one
 * flat undifferentiated grid.
 */
@RunWith(AndroidJUnit4::class)
class EffectLibraryCategoryTest {

    @Test
    fun categoryChips_filterAndResetTheEffectLibrary() {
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
                activity.findViewById<View>(R.id.openEffectLibraryButton).performClick()
            }
            Thread.sleep(300) // let the dialog inflate and lay out

            val chips = findViewInCurrentWindow(R.id.libraryFilterCategoryChips) as LinearLayout
            val recycler = findViewInCurrentWindow(R.id.libraryAvailableFiltersRecycler) as RecyclerView
            // "ALL" plus one chip per FilterCategory entry.
            assertEquals(1 + com.programminghut.pose_detection.effects.FilterCategory.entries.size, chips.childCount)
            val totalCatalogSize = com.programminghut.pose_detection.effects.FilterManager.getAvailableFilters().size
            assertEquals(totalCatalogSize, recycler.adapter?.itemCount ?: 0)

            val distortIndex = 1 + com.programminghut.pose_detection.effects.FilterCategory.entries.indexOf(
                com.programminghut.pose_detection.effects.FilterCategory.DISTORT
            )
            scenario.onActivity { chips.getChildAt(distortIndex).performClick() }
            // BlurFilter, ChromaticAberrationFilter, KaleidoscopeFilter, PixelSortFilter,
            // WaveDistortionFilter, PixelateFilter, NoiseFilter, GlitchFilter, ScanlineFilter
            // (docs/03 Piano v7 K5).
            assertEquals(9, recycler.adapter?.itemCount ?: -1)

            scenario.onActivity { chips.getChildAt(0).performClick() } // ALL
            assertEquals(totalCatalogSize, recycler.adapter?.itemCount ?: -1)
        }
    }
}
