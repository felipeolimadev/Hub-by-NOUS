package com.nous.hub.ui.overlay

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * The prototype's per-card pointer handlers (`onPointerDown/Move/Up` on each
 * `.widget`), ported as one await-each-gesture detector:
 *
 *  - **Hold** 650ms without moving more than 15px -> [onHold] (enters
 *    customize mode, prototype `holdTimer = setTimeout(..., 650)`).
 *  - **Swipe** on release: horizontal travel > 110px with vertical travel
 *    < 60px -> [onSwipe] (prototype's `dismiss(id)` check in `onPointerUp`).
 *
 * The detector observes on [PointerEventPass.Initial] and never consumes
 * ordinary taps, so the cards' own buttons keep working. Once the hold fires,
 * remaining changes are consumed so the button underneath doesn't also
 * register a tap (the prototype excludes `button,input,label` targets
 * instead — Compose has no hit-test DOM, so consumption is the equivalent
 * guard).
 *
 * The callbacks are read through [rememberUpdatedState] and the `pointerInput`
 * key contains only the two real inputs. Previously the lambdas were part of the
 * key, so every recomposition tore down and restarted the gesture detector
 * mid-gesture (a dropped hold or swipe under any concurrent state change).
 */
@Composable
fun Modifier.nousCardGestures(
  holdMillis: Long = 650,
  /** Set false for cards that host their own buttons (spec §3.10). */
  holdEnabled: Boolean = true,
  onHold: () -> Unit,
  onSwipe: () -> Unit,
): Modifier {
  val currentOnHold by rememberUpdatedState(onHold)
  val currentOnSwipe by rememberUpdatedState(onSwipe)

  return pointerInput(holdMillis, holdEnabled) {
    awaitEachGesture {
      val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      val downTime = down.uptimeMillis
      val startX = down.position.x
      val startY = down.position.y
      var holdFired = false
      var holdCancelled = false
      var lastX = startX
      var lastY = startY

      while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change: PointerInputChange = event.changes.firstOrNull { it.id == down.id } ?: break
        lastX = change.position.x
        lastY = change.position.y

        if (holdFired) {
          // Keep the press exclusive so no inner button clicks on release.
          event.changes.forEach { it.consume() }
        }

        if (!change.pressed) break // released

        if (!holdFired && !holdCancelled && holdEnabled) {
          val moved =
            abs(change.position.x - startX) > 15.dp.toPx() ||
              abs(change.position.y - startY) > 15.dp.toPx()
          if (moved) {
            holdCancelled = true // prototype: pointermove clears the hold timer
          } else if (change.uptimeMillis - downTime >= holdMillis) {
            holdFired = true
            event.changes.forEach { it.consume() }
            currentOnHold()
          }
        }
      }

      if (abs(lastX - startX) > 110.dp.toPx() && abs(lastY - startY) < 60.dp.toPx()) {
        currentOnSwipe()
      }
    }
  }
}
