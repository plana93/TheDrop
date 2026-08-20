package com.programminghut.pose_detection

import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import org.hamcrest.Matcher

/**
 * Reaches a view by id in whichever window currently owns it — including inside a
 * `Dialog`, which `Activity.findViewById` can never see (it lives in a separate
 * window). Several flows now open as dialogs (docs/03 H3/I1: curve editor, filter
 * params, effect library); tests need the real view object (not just click/longClick)
 * to read child counts or reach into a RecyclerView's children. Call from the test's
 * own thread, never from inside `scenario.onActivity { }` — Espresso manages its own
 * UI-thread synchronization.
 */
fun findViewInCurrentWindow(id: Int): View {
    var captured: View? = null
    onView(withId(id)).perform(object : ViewAction {
        override fun getConstraints(): Matcher<View> = isDisplayed()
        override fun getDescription(): String = "capture view reference for id $id"
        override fun perform(uiController: UiController, view: View) {
            captured = view
        }
    })
    return requireNotNull(captured) { "View with id $id not found in the current window" }
}
