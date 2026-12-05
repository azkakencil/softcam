package com.example.util

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HapticFeedbackHelper @Inject constructor() {

  fun tick(view: View) {
    view.performHapticFeedback(
      HapticFeedbackConstants.CLOCK_TICK,
      HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
    )
  }

  fun confirm(view: View) {
    val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      HapticFeedbackConstants.CONFIRM
    } else {
      HapticFeedbackConstants.CONTEXT_CLICK
    }
    view.performHapticFeedback(flag, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
  }

  fun heavyLock(view: View) {
    view.performHapticFeedback(
      HapticFeedbackConstants.LONG_PRESS,
      HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
    )
  }
}
