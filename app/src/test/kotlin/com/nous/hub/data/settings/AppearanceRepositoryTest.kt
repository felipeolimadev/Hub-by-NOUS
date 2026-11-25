package com.nous.hub.data.settings

import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.ui.theme.AccentOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P-4 accent and P-5 haptics: defaults, live StateFlow updates, persistence across
 * re-instantiation (force-stop + relaunch), corruption and write failure.
 */
class AppearanceRepositoryTest {

  @Test
  fun `accent defaults to mint on a clean install`() {
    val repository = AppearanceRepository(MapKeyValueStore())
    assertEquals(AccentOption.MINT, repository.accent.value)
  }

  @Test
  fun `setAccent retints the stream`() {
    val repository = AppearanceRepository(MapKeyValueStore())
    repository.setAccent(AccentOption.LAVENDER)
    assertEquals(AccentOption.LAVENDER, repository.accent.value)

    repository.setAccent(AccentOption.PEACH)
    assertEquals(AccentOption.PEACH, repository.accent.value)
  }

  @Test
  fun `haptics default to enabled and can be toggled`() {
    val repository = AppearanceRepository(MapKeyValueStore())
    assertTrue(repository.hapticsEnabled.value)
    repository.setHapticsEnabled(false)
    assertFalse(repository.hapticsEnabled.value)
  }

  @Test
  fun `P-4 accent survives re-instantiation`() {
    val store = MapKeyValueStore()
    val first = AppearanceRepository(store)
    assertTrue(first.setAccent(AccentOption.LAVENDER))

    // A new instance over the same store == force-stop + relaunch. It is read in
    // the constructor, which is what makes "no mint flash" possible.
    val restarted = AppearanceRepository(store)
    assertEquals(AccentOption.LAVENDER, restarted.accent.value)
  }

  @Test
  fun `P-5 haptics survives re-instantiation`() {
    val store = MapKeyValueStore()
    assertTrue(AppearanceRepository(store).setHapticsEnabled(false))

    assertFalse(AppearanceRepository(store).hapticsEnabled.value)
  }

  @Test
  fun `an unknown accent name falls back to mint without losing haptics`() {
    val store =
      MapKeyValueStore(
        mapOf(
          "appearance.accent" to "OBSIDIAN",
          "appearance.haptics_enabled" to false,
        )
      )

    val repository = AppearanceRepository(store)

    assertEquals(AccentOption.MINT, repository.accent.value)
    assertFalse(repository.hapticsEnabled.value)
  }

  @Test
  fun `a failed accent write does not claim the new value`() {
    val store = MapKeyValueStore().apply { failWrites = true }
    val repository = AppearanceRepository(store)

    assertFalse(repository.setAccent(AccentOption.BLUE))
    assertEquals(AccentOption.MINT, repository.accent.value)
  }

  @Test
  fun `a failed haptics write does not claim the new value`() {
    val store = MapKeyValueStore().apply { failWrites = true }
    val repository = AppearanceRepository(store)

    assertFalse(repository.setHapticsEnabled(false))
    assertTrue(repository.hapticsEnabled.value)
  }
}
