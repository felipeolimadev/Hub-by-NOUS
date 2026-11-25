package com.nous.hub.ui.screens.hub

import androidx.lifecycle.viewModelScope
import com.nous.hub.data.mock.MockData
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Proves the ViewModel harness: the hub state flows from the in-memory
 * repository through [HubViewModel.uiState] and reacts to orbit changes and
 * the feed filters.
 *
 * NOTE: [HubViewModel] runs an infinite playback ticker on `viewModelScope`
 * (on `Dispatchers.Main`, i.e. the rule's test scheduler). `runTest` only
 * completes when the shared scheduler goes idle, so every test cancels the
 * scope before returning — mirroring how the real app tears the ViewModel
 * down in `onCleared`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HubViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  @Test
  fun `initial state exposes the prototype card order and full orbit`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.uiState.toList(states)
    }

    val latest = states.last()
    assertEquals(MockData.initialCards, latest.cards)
    assertEquals(ServiceBrand.entries.toList(), latest.connectedServices)
    assertEquals(8, latest.visibleCardCount)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `presentation filter shows Gmail without changing saved card state`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    assertEquals(MockData.initialCards, viewModel.uiState.value.cards)
    assertEquals(listOf(HubCard.GMAIL), viewModel.uiState.value.presentationCards)
    assertEquals(MockData.initialCards, viewModel.uiState.value.visibleCards)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `toggling a service changes the visible card count`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.uiState.toList(states)
    }

    repository.toggleService(ServiceBrand.SPOTIFY)
    assertEquals(7, states.last().visibleCardCount)
    assertTrue(HubCard.SPOTIFY !in states.last().visibleCards)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `dismiss removes a card from the stream`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.uiState.toList(states)
    }

    repository.dismissCard(HubCard.CALENDAR)
    assertEquals(7, states.last().cards.size)
    assertTrue(HubCard.CALENDAR !in states.last().cards)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `filter chips narrow the visible card set per prototype`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.uiState.toList(states)
    }

    viewModel.setFilter(HubFilter.WORK)
    assertEquals(
      listOf(HubCard.CALENDAR, HubCard.MAIL, HubCard.GMAIL, HubCard.TASKS),
      states.last().visibleCards,
    )
    viewModel.setFilter(HubFilter.MUSIC)
    assertEquals(listOf(HubCard.SPOTIFY), states.last().visibleCards)
    viewModel.setFilter(HubFilter.SOCIAL)
    assertEquals(listOf(HubCard.SOCIAL, HubCard.INSTAGRAM), states.last().visibleCards)
    viewModel.setFilter(HubFilter.FOR_YOU)
    assertEquals(MockData.initialCards, states.last().visibleCards)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `filter respects the connected orbit`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.uiState.toList(states)
    }

    repository.toggleService(ServiceBrand.MICROSOFT)
    viewModel.setFilter(HubFilter.WORK)
    // mail/tasks belong to Microsoft — the Google calendar and Gmail remain.
    assertEquals(listOf(HubCard.CALENDAR, HubCard.GMAIL), states.last().visibleCards)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `restoreDemoHub reconnects services and resets the filter`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)

    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.uiState.toList(states)
    }

    repository.dismissCard(HubCard.SPOTIFY)
    repository.toggleService(ServiceBrand.INSTAGRAM)
    viewModel.setFilter(HubFilter.MUSIC)
    assertTrue(states.last().visibleCards.isEmpty())

    viewModel.restoreDemoHub()
    assertEquals(MockData.initialCards, states.last().visibleCards)
    assertEquals(MockData.initialCards.size, states.last().visibleCardCount)

    viewModel.viewModelScope.cancel()
  }
}
