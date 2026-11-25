package com.nous.hub.ui.overlay

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.repository.HubRepository
import com.nous.hub.data.settings.InteractionPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The prototype's app-level `notify(message)` handler, inlined into a tiny
 * interface so ViewModels can raise toasts without touching the UI layer.
 * `Navigation.kt` wires [OverlayViewModel] (which implements this) into the
 * hub and appearance ViewModels; unit tests capture messages instead.
 */
fun interface Notifier {
  fun notify(message: String)
}

/** Silent default — keeps existing constructor call sites compiling. */
object NoopNotifier : Notifier {
  override fun notify(message: String) = Unit
}

/**
 * The prototype's modal id — the string passed to `setModal(...)` in App.tsx.
 * Weather and tasks have no modal (the prototype never opens one for them).
 */
enum class HubModal {
  CALENDAR,
  SPOTIFY,
  INSTAGRAM,
  SOCIAL,
  MAIL,
  BRIEF,
  NOTIFICATIONS,
  PROFILE;

  companion object {
    /** Maps a hub card to its modal, mirroring `setModal(item.id)` in Search. */
    fun fromCard(card: HubCard): HubModal? =
      when (card) {
        HubCard.CALENDAR -> CALENDAR
        HubCard.SPOTIFY -> SPOTIFY
        HubCard.SOCIAL -> SOCIAL
        HubCard.INSTAGRAM -> INSTAGRAM
        HubCard.MAIL -> MAIL
        HubCard.WEATHER,
        HubCard.GMAIL,
        HubCard.TASKS,
        -> null
      }
  }
}

/**
 * The overlay state owner — ports the `modal`, `toast`, `joined` and `saved`
 * `useState` hooks that the prototype keeps in its `App()` component.
 *
 * Like the other shell ViewModels it is hoisted in `Navigation.kt` (pinned to
 * the Activity), so modals opened from the Hub cards, the Search results and
 * the header bell/avatar all share one state. `toast` auto-clears after the
 * prototype's 3600ms timeout; each new message restarts the timer (matching
 * the `useEffect` cleanup on every `toast` change).
 */
class OverlayViewModel(
  private val repository: HubRepository? = null,
  private val interactions: InteractionPreferences = InteractionPreferences(MapKeyValueStore()),
) : ViewModel(), Notifier {

  private val _modal = MutableStateFlow<HubModal?>(null)
  val modal: StateFlow<HubModal?> = _modal.asStateFlow()

  private val _toast = MutableStateFlow("")
  val toast: StateFlow<String> = _toast.asStateFlow()

  /** Calendar demo room - transient, outside the P-1…P-7 contract (§1.2). */
  private val _joined = MutableStateFlow(false)
  val joined: StateFlow<Boolean> = _joined.asStateFlow()

  /** P-8: "Save moment" is a persisted user choice. */
  val saved: StateFlow<Boolean> = interactions.saved

  /** "{connected.length} services in your demo orbit" (profile modal). */
  val connectedCount: StateFlow<Int> =
    (repository?.connectedServices?.map { it.size } ?: kotlinx.coroutines.flow.flowOf(0))
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialCount())

  private var toastJob: Job? = null

  // --- Modal routing -----------------------------------------------------------

  /** `setModal(name)` in App.tsx. */
  fun openModal(modal: HubModal) {
    _modal.value = modal
  }

  /** `setModal(item.id)` — the Search results' card → modal mapping. */
  fun openCardModal(card: HubCard) {
    HubModal.fromCard(card)?.let { _modal.value = it }
  }

  /** `setModal(null)` in App.tsx (dialog close / backdrop / back button). */
  fun closeModal() {
    _modal.value = null
  }

  // --- Toast ---------------------------------------------------------------------

  /** `notify(message)` in App.tsx — shows the toast for 3600ms. */
  override fun notify(message: String) {
    _toast.value = message
    toastJob?.cancel()
    toastJob =
      viewModelScope.launch {
        delay(TOAST_MILLIS)
        if (_toast.value == message) _toast.value = ""
      }
  }

  /** The toast's explicit dismiss button. */
  fun dismissToast() {
    toastJob?.cancel()
    _toast.value = ""
  }

  // --- Calendar modal demo room -----------------------------------------------------

  /**
   * The calendar modal's "Enter demo meeting" button — flips [joined] and
   * raises the prototype's join/leave toasts.
   */
  fun toggleJoined() {
    val joining = !_joined.value
    _joined.value = joining
    notify(if (joining) "You joined the demo meeting room" else "You left the demo meeting")
  }

  /** The Instagram modal's "Save moment" button (no toast in the prototype). */
  fun toggleSaved() {
    interactions.setSaved(!interactions.saved.value)
  }

  private fun initialCount(): Int = repository?.connectedServices?.value?.size ?: 0

  private companion object {
    const val TOAST_MILLIS = 3_600L
  }
}
