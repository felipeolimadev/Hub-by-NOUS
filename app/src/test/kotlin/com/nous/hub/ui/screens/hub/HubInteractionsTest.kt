package com.nous.hub.ui.screens.hub

import androidx.lifecycle.viewModelScope
import com.nous.hub.data.mock.MockData
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.testing.MainDispatcherRule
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
 * Time-driven hub behaviors — the demo playback ticker and pull-to-refresh.
 *
 * These tests share one [TestCoroutineScheduler] between `Dispatchers.Main`
 * (which `viewModelScope` and `stateIn` use) and `runTest`, so virtual time
 * drives the ticker deterministically:
 *  - `advanceTimeBy` moves the clock; `runCurrent` executes whatever became
 *    due (a tick) and lets the `stateIn` pipeline propagate the emission,
 *  - plain mutations (seek/shuffle/…) also need one `runCurrent` to reach
 *    the collected state.
 *
 * The infinite ticker is torn down explicitly at the end of each test via
 * `viewModelScope.cancel()`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HubInteractionsTest {

  private val testScheduler = TestCoroutineScheduler()

  @get:Rule val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher(testScheduler))

  @Test
  fun `progress advances one second at a time while playing`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    runTicks(2)
    val player = states.last().player
    assertTrue(player.playing)
    assertEquals(0, player.trackIndex)
    assertEquals(MockData.tracks[0].title, repository.tracks[player.trackIndex].title)
    assertEquals(156, player.progressSeconds) // prototype starts at 154

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `pausing stops the ticker`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.togglePlay()
    runCurrent()
    assertFalse(states.last().player.playing)

    runTicks(5)
    assertEquals(154, states.last().player.progressSeconds)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `resuming restarts the ticker from the paused position`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    runTicks(1)
    viewModel.togglePlay() // pause
    runTicks(3)
    assertEquals(155, states.last().player.progressSeconds)

    viewModel.togglePlay() // resume
    runTicks(1)
    assertEquals(156, states.last().player.progressSeconds)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `reaching the track end advances to the next track`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.seek(488) // one second before "Weightless" (489s) ends
    runCurrent()
    runTicks(1)

    val player = states.last().player
    assertEquals(1, player.trackIndex)
    assertEquals(0, player.progressSeconds)
    assertEquals(MockData.tracks[1].title, repository.tracks[player.trackIndex].title)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `repeat loops the same track`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.toggleRepeat()
    runCurrent()
    viewModel.seek(488)
    runCurrent()
    runTicks(1)

    val player = states.last().player
    assertTrue(player.repeat)
    assertEquals(0, player.trackIndex)
    assertEquals(0, player.progressSeconds)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `nextTrack wraps around the playlist and resets progress`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    runTicks(1)
    viewModel.nextTrack(-1) // before index 0 → wraps to the last track
    runCurrent()

    assertEquals(2, states.last().player.trackIndex)
    assertEquals(0, states.last().player.progressSeconds)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `turning shuffle on also skips forward`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.toggleShuffle()
    runCurrent()

    val player = states.last().player
    assertTrue(player.shuffle)
    assertEquals(1, player.trackIndex)
    assertEquals(0, player.progressSeconds)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `refresh spins then stamps Just now`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    viewModel.refresh()
    runCurrent()
    assertTrue(states.last().isRefreshing)

    advanceTimeBy(1_100) // prototype: 1100ms
    runCurrent()
    assertFalse(states.last().isRefreshing)
    assertEquals("Just now", states.last().lastSync)

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `task checkbox toggles update the count`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = HubViewModel(repository)
    val states = collectStates(viewModel)
    runCurrent()

    assertEquals(1, states.last().tasks.count { it.isDone }) // third task starts checked
    viewModel.setTaskDone("Review the new onboarding flow", true)
    runCurrent()
    assertEquals(2, states.last().tasks.count { it.isDone })

    viewModel.viewModelScope.cancel()
  }

  // --- helpers ----------------------------------------------------------------

  private fun TestScope.collectStates(viewModel: HubViewModel): MutableList<HubUiState> {
    val states = mutableListOf<HubUiState>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.toList(states) }
    return states
  }

  /** Fires exactly [count] ticker seconds: move the clock, then run what became due. */
  private fun TestScope.runTicks(count: Int) {
    repeat(count) {
      advanceTimeBy(1_000)
      runCurrent()
    }
  }
}
