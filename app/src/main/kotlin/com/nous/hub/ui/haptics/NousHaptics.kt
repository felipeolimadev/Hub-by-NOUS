package com.nous.hub.ui.haptics

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The prototype's `tick()` — `navigator.vibrate(12)` gated behind the
 * `haptics` preference ("Subtle haptic ticks on supported devices", Settings).
 *
 * The Android port uses [View.performHapticFeedback] with
 * [HapticFeedbackConstants.CLOCK_TICK], the platform's shortest, subtlest
 * pulse — the closest system equivalent of a 12ms web vibration. It needs no
 * VIBRATE permission and respects the system's haptic settings.
 */
fun interface HapticTicker {
  /** Fire one subtle haptic tick if the user has haptics enabled. */
  fun tick()
}

/**
 * Real implementation backed by the Activity's decor view. The [enabled]
 * lambda reads the persisted
 * [com.nous.hub.data.settings.AppearanceRepository.hapticsEnabled] flow, so a
 * single toggle in Settings silences every tick app-wide.
 */
class ViewHaptics(
  private val view: View,
  private val enabled: () -> Boolean,
) : HapticTicker {
  override fun tick() {
    if (enabled()) {
      view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
  }
}

/**
 * Provided once by `MainActivity`, which owns the enabled gate (it collects
 * the appearance flow that also drives the theme). Screens and cards read
 * `LocalNousHaptics.current.tick()` at the prototype's `tick()` call sites.
 */
val LocalNousHaptics = staticCompositionLocalOf<HapticTicker> { HapticTicker {} }
