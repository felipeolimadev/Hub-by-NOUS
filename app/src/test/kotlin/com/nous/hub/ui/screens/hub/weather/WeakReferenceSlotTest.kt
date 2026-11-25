package com.nous.hub.ui.screens.hub.weather

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Security review S-1: the Activity-retained side of the app reaches the live
 * Activity only through this slot, so rotation behaviour is worth pinning down.
 *
 * `AndroidLocationPermissionGateway` cannot be constructed in a JVM test (it needs
 * a `Context`), so the slot it delegates to is tested directly with plain objects —
 * same type, same lifetime rules.
 */
class WeakReferenceSlotTest {

  @Test
  fun `rotation rebinds the slot and a stale teardown cannot clear it`() {
    val slot = WeakReferenceSlot<Any>()
    val firstOwner = Any()
    val secondOwner = Any()

    slot.bind(firstOwner)
    assertSame(firstOwner, slot.get())

    // New Activity composes: it binds itself before the old screen is torn down.
    slot.bind(secondOwner)
    // Old Activity's DisposableEffect runs after that. It must be a no-op.
    slot.unbind(firstOwner)

    assertSame("the incoming owner was cleared by the outgoing teardown", secondOwner, slot.get())
    assertTrue(slot.isBound)
  }

  @Test
  fun `unbinding the current owner clears the slot`() {
    val slot = WeakReferenceSlot<Any>()
    val owner = Any()
    slot.bind(owner)

    slot.unbind(owner)

    assertNull(slot.get())
    assertFalse(slot.isBound)
  }

  @Test
  fun `binding null clears the slot`() {
    val slot = WeakReferenceSlot<Any>()
    slot.bind(Any())

    slot.bind(null)

    assertNull(slot.get())
    // An unconditional teardown (`unbind(null)`) is also safe.
    slot.unbind(null)
    assertNull(slot.get())
  }

  @Test
  fun `a gateway may be re-bound after its owner is gone`() {
    // The permission dialog can return after a rotation; the next bind must work
    // rather than leave the slot permanently dead.
    val slot = WeakReferenceSlot<Any>()
    val firstOwner = Any()
    slot.bind(firstOwner)
    slot.unbind(firstOwner)

    val secondOwner = Any()
    slot.bind(secondOwner)

    assertSame(secondOwner, slot.get())
  }
}
