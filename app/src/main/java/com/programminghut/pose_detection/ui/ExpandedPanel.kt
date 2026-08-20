package com.programminghut.pose_detection.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import android.view.WindowManager

/**
 * Shared chrome for every "expand like the curve" panel (docs/02 4ter): a full-width,
 * dimmed, centered [Dialog] — never a bottom sheet. Curve editor and filter parameters
 * both used to hand-roll this same window setup; the recorded-motion editor (docs/03
 * H4 slice 2) will be the third consumer, which is what justifies pulling it out now
 * instead of a fourth independent copy.
 */
fun expandedEditorDialog(context: Context): Dialog {
    val dialog = Dialog(context)
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setDimAmount(0.82f)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }
    dialog.setOnShowListener {
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    return dialog
}
