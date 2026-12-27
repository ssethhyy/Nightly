package com.nightly.app.ui.components

import android.view.HapticFeedbackConstants
import android.view.View

object HapticUtil {
    var enabled = true

    fun tap(view: View) = perform(view, HapticFeedbackConstants.VIRTUAL_KEY)
    fun tick(view: View) = perform(view, HapticFeedbackConstants.CLOCK_TICK)
    fun success(view: View) = perform(view, HapticFeedbackConstants.CONFIRM)

    private fun perform(view: View, constant: Int) {
        if (enabled) view.performHapticFeedback(constant)
    }
}
