package com.nous.hub.ui.overlay

import androidx.lifecycle.viewModelScope
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.ServiceBrand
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Overlay state — the prototype's `modal`, `toast`, `joined` and `saved`
 * useState hooks, plus the 3600ms toast auto-dismiss.
 *
 * The toast timer runs on `viewModelScope` (the shared test scheduler), so
 * every test cancels the scope before returning — otherwise `runTest` hangs
 * waiting for the scheduler to go idle.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OverlayViewModelTest {

  private val testScheduler = TestCoroutineScheduler()

  @get:Rule val mainDispatcherRule = MainDispatcherRule(StandardTestDispatcher(testScheduler))

  @Test
  fun `notify shows the toast and auto-dismisses after 3600ms`() = runTest(testScheduler) {
    val viewModel = OverlayViewModel()
    val toasts = collectToasts(viewModel)
    runCurrent()

    viewModel.notify("Your demo hub is up to date")
    runCurrent()
    assertEquals("Your demo hub is up to date", toasts.last())

    advanceTimeBy(3_600)
    runCurrent()
    assertEquals("", toasts.last())

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `a new toast restarts the timer`() = runTest(testScheduler) {
    val viewModel = OverlayViewModel()
    val toasts = collectToasts(viewModel)
    runCurrent()

    viewModel.notify("First message")
    runCurrent()
    advanceTimeBy(3_000)
    runCurrent()

    viewModel.notify("Second message") // replaces before the first expires
    runCurrent()
    advanceTimeBy(3_000) // 6000ms since the first — the second still shows
    runCurrent()
    assertEquals("Second message", toasts.last())

    advanceTimeBy(600)
    runCurrent()
    assertEquals("", toasts.last())

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `dismissToast clears the message immediately`() = runTest(testScheduler) {
    val viewModel = OverlayViewModel()
    val toasts = collectToasts(viewModel)
    runCurrent()

    viewModel.notify("Card hidden. Restore it in Customize.")
    runCurrent()
    viewModel.dismissToast()
    runCurrent()
    assertEquals("", toasts.last())
    // The pending auto-dismiss timer must not resurrect the message.
    advanceTimeBy(3_600)
    runCurrent()
    assertEquals("", toasts.last())

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `toggleJoined flips the room state and raises the join toasts`() = runTest(testScheduler) {
    val viewModel = OverlayViewModel()
    val toasts = collectToasts(viewModel)
    val joined = collectJoined(viewModel)
    runCurrent()

    viewModel.toggleJoined()
    runCurrent()
    assertTrue(joined.last())
    assertEquals("You joined the demo meeting room", toasts.last())

    viewModel.toggleJoined()
    runCurrent()
    assertFalse(joined.last())
    assertEquals("You left the demo meeting", toasts.last())

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `toggleSaved flips the save-moment state without a toast`() = runTest(testScheduler) {
    val viewModel = OverlayViewModel()
    val toasts = collectToasts(viewModel)
    val saved = collectSaved(viewModel)
    runCurrent()

    viewModel.toggleSaved()
    runCurrent()
    assertTrue(saved.last())
    assertEquals("", toasts.last()) // the prototype's save button has no toast

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `modal routing opens closes and maps cards`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = OverlayViewModel(repository)
    val modals = mutableListOf<HubModal?>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.modal.toList(modals) }
    runCurrent()

    viewModel.openModal(HubModal.NOTIFICATIONS)
    runCurrent()
    assertEquals(HubModal.NOTIFICATIONS, modals.last())

    // The notifications modal's "See meeting" swaps to the calendar modal.
    viewModel.openModal(HubModal.CALENDAR)
    runCurrent()
    assertEquals(HubModal.CALENDAR, modals.last())

    viewModel.closeModal()
    runCurrent()
    assertNull(modals.last())

    // Search-result mapping: card ids → modal ids, per setModal(item.id).
    viewModel.openCardModal(HubCard.SPOTIFY)
    runCurrent()
    assertEquals(HubModal.SPOTIFY, modals.last())
    viewModel.openCardModal(HubCard.INSTAGRAM)
    runCurrent()
    assertEquals(HubModal.INSTAGRAM, modals.last())
    viewModel.openCardModal(HubCard.MAIL)
    runCurrent()
    assertEquals(HubModal.MAIL, modals.last())
    viewModel.openCardModal(HubCard.SOCIAL)
    runCurrent()
    assertEquals(HubModal.SOCIAL, modals.last())
    viewModel.closeModal()

    // Weather and tasks have no modal in the prototype — a no-op.
    viewModel.openCardModal(HubCard.WEATHER)
    runCurrent()
    assertNull(modals.last())
    viewModel.openCardModal(HubCard.TASKS)
    runCurrent()
    assertNull(modals.last())

    viewModel.viewModelScope.cancel()
  }

  @Test
  fun `connectedCount tracks the demo orbit`() = runTest(testScheduler) {
    val repository = InMemoryHubRepository()
    val viewModel = OverlayViewModel(repository)
    val counts = mutableListOf<Int>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.connectedCount.toList(counts) }
    runCurrent()

    assertEquals(5, counts.last())
    repository.toggleService(ServiceBrand.SPOTIFY)
    runCurrent()
    assertEquals(4, counts.last())

    viewModel.viewModelScope.cancel()
  }

  // --- helpers ----------------------------------------------------------------

  private fun TestScope.collectToasts(viewModel: OverlayViewModel): MutableList<String> {
    val toasts = mutableListOf<String>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.toast.toList(toasts) }
    return toasts
  }

  private fun TestScope.collectJoined(viewModel: OverlayViewModel): MutableList<Boolean> {
    val joined = mutableListOf<Boolean>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.joined.toList(joined) }
    return joined
  }

  private fun TestScope.collectSaved(viewModel: OverlayViewModel): MutableList<Boolean> {
    val saved = mutableListOf<Boolean>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.saved.toList(saved) }
    return saved
  }
}
