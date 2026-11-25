package com.nous.hub.ui.screens.hub

import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.testing.MainDispatcherRule
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScratchHangTest {

  private val testScheduler = TestCoroutineScheduler()

  @get:Rule val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher(testScheduler))

  @Test
  fun scratch() = runTest(testScheduler, timeout = kotlin.time.Duration.parse("20s")) {
    println("A: start")
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    println("B: vm created")
    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.toList(states) }
    println("C: collector launched")
    advanceTimeBy(1_000)
    println("D: advanced 1000, states=${states.size} progress=${states.lastOrNull()?.player?.progressSeconds}")
    viewModel.toggleShuffle()
    println("E: shuffled, states=${states.size} trackIndex=${states.lastOrNull()?.player?.trackIndex}")
    viewModel.viewModelScope.cancel()
    println("F: cancelled")
  }
}
