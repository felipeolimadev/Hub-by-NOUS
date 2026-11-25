package com.nous.hub.data.settings

import com.nous.hub.data.persistence.MapKeyValueStore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-8: the Instagram like and "Save moment" choices survive re-instantiation,
 * default to off, and never claim a write that failed.
 */
class InteractionPreferencesTest {

  @Test
  fun `both choices default to off`() {
    val preferences = InteractionPreferences(MapKeyValueStore())
    assertFalse(preferences.liked.value)
    assertFalse(preferences.saved.value)
  }

  @Test
  fun `the like round-trips across re-instantiation`() {
    val store = MapKeyValueStore()
    assertTrue(InteractionPreferences(store).setLiked(true))

    assertTrue(InteractionPreferences(store).liked.value)
  }

  @Test
  fun `the saved moment round-trips across re-instantiation`() {
    val store = MapKeyValueStore()
    assertTrue(InteractionPreferences(store).setSaved(true))

    assertTrue(InteractionPreferences(store).saved.value)
  }

  @Test
  fun `unliking is persisted too`() {
    val store = MapKeyValueStore()
    InteractionPreferences(store).setLiked(true)
    assertTrue(InteractionPreferences(store).setLiked(false))

    assertFalse(InteractionPreferences(store).liked.value)
  }

  @Test
  fun `a failed write is reported and the state is unchanged`() {
    val store = MapKeyValueStore().apply { failWrites = true }
    val preferences = InteractionPreferences(store)

    assertFalse(preferences.setLiked(true))
    assertFalse(preferences.setSaved(true))
    assertFalse(preferences.liked.value)
    assertFalse(preferences.saved.value)
  }
}
