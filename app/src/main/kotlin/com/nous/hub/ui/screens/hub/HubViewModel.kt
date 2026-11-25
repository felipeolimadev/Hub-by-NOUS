package com.nous.hub.ui.screens.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nous.hub.data.model.HubCard
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.model.TaskItem
import com.nous.hub.data.model.Track
import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.repository.HubRepository
import com.nous.hub.data.settings.InteractionPreferences
import com.nous.hub.ui.overlay.NoopNotifier
import com.nous.hub.ui.overlay.Notifier
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The hub's category chips (`.filter-tabs` in the prototype). The card
 * membership is ported verbatim from the `filtered` expression in App.tsx:
 * Work → calendar/mail/tasks, Music → spotify, Social → social/instagram.
 */
enum class HubFilter(val label: String) {
  FOR_YOU("For you"),
  WORK("Work"),
  MUSIC("Music"),
  SOCIAL("Social");

  /** Cards that belong to this category. */
  fun matches(card: HubCard): Boolean =
    when (this) {
      FOR_YOU -> true
      WORK -> card == HubCard.CALENDAR || card == HubCard.MAIL || card == HubCard.GMAIL || card == HubCard.TASKS
      MUSIC -> card == HubCard.SPOTIFY
      SOCIAL -> card == HubCard.SOCIAL || card == HubCard.INSTAGRAM
    }

  companion object {
    val ALL: List<HubFilter> = entries.toList()
  }
}

/**
 * The Spotify card's playback state — ports the prototype's `playing`,
 * `trackIndex`, `progress`, `shuffle` and `repeat` useState hooks.
 * [progressSeconds] starts at 154, matching `useState(154)` in App.tsx.
 */
data class PlayerState(
  val playing: Boolean = true,
  val trackIndex: Int = 0,
  val progressSeconds: Int = 154,
  val shuffle: Boolean = false,
  val repeat: Boolean = false,
)

/** Immutable snapshot of the hub state consumed by [HubScreen]. */
data class HubUiState(
  val cards: List<HubCard> = emptyList(),
  val connectedServices: List<ServiceBrand> = emptyList(),
  val filter: HubFilter = HubFilter.FOR_YOU,
  val isRefreshing: Boolean = false,
  val lastSync: String = "Just now",
  val tasks: List<TaskItem> = emptyList(),
  val player: PlayerState = PlayerState(),
  val liked: Boolean = false,
  val customizing: Boolean = false,
) {
  /** The prototype's `filtered` list — in-orbit cards matching the category. */
  val visibleCards: List<HubCard>
    get() = cards.filter { it.service in connectedServices }.filter { filter.matches(it) }

  /** Temporary Hub-only presentation allowlist. It never changes saved card order or visibility. */
  val presentationCards: List<HubCard>
    get() {
      val availableCards = cards.filter { it.service in connectedServices }
      return HubPresentationFilter.allowedCards?.let { allowed ->
        availableCards.filter { it in allowed }
      } ?: visibleCards
    }

  val visibleCardCount: Int
    get() = visibleCards.size
}

/** Reversible presentation filter for the current product slice; set to null to show all cards. */
internal object HubPresentationFilter {
  val allowedCards: Set<HubCard>? = setOf(HubCard.GMAIL)
}

/**
 * Hub state owner — everything the prototype keeps in `App()`'s useState
 * hooks for the daily overview: card set, filter, pull-to-refresh, tasks,
 * the demo soundtrack player, the Instagram like and the customize mode.
 *
 * The playback ticker mirrors the prototype's `setInterval(..., 1000)`:
 * while playing, one second advances the progress; reaching the track's end
 * advances to the next track unless repeat is on (then it loops).
 *
 * [notifier] is the prototype's `notify()` — raised by the same handlers
 * that call it in App.tsx (refresh completion, card hide, restore actions).
 */
class HubViewModel(
  private val repository: HubRepository,
  private val notifier: Notifier = NoopNotifier,
  private val interactions: InteractionPreferences = InteractionPreferences(MapKeyValueStore()),
) : ViewModel() {

  private val _filter = MutableStateFlow(HubFilter.FOR_YOU)
  private val _isRefreshing = MutableStateFlow(false)
  private val _lastSync = MutableStateFlow("Just now")
  private val _player = MutableStateFlow(PlayerState())
  private val _customizing = MutableStateFlow(false)
  private var tickerJob: Job? = null

  init {
    syncTicker()
  }

  /** Bundles the local flows so no `combine` call exceeds its 5-arity API. */
  private data class Meta(
    val filter: HubFilter,
    val isRefreshing: Boolean,
    val lastSync: String,
    val player: PlayerState,
    val liked: Boolean,
    val customizing: Boolean,
  )

  val uiState: StateFlow<HubUiState> =
    combine(
        repository.cards,
        repository.connectedServices,
        repository.tasks,
        combine(
          _filter,
          _isRefreshing,
          _lastSync,
          combine(_player, interactions.liked, _customizing.asStateFlow()) { player, liked, customizing ->
            Triple(player, liked, customizing)
          },
        ) { filter, refreshing, lastSync, (player, liked, customizing) ->
          Meta(filter, refreshing, lastSync, player, liked, customizing)
        },
      ) { cards, connectedServices, tasks, meta ->
        HubUiState(
          cards = cards,
          connectedServices = connectedServices,
          filter = meta.filter,
          isRefreshing = meta.isRefreshing,
          lastSync = meta.lastSync,
          tasks = tasks,
          player = meta.player,
          liked = meta.liked,
          customizing = meta.customizing,
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialState())

  /**
   * The first frame must already show the **restored** order, tasks and like —
   * an empty `HubUiState()` would flash the empty-hub state before the combine
   * emits (persistence-and-data-contract.md §1.1, "no flash of default state").
   */
  private fun initialState(): HubUiState =
    HubUiState(
      cards = repository.cards.value,
      connectedServices = repository.connectedServices.value,
      filter = _filter.value,
      isRefreshing = _isRefreshing.value,
      lastSync = _lastSync.value,
      tasks = repository.tasks.value,
      player = _player.value,
      liked = interactions.liked.value,
      customizing = _customizing.value,
    )

  /** The demo soundtrack (static in the prototype). */
  val tracks: List<Track>
    get() = repository.tracks

  // --- Feed toolbar ---------------------------------------------------------

  fun setFilter(filter: HubFilter) {
    _filter.value = filter
  }

  /**
   * The prototype's `refresh()` — spins for 1100ms, then stamps "Just now"
   * and raises the "Your demo hub is up to date" toast.
   */
  fun refresh() {
    if (_isRefreshing.value) return
    _isRefreshing.value = true
    viewModelScope.launch {
      delay(REFRESH_MILLIS)
      _isRefreshing.value = false
      _lastSync.value = "Just now"
      notifier.notify("Your demo hub is up to date")
    }
  }

  /** The empty-state's "Restore demo hub" button (filter resets to For you). */
  fun restoreDemoHub() {
    // P-6: a failed layout write must not be presented as a successful restore.
    if (repository.restoreCardsAndServices()) {
      _filter.value = HubFilter.FOR_YOU
      notifier.notify("Your demo hub is restored")
    }
  }

  // --- Customize mode ---------------------------------------------------------------

  /** The prototype's `customizing` useState + its toggle button. */
  fun toggleCustomize() {
    _customizing.value = !_customizing.value
  }

  /** `setCustomizing(...)` — the long-press hold and `navigate()` use this. */
  fun setCustomizing(active: Boolean) {
    _customizing.value = active
  }

  /** `move(id, direction)` in App.tsx — swaps a card with its neighbor. */
  fun moveCard(card: HubCard, direction: Int) {
    repository.moveCard(card, direction)
  }

  /**
   * `dismiss(id)` in App.tsx — hides the card and toasts
   * "Card hidden. Restore it in Customize."
   *
   * The toast is the success claim, so it only fires when the write landed (P-6):
   * otherwise the card is still on screen while the app says it was hidden.
   */
  fun dismissCard(card: HubCard) {
    if (repository.dismissCard(card)) notifier.notify("Card hidden. Restore it in Customize.")
  }

  /**
   * The customize banner's "Restore all" button — brings back hidden cards in
   * the original order and toasts "All cards restored".
   */
  fun restoreAll() {
    if (repository.restoreCardOrder()) notifier.notify("All cards restored")
  }

  // --- Cards' local interactions ---------------------------------------------

  fun toggleLike() {
    // P-8: the like is a persisted choice; the flow only moves after the write.
    interactions.setLiked(!interactions.liked.value)
  }

  fun setTaskDone(label: String, done: Boolean) {
    // P-7: the checkbox reads the repository flow, which only moves when stored.
    repository.setTaskDone(label, done)
  }

  // --- Demo playback ------------------------------------------------------------

  fun togglePlay() {
    _player.update { it.copy(playing = !it.playing) }
    syncTicker()
  }

  fun seek(seconds: Int) {
    _player.update { it.copy(progressSeconds = seconds.coerceIn(0, currentTrackDuration)) }
  }

  /** `nextTrack(direction)` in App.tsx — ±1 wraps around the playlist. */
  fun nextTrack(direction: Int) {
    _player.update {
      it.copy(
        trackIndex = (it.trackIndex + direction + repository.tracks.size) % repository.tracks.size,
        progressSeconds = 0,
      )
    }
  }

  /** Turning shuffle on also skips forward, as in the prototype. */
  fun toggleShuffle() {
    val turningOn = !_player.value.shuffle
    _player.update { it.copy(shuffle = turningOn) }
    if (turningOn) nextTrack(1)
  }

  fun toggleRepeat() {
    _player.update { it.copy(repeat = !it.repeat) }
  }

  private fun syncTicker() {
    tickerJob?.cancel()
    if (!_player.value.playing) return
    tickerJob =
      viewModelScope.launch {
        while (true) {
          delay(TICK_MILLIS)
          tickOnce()
        }
      }
  }

  private fun tickOnce() {
    val state = _player.value
    if (!state.playing) return
    val next = state.progressSeconds + 1
    if (next >= currentTrackDuration) {
      _player.value =
        state.copy(
          trackIndex =
            if (state.repeat) state.trackIndex
            else (state.trackIndex + 1) % repository.tracks.size,
          progressSeconds = 0,
        )
    } else {
      _player.value = state.copy(progressSeconds = next)
    }
  }

  private val currentTrackDuration: Int
    get() = repository.tracks[_player.value.trackIndex].durationSeconds

  override fun onCleared() {
    tickerJob?.cancel()
  }

  private companion object {
    const val REFRESH_MILLIS = 1_100L
    const val TICK_MILLIS = 1_000L
  }
}

/** `time()` in App.tsx — formats seconds as `m:ss`. */
fun formatTrackTime(seconds: Int): String =
  "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
