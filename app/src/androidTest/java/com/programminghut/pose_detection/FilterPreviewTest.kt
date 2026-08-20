package com.programminghut.pose_detection

import android.content.Intent
import android.net.Uri
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The live mini-preview (docs/02 4ter, docs/03 G2) calls a filter's real
 * apply() on a background Bitmap/Canvas on a timer. That is a new rendering
 * path per filter — worth a real on-device pass, not just a compile check.
 */
@RunWith(AndroidJUnit4::class)
class FilterPreviewTest {

    @Test
    fun openingAFilterParamsSheet_rendersLivePreviewWithoutCrashing() {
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
            // Give the activity a layout pass, then open the effect library dialog (docs/03 I1).
            Thread.sleep(300)
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.openEffectLibraryButton).performClick()
            }
            Thread.sleep(300)

            val recycler = findViewInCurrentWindow(R.id.libraryAvailableFiltersRecycler) as RecyclerView
            val firstTile = recycler.getChildAt(0) ?: recycler.layoutManager?.findViewByPosition(0)
            requireNotNull(firstTile) { "Effect library should have at least one tile" }
            scenario.onActivity {
                firstTile.performLongClick() // Opens FilterParamsBottomSheet, which mounts FilterPreviewView.
            }
            // Let several refresh ticks (120ms each) run so FilterPreviewView.onDraw actually
            // executes filter.apply() on the background bitmap — this is what could crash.
            Thread.sleep(600)

            assertTrue(
                "Activity should survive the preview rendering several ticks",
                scenario.state.isAtLeast(Lifecycle.State.RESUMED)
            )
        }
    }
}
