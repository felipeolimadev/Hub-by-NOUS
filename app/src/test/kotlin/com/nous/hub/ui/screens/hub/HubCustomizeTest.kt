package com.nous.hub.ui.screens.hub

import androidx.lifecycle.viewModelScope
import com.nous.hub.data.mock.MockData
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.testing.MainDispatcherRule
import com.nous.hub.ui.overlay.Notifier
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Phase 3 hub behaviors — the customize mode (long-press entry, arrow/drag
 * reorder, swipe hide) and the prototype's `notify()` toasts raised by the
 * hub's own handlers.
 *
 * Same harness discipline as [HubInteractionsTest]: the ticker runs on the
 * shared test scheduler, so every test cancels `viewModelScope` before
 * returning.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HubCustomizeTest {

  private val testScheduler = TestCoroutineScheduler()

  @get:Rule val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher(testScheduler))

  @Test
  fun `customize mode toggles and can be entered directly`() = runTest(testScheduler) {
    val viewModel = HubViewModel(InMemoryHubRepository())
    val states = collectStates(viewModel)
    runCurrent()

    assertFalse(states.last().customizing)
    viewModel.setCustomizing(true) // the 650ms long-press path
    runCurrent()
    assertTrue(states.last().customizing)
    viewModel.toggleCustomize() // the "Done editing" button
    runCurrent()
    assertFalse(states.last().customizing)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `swipe hide removes the card and toasts the prototype copy`() = runTest(testScheduler) {
    val messages = mutableListOf<String>()
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository, Notifier { messages.add(it) })
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.dismissCard(HubCard.SPOTIFY)
    runCurrent()
    assertFalse(states.last().cards.contains(HubCard.SPOTIFY))
    assertEquals(listOf("Card hidden. Restore it in Customize."), messages)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `moveCard swaps the card with its neighbor`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.moveCard(HubCard.SPOTIFY, 1)
    runCurrent()
    assertEquals(MockData.initialCards[2], states.last().cards[1]) // weather moved up
    assertEquals(HubCard.SPOTIFY, states.last().cards[2])

    viewModel.moveCard(HubCard.SPOTIFY, -1) // and back
    runCurrent()
    assertEquals(MockData.initialCards, states.last().cards)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `restoreAll brings back hidden cards in the original order`() = runTest(testScheduler) {
    val messages = mutableListOf<String>()
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository, Notifier { messages.add(it) })
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.dismissCard(HubCard.INSTAGRAM)
    viewModel.moveCard(HubCard.SPOTIFY, 1)
    runCurrent()

    viewModel.restoreAll() // the customize banner's "Restore all"
    runCurrent()
    assertEquals(MockData.initialCards, states.last().cards)
    assertEquals(listOf("Card hidden. Restore it in Customize.", "All cards restored"), messages)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `refresh completion raises the up-to-date toast`() = runTest(testScheduler) {
    val messages = mutableListOf<String>()
    val viewModel = HubViewModel(InMemoryHubRepository(), Notifier { messages.add(it) })
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.refresh()
    runCurrent()
    advanceTimeBy(1_100)
    runCurrent()
    assertFalse(states.last().isRefreshing)
    assertEquals("Just now", states.last().lastSync)
    assertEquals(listOf("Your demo hub is up to date"), messages)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `restoreDemoHub restores the orbit and confirms with a toast`() = runTest(testScheduler) {
    val messages = mutableListOf<String>()
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository, Notifier { messages.add(it) })
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.dismissCard(HubCard.SPOTIFY)
    viewModel.setFilter(HubFilter.MUSIC)
    runCurrent()
    assertTrue(states.last().visibleCards.isEmpty())

    viewModel.restoreDemoHub() // the empty state's button
    runCurrent()
    assertEquals(MockData.initialCards, states.last().visibleCards)
    assertEquals(listOf("Card hidden. Restore it in Customize.", "Your demo hub is restored"), messages)

    viewModel.viewModelScope.cancel()
  }

  // --- Failed writes publish nothing (fix contract §7) ------------------------------

  @Test
  fun `a failed hide write neither removes the card nor claims success`() = runTest(testScheduler) {
    val store = MapKeyValueStore()
    val messages = mutableListOf<String>()
    val repository = InMemoryHubRepository(store)
    val viewModel = HubViewModel(repository, Notifier { messages.add(it) })
    val states = collectStates(viewModel)
    runCurrent()

    store.failWrites = true
    viewModel.dismissCard(HubCard.SPOTIFY)
    runCurrent()

    assertTrue(states.last().cards.contains(HubCard.SPOTIFY))
    assertTrue("a failed write must not toast a success", messages.isEmpty())
    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `a failed reset does not claim the layout was restored`() = runTest(testScheduler) {
    val store = MapKeyValueStore()
    val messages = mutableListOf<String>()
    val repository = InMemoryHubRepository(store)
    val viewModel = HubViewModel(repository, Notifier { messages.add(it) })
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.dismissCard(HubCard.INSTAGRAM)
    runCurrent()
    messages.clear()

    store.failWrites = true
    viewModel.restoreAll()
    runCurrent()

    assertFalse(states.last().cards.contains(HubCard.INSTAGRAM))
    assertTrue(messages.isEmpty())
    viewModel.viewModelScope.cancel()
  }

  // --- helpers ----------------------------------------------------------------

  private fun TestScope.collectStates(viewModel: HubViewModel): MutableList<HubUiState> {
    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.toList(states) }
    return states
  }
}
