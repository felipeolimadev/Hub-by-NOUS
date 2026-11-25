package com.nous.hub.ui.screens.search

import com.nous.hub.data.mock.MockData
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Search behavior — ported from the prototype's `searchResults` expression:
 * only in-orbit services, case-insensitive substring over "title sub".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  @Test
  fun `empty query shows every connected item`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = SearchViewModel(repository)

    val states = mutableListOf<List<com.nous.hub.data.model.SearchItem>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.results.toList(states)
    }

    assertEquals(MockData.searchItems, states.last())
    assertEquals("", viewModel.query.value)
  }

  @Test
  fun `query filters case-insensitively over title and subtitle`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = SearchViewModel(repository)

    val states = mutableListOf<List<com.nous.hub.data.model.SearchItem>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.results.toList(states)
    }

    viewModel.setQuery("Spotify")
    assertEquals(1, states.last().size)
    assertEquals(MockData.searchItems[1], states.last()[0])

    viewModel.setQuery("DESIGN")
    val titles = states.last().map { it.card }
    assertEquals(listOf(HubCard.CALENDAR, HubCard.SOCIAL), titles)

    viewModel.setQuery("alex.wanders")
    assertEquals(listOf(HubCard.INSTAGRAM), states.last().map { it.card })

    viewModel.setQuery("no-such-thing")
    assertTrue(states.last().isEmpty())
  }

  @Test
  fun `disconnected services drop out of the results`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = SearchViewModel(repository)

    val states = mutableListOf<List<com.nous.hub.data.model.SearchItem>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.results.toList(states)
    }

    repository.toggleService(ServiceBrand.MICROSOFT)
    assertTrue(states.last().none { it.card == HubCard.MAIL })
    assertEquals(4, states.last().size)
  }

  @Test
  fun `clear restores the full connected set`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = SearchViewModel(repository)

    val states = mutableListOf<List<com.nous.hub.data.model.SearchItem>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.results.toList(states)
    }

    viewModel.setQuery("calendar")
    assertEquals(1, states.last().size)
    viewModel.clear()
    assertEquals(MockData.searchItems, states.last())
  }
}
