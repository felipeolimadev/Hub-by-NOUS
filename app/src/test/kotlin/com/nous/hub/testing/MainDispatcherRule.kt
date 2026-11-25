package com.nous.hub.testing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * JUnit4 rule that swaps [Dispatchers.Main] for a test dispatcher, so
 * ViewModels using `viewModelScope` + `stateIn` can be tested without a
 * device. Canonical pattern from the kotlinx-coroutines-test docs.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
  val testDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
  override fun starting(description: Description) = Dispatchers.setMain(testDispatcher)

  override fun finished(description: Description) = Dispatchers.resetMain()
}
