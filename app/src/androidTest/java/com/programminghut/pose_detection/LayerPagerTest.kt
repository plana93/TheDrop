package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.programminghut.pose_detection.effects.FilterManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the layer pager (docs/03 H2): editing shows one layer at a time,
 * and the prev/next arrows — the discoverable fallback for the swipe gesture
 * (docs/02 principio guida: "le gesture velocizzano, non rendono misterioso")
 * — move between layers correctly.
 */
@RunWith(AndroidJUnit4::class)
class LayerPagerTest {

    @Test
    fun addingLayersAndPagingUpdatesTheVisibleIndex() {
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

            var indexText = ""
            scenario.onActivity { activity ->
                FilterManager.getLayers().forEach { FilterManager.removeLayer(it.id) } // clean slate

                val addLayerButton = activity.findViewById<com.google.android.material.button.MaterialButton>(R.id.addLayerButton)
                addLayerButton.performClick() // LAYER 1
                addLayerButton.performClick() // LAYER 2, becomes current
                indexText = activity.findViewById<TextView>(R.id.layerPagerIndex).text.toString()
            }
            assertEquals("LAYER 2 / 2", indexText)

            scenario.onActivity { activity ->
                activity.findViewById<ImageView>(R.id.layerPrevButton).performClick()
                indexText = activity.findViewById<TextView>(R.id.layerPagerIndex).text.toString()
            }
            assertEquals("LAYER 1 / 2", indexText)

            scenario.onActivity { activity ->
                activity.findViewById<ImageView>(R.id.layerNextButton).performClick()
                indexText = activity.findViewById<TextView>(R.id.layerPagerIndex).text.toString()
            }
            assertEquals("LAYER 2 / 2", indexText)
        }
    }
}
