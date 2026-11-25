package com.nous.hub.ui.screens.settings

import com.nous.hub.data.model.HubCard
import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.data.settings.AppearanceRepository
import com.nous.hub.testing.MainDispatcherRule
import com.nous.hub.ui.overlay.Notifier
import com.nous.hub.ui.theme.AccentOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Settings behavior — the accent picker retints the shared appearance
 * stream, the haptics preference persists, and "Reset layout" restores the
 * hub's original card order.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AppearanceViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  @Test
  fun `setAccent retints the stream the theme observes`() = runTest {
    val appearance = AppearanceRepository(MapKeyValueStore())
    val hub = InMemoryHubRepository()
    val viewModel = AppearanceViewModel(appearance, hub)

    val accents = mutableListOf<AccentOption>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.accent.toList(accents) }

    viewModel.setAccent(AccentOption.LAVENDER)
    assertEquals(AccentOption.LAVENDER, accents.last())
    viewModel.setAccent(AccentOption.BLUE)
    assertEquals(AccentOption.BLUE, accents.last())
    viewModel.setAccent(AccentOption.PEACH)
    assertEquals(AccentOption.PEACH, accents.last())
  }

  @Test
  fun `haptics preference toggles`() = runTest {
    val appearance = AppearanceRepository(MapKeyValueStore())
    val viewModel = AppearanceViewModel(appearance)

    val haptics = mutableListOf<Boolean>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.hapticsEnabled.toList(haptics) }

    assertTrue(haptics.last())
    viewModel.setHapticsEnabled(false)
    assertFalse(haptics.last())
    viewModel.setHapticsEnabled(true)
    assertTrue(haptics.last())
  }

  @Test
  fun `resetLayout brings back hidden cards in the original order`() = runTest {
    val appearance = AppearanceRepository(MapKeyValueStore())
    val hub = InMemoryHubRepository()
    val viewModel = AppearanceViewModel(appearance, hub)

    hub.dismissCard(HubCard.INSTAGRAM)
    hub.moveCard(HubCard.SPOTIFY, 1)
    assertFalse(hub.cards.value.contains(HubCard.INSTAGRAM))

    viewModel.resetLayout()
    assertEquals(
      listOf(
        HubCard.CALENDAR,
        HubCard.SPOTIFY,
        HubCard.WEATHER,
        HubCard.SOCIAL,
        HubCard.INSTAGRAM,
        HubCard.MAIL,
        HubCard.GMAIL,
        HubCard.TASKS,
      ),
      hub.cards.value,
    )
  }

  @Test
  fun `resetLayout without a hub repository is a no-op`() = runTest {
    val appearance = AppearanceRepository(MapKeyValueStore())
    val viewModel = AppearanceViewModel(appearance)
    viewModel.resetLayout() // must not throw
  }

  @Test
  fun `resetLayout raises the prototype toast`() = runTest {
    val appearance = AppearanceRepository(MapKeyValueStore())
    val hub = InMemoryHubRepository()
    val messages = mutableListOf<String>()
    val viewModel = AppearanceViewModel(appearance, hub, Notifier { messages.add(it) })

    viewModel.resetLayout()
    assertEquals(listOf("Your original layout is restored"), messages)
  }
}
