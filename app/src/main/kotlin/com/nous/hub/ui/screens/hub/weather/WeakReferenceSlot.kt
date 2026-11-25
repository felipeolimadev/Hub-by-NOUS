package com.nous.hub.ui.screens.hub.weather

import java.lang.ref.WeakReference

/**
 * A single, rebindable `WeakReference` slot — the boundary object that lets an
 * Activity-retained owner see "the current Activity" without holding it.
 *
 * Security review S-1: `WeatherViewModel` is Activity-retained, so anything it
 * reaches must not pin the Activity across rotation. The platform permission API
 * `shouldShowRequestPermissionRationale` only exists on `Activity`, so the
 * gateway keeps this slot instead of the Activity itself: the UI binds the live
 * owner in a `DisposableEffect`, the old owner unbinds on teardown, and the JVM
 * may collect it at any point in between.
 *
 * Identity-checked [unbind] is what makes rotation safe: the outgoing screen's
 * teardown must not clear the binding the new screen just installed.
 */
internal class WeakReferenceSlot<T : Any> {

  private var reference: WeakReference<T>? = null

  /** Bind [value], or clear the slot when it is null. */
  fun bind(value: T?) {
    reference = value?.let(::WeakReference)
  }

  /**
   * Clear the slot only when it currently holds [value] (or when [value] is null).
   * A stale teardown after rotation therefore leaves the new binding intact.
   */
  fun unbind(value: T?) {
    if (value == null || reference?.get() === value) reference = null
  }

  /** The bound value, or null when nothing is bound or it has been collected. */
  fun get(): T? = reference?.get()

  val isBound: Boolean
    get() = get() != null
}
