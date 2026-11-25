package com.nous.hub.ui.screens.services

import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.testing.MainDispatcherRule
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
 * The Services screen's orbit toggles must re-shape the shared hub state
 * (the same repository instance the hub renders from).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ServicesViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  @Test
  fun `initial orbit contains all five services`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = ServicesViewModel(repository)

    val states = mutableListOf<List<ServiceBrand>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.connectedServices.toList(states)
    }

    assertEquals(ServiceBrand.entries.toList(), states.last())
  }

  @Test
  fun `toggle removes and re-adds a service`() = runTest {
    val repository = InMemoryHubRepository()
    val viewModel = ServicesViewModel(repository)

    val states = mutableListOf<List<ServiceBrand>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.connectedServices.toList(states)
    }

    viewModel.toggleService(ServiceBrand.SPOTIFY)
    assertFalse(states.last().contains(ServiceBrand.SPOTIFY))
    assertEquals(4, states.last().size)

    viewModel.toggleService(ServiceBrand.SPOTIFY)
    assertTrue(states.last().contains(ServiceBrand.SPOTIFY))
    assertEquals(5, states.last().size)
  }
}
