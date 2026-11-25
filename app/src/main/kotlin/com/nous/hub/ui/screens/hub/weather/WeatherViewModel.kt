package com.nous.hub.ui.screens.hub.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nous.hub.data.weather.LocationPermissionStatus
import com.nous.hub.data.weather.StaleReason
import com.nous.hub.data.weather.TemperatureUnit
import com.nous.hub.data.weather.WeatherErrorReason
import com.nous.hub.data.weather.WeatherFetchResult
import com.nous.hub.data.weather.WeatherRepository
import com.nous.hub.data.weather.WeatherRules
import com.nous.hub.data.weather.WeatherSnapshot
import com.nous.hub.data.weather.resolveLocationPermission
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The nine card states of the UI spec, in the spec's own names (§2.1).
 * This is the single state machine the card and the Settings status row read.
 */
sealed interface WeatherUiState {
  /** No permission yet, never asked, not dismissed: rationale copy + CTA. */
  data object NotRequested : WeatherUiState

  /** Waiting for the system permission dialog the user just triggered. */
  data object Locating : WeatherUiState

  /** Fetching. [cached] stays on screen when present — never a skeleton flash. */
  data class Loading(val cached: WeatherSnapshot?) : WeatherUiState

  data class Fresh(val snapshot: WeatherSnapshot) : WeatherUiState

  data class Stale(val snapshot: WeatherSnapshot, val reason: StaleReason) : WeatherUiState

  data class Error(val reason: WeatherErrorReason) : WeatherUiState

  data object Denied : WeatherUiState

  data object Blocked : WeatherUiState

  /** "Not now" was tapped: a 56dp single row, persisted across launches. */
  data object Collapsed : WeatherUiState
}

/** Everything the weather surfaces render, incl. the two persisted preferences. */
data class WeatherUiModel(
  val state: WeatherUiState,
  val units: TemperatureUnit = TemperatureUnit.CELSIUS,
  val autoRefreshOnOpen: Boolean = true,
)

/**
 * The two live permission facts. Deliberately *not* cached inside the ViewModel:
 * every call re-reads the platform (the skill's "never cache permission state").
 */
interface LocationPermissionGateway {
  fun isGranted(): Boolean

  /** `shouldShowRequestPermissionRationale` for coarse-or-fine. */
  fun canAskAgain(): Boolean
}

/**
 * Weather state machine (spec §2.2).
 *
 * Ownership: the repository fetches/caches/persists; this class only decides which
 * of the nine states is on screen and when to ask for permission. The system dialog
 * itself is always launched by the UI (it needs an Activity), signalled through
 * [permissionRequests]; results come back via [onPermissionResult].
 *
 * No infinite ticker lives here on purpose (AGENTS.md §6): freshness is re-evaluated
 * by [revalidate] from a composition-scoped 30s tick.
 */
class WeatherViewModel(
  private val repository: WeatherRepository,
  /**
   * Public because the UI boundary rebinds it to the **current** Activity on
   * rotation. The production implementation holds the Activity weakly (security
   * review S-1): an Activity-retained ViewModel must never pin its owner.
   */
  val permissionGateway: LocationPermissionGateway,
  private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

  private val preferences = repository.preferences

  /**
   * Cold-start cache read, once, before any state exists (§3 of the persistence
   * contract: permission check → cache read → state). The repository applies
   * retention on this read and dispatches any repair to IO, so this stays a tiny
   * synchronous read and never commits on the frame thread.
   */
  private val initialCache: WeatherSnapshot? = repository.cachedSnapshot()

  /**
   * The first frame must already be the right card. `NotRequested` is a real
   * state, so it must not be the seed that every cold start paints before the
   * persisted dismissal/permission/cache resolve — that was the P-3 defect and a
   * visible "not set up" flash for a user who had everything set up.
   */
  private val _state = MutableStateFlow(coldStartState())
  val state: StateFlow<WeatherUiState> = _state.asStateFlow()

  private val _permissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  /** One-shot "launch the system dialog now" signal, observed by the UI host. */
  val permissionRequests: SharedFlow<Unit> = _permissionRequests.asSharedFlow()

  private var fetchJob: Job? = null

  val uiState: StateFlow<WeatherUiModel> =
    combine(_state, preferences.state) { state, prefs ->
        WeatherUiModel(state = state, units = prefs.units, autoRefreshOnOpen = prefs.autoRefreshOnOpen)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue =
          WeatherUiModel(
            state = _state.value,
            units = preferences.units,
            autoRefreshOnOpen = preferences.autoRefreshOnOpen,
          ),
      )

  init {
    restoreOnLaunch()
  }

  // --- Cold start -----------------------------------------------------------------

  /**
   * The state the card resolves to before its first frame, from persisted facts
   * only. No fetch: a stale/absent cache with a live grant resolves to
   * `Loading(cached)` and [restoreOnLaunch] starts the fetch.
   *
   * P-3 ordering (fix contract §1): a persisted dismissal is the *first* check. A
   * grant does not outrank the user's "not now" — otherwise a later cold start
   * would silently turn weather back on after a force-stop.
   */
  private fun coldStartState(): WeatherUiState {
    if (preferences.promptDismissed) return WeatherUiState.Collapsed
    return when (resolveStatus()) {
      LocationPermissionStatus.GRANTED ->
        initialCache
          ?.takeIf { WeatherRules.isFresh(it.observedAtEpochMillis, clock()) }
          ?.let { WeatherUiState.Fresh(it) }
          // No usable cache: keep whatever cached values exist on screen and fetch.
          ?: WeatherUiState.Loading(initialCache)
      LocationPermissionStatus.DENIED -> WeatherUiState.Denied
      LocationPermissionStatus.BLOCKED -> WeatherUiState.Blocked
      LocationPermissionStatus.NOT_REQUESTED -> WeatherUiState.NotRequested
    }
  }

  private fun restoreOnLaunch() {
    // P-3 first: "Not now" survives a grant, a force-stop and a recreation.
    if (preferences.promptDismissed) {
      _state.value = WeatherUiState.Collapsed
      return
    }
    // Retention already ran on the cache read. Only a granted user with no usable
    // cached snapshot needs the network at launch; a fresh cache is on screen.
    if (resolveStatus() == LocationPermissionStatus.GRANTED && _state.value !is WeatherUiState.Fresh) {
      startLoad(forceNewLocation = false)
    }
  }

  // --- User actions ---------------------------------------------------------------

  /**
   * "Use my location" / "Try again" / "Turn on".
   *
   * Never called on launch: this is the *only* path that can raise the system
   * dialog, which is what makes the card's rationale copy the pre-prompt.
   */
  fun requestLocation() {
    if (preferences.promptDismissed) preferences.setPromptDismissed(false)
    when (resolveStatus()) {
      LocationPermissionStatus.GRANTED -> startLoad(forceNewLocation = true)
      LocationPermissionStatus.BLOCKED ->
        // Re-requesting here silently no-ops; send the user to Settings instead.
        _state.value = WeatherUiState.Blocked
      LocationPermissionStatus.DENIED,
      LocationPermissionStatus.NOT_REQUESTED,
      -> {
        preferences.markLocationRequested()
        _state.value = WeatherUiState.Locating
        _permissionRequests.tryEmit(Unit)
      }
    }
  }

  /** Result of the system dialog, reported by the UI host. */
  fun onPermissionResult(granted: Boolean) {
    if (granted) {
      preferences.setPromptDismissed(false)
      startLoad(forceNewLocation = true)
    } else if (permissionGateway.canAskAgain()) {
      // Ordinary denial: the card keeps "Try again", so the re-request flow stays
      // intact and the cached snapshot is untouched.
      _state.value = WeatherUiState.Denied
    } else {
      enterBlocked()
    }
  }

  /**
   * "Not now" in any permission/error state → the persisted 56dp row.
   *
   * Retention (§6): an explicit collapse also drops the cached snapshot. The user
   * asked NOUS to stop showing weather; keeping a location-derived snapshot on
   * disk would contradict that choice.
   */
  fun collapse() {
    fetchJob?.cancel()
    preferences.setPromptDismissed(true)
    discardSnapshot()
    _state.value = WeatherUiState.Collapsed
  }

  /**
   * Pull-to-refresh and the card's "Update" action. Never raises the permission dialog.
   *
   * A dismissed card is **not a refresh target**. The hub's pull-to-refresh gesture
   * is screen-wide, so without this guard a swipe anywhere on the hub fetched the
   * forecast for a user who had said "not now", rewrote the very snapshot the
   * dismissal purged, and left the row reading `Collapsed` — a fetch the user never
   * asked for, from a surface that says weather is off (SEC-FIX-001, design-QA
   * finding). No fix is acquired, no network call is made, no place lookup is
   * issued and the cache is not touched. Every non-dismissed state is unchanged.
   */
  fun refresh() {
    if (preferences.promptDismissed) return
    if (_state.value is WeatherUiState.Collapsed) return
    if (!permissionGateway.isGranted()) return
    if (_state.value is WeatherUiState.Locating) return
    startLoad(forceNewLocation = false)
  }

  /**
   * Error-state CTA (?2.2).
   *
   * A location failure re-acquires a fix; a forecast failure reuses the session
   * fix ? a `FetchTimeout` retry must never spin location again. The two reasons
   * are distinct states precisely so this branch can be right (`LOCATION_TIMEOUT`
   * vs `FETCH_TIMEOUT`, E-10).
   */
  fun retry() {
    if (_state.value is WeatherUiState.Locating) return
    when (val current = _state.value) {
      is WeatherUiState.Error ->
        startLoad(
          forceNewLocation =
            current.reason == WeatherErrorReason.LOCATION_TIMEOUT ||
              current.reason == WeatherErrorReason.LOCATION_SERVICES_OFF,
        )
      else -> refresh()
    }
  }

  // --- Lifecycle ------------------------------------------------------------------

  /**
   * `ON_RESUME` (§2.2 / §2.3.3): recovers from the system settings round-trip,
   * notices a revocation, and refreshes only when the preference says so.
   *
   * P-3 coherence (Kotlin review M1): resume must **never** clear the persisted
   * dismissal. `Collapsed` means the user said "not now"; it is left on screen by
   * every resume path. The only things that clear it are explicit user actions —
   * "Turn on"/"Use my location" ([requestLocation]) and granting the dialog
   * ([onPermissionResult]) — or a grant observed while the card was asking
   * (`Denied`/`Blocked`/`NotRequested` → load), which is consent too.
   */
  fun onResume() {
    val status = resolveStatus()
    if (status != LocationPermissionStatus.GRANTED) {
      // A revocation invalidates a fetch already in flight (fix contract §3): its
      // late result must neither publish `Fresh` nor leave a snapshot behind.
      fetchJob?.cancel()
      // Permanent revocation also expires the snapshot (§6): the data belongs to
      // a permission the user has taken away.
      if (status == LocationPermissionStatus.BLOCKED) discardSnapshot()
      when (_state.value) {
        is WeatherUiState.Fresh,
        is WeatherUiState.Stale,
        is WeatherUiState.Loading,
        is WeatherUiState.Locating,
        // Fix contract §4: an error is not a resting place after a revocation —
        // leaving it there makes "Try again" an inert button with no explanation.
        is WeatherUiState.Error,
        // A second revocation that ends in "don't ask again" must say so, not keep
        // offering a dialog Android will refuse.
        is WeatherUiState.Denied,
        -> _state.value =
          if (status == LocationPermissionStatus.BLOCKED) WeatherUiState.Blocked else WeatherUiState.Denied
        else -> Unit
      }
      return
    }

    when (val current = _state.value) {
      is WeatherUiState.Denied,
      is WeatherUiState.Blocked,
      is WeatherUiState.NotRequested,
      -> {
        // Granting the permission (in the dialog or in system Settings) is the
        // consent action that ends the dismissal.
        preferences.setPromptDismissed(false)
        startLoad(forceNewLocation = true)
      }
      is WeatherUiState.Error ->
        if (current.reason == WeatherErrorReason.LOCATION_SERVICES_OFF && repository.isLocationEnabled()) {
          startLoad(forceNewLocation = true)
        }
      is WeatherUiState.Fresh ->
        if (shouldAutoRefresh(current.snapshot)) startLoad(forceNewLocation = false)
      is WeatherUiState.Stale ->
        if (shouldAutoRefresh(current.snapshot)) startLoad(forceNewLocation = false)
      // Collapsed means the user said "not now"; a later grant must not override it.
      is WeatherUiState.Collapsed,
      is WeatherUiState.Locating,
      is WeatherUiState.Loading,
      -> Unit
    }
  }

  /** Composition-scoped 30s tick: `Fresh` becomes `Stale(Age)` at the TTL. */
  fun revalidate() {
    when (val current = _state.value) {
      is WeatherUiState.Fresh ->
        if (!WeatherRules.isFresh(current.snapshot.observedAtEpochMillis, clock())) {
          _state.value = WeatherUiState.Stale(current.snapshot, StaleReason.AGE)
        }
      is WeatherUiState.Stale ->
        // Only an age-stale snapshot may become Fresh again (a clock correction).
        // `Stale(Offline)` describes a failed refresh while connectivity is still
        // absent: the snapshot's age says nothing about that, so promoting it back
        // to `Fresh` would claim live data nobody fetched.
        if (current.reason == StaleReason.AGE &&
          WeatherRules.isFresh(current.snapshot.observedAtEpochMillis, clock())
        ) {
          _state.value = WeatherUiState.Fresh(current.snapshot)
        }
      else -> Unit
    }
  }

  // --- Preferences (Settings) ------------------------------------------------------

  /** @return false when the write did not land — the control must revert. */
  fun setUnits(units: TemperatureUnit): Boolean = preferences.setUnits(units)

  /** @return false when the write did not land — the control must revert. */
  fun setAutoRefreshOnOpen(enabled: Boolean): Boolean = preferences.setAutoRefreshOnOpen(enabled)

  // --- Internals -------------------------------------------------------------------

  private fun shouldAutoRefresh(snapshot: WeatherSnapshot): Boolean =
    preferences.autoRefreshOnOpen && !WeatherRules.isFresh(snapshot.observedAtEpochMillis, clock())

  private fun resolveStatus(): LocationPermissionStatus =
    resolveLocationPermission(
      granted = permissionGateway.isGranted(),
      canAskAgain = permissionGateway.canAskAgain(),
      requestedBefore = preferences.requestedBefore,
    )

  private fun startLoad(forceNewLocation: Boolean) {
    if (!permissionGateway.isGranted()) return // never fetch without a live grant
    if (fetchJob?.isActive == true) return // dedupe (§2.3)

    val cached = repository.cachedSnapshot()
    _state.value = WeatherUiState.Loading(cached)
    fetchJob =
      viewModelScope.launch {
        val result = repository.refresh(forceNewLocation)
        // Fix contract §3: a revocation during the fetch must not be overwritten
        // by its late result. Cancellation normally prevents this; this guard also
        // covers a result that was already delivered when the permission went.
        if (!permissionGateway.isGranted()) {
          if (resolveStatus() == LocationPermissionStatus.BLOCKED) {
            enterBlocked()
          } else {
            _state.value = WeatherUiState.Denied
          }
          return@launch
        }
        _state.value =
          when (result) {
            is WeatherFetchResult.Success -> WeatherUiState.Fresh(result.snapshot)
            is WeatherFetchResult.Failure -> failureState(result)
          }
      }
  }

  private fun failureState(failure: WeatherFetchResult.Failure): WeatherUiState =
    when {
      failure.reason == WeatherErrorReason.PERMISSION_DENIED ->
        when (resolveStatus()) {
          LocationPermissionStatus.BLOCKED -> {
            enterBlocked()
            WeatherUiState.Blocked
          }
          else -> WeatherUiState.Denied
        }
      // A cached snapshot outranks a network/provider failure: keep the data, warn.
      failure.cached != null -> WeatherUiState.Stale(failure.cached, StaleReason.OFFLINE)
      else -> WeatherUiState.Error(failure.reason)
    }

  /**
   * Permanent denial (§6): the cached snapshot is location-derived data belonging
   * to a permission the user revoked, so it is purged with the state change.
   * An ordinary denial does **not** come here — it keeps "Try again" and the cache.
   */
  private fun enterBlocked() {
    discardSnapshot()
    _state.value = WeatherUiState.Blocked
  }

  /**
   * Deletes the snapshot through the repository, which dispatches the blocking
   * `remove()` off the main thread and serializes it against any in-flight save.
   *
   * `NonCancellable` on purpose (fix contract §6): this is a privacy deletion, and
   * a `viewModelScope` that is cleared in the same frame (collapse → leave the app)
   * must not drop it. The repository makes the same guarantee internally.
   */
  private fun discardSnapshot() {
    viewModelScope.launch(NonCancellable) { repository.discardSnapshot() }
  }

  override fun onCleared() {
    fetchJob?.cancel()
  }
}
