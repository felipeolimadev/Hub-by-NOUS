package com.nous.hub.ui.screens.hub.weather

import androidx.lifecycle.viewModelScope
import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.weather.StaleReason
import com.nous.hub.data.weather.TemperatureUnit
import com.nous.hub.data.weather.WeatherErrorReason
import com.nous.hub.data.weather.WeatherFetchResult
import com.nous.hub.data.weather.WeatherPreferences
import com.nous.hub.testing.FakePermissionGateway
import com.nous.hub.testing.FakeWeatherRepository
import com.nous.hub.testing.MainDispatcherRule
import com.nous.hub.testing.weatherPreferences
import com.nous.hub.testing.weatherSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The §2.2 state machine, transition by transition.
 *
 * NOTE (AGENTS.md §6): every test cancels `viewModelScope` before returning, and
 * nothing here runs an infinite ticker — freshness is re-evaluated by
 * `revalidate()` from a composition-scoped timer in the UI.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WeatherViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val now = 1_700_000_000_000L
  private val fresh = weatherSnapshot(observedAtEpochMillis = now - 60_000L)
  private val stale = weatherSnapshot(observedAtEpochMillis = now - 20 * 60_000L)

  private fun repository(
    preferences: com.nous.hub.data.weather.WeatherPreferences = weatherPreferences(),
    result: WeatherFetchResult = WeatherFetchResult.Success(fresh),
    cached: com.nous.hub.data.weather.WeatherSnapshot? = null,
  ) = FakeWeatherRepository(preferences, result, cached)

  private fun viewModel(
    gateway: FakePermissionGateway,
    repository: FakeWeatherRepository,
  ) = WeatherViewModel(repository, gateway, clock = { now })

  // --- Cold start -----------------------------------------------------------------

  @Test
  fun `cold start without a grant shows the rationale state`() = runTest {
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = false), repository())

    assertEquals(WeatherUiState.NotRequested, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `cold start with a fresh cache renders it without a network call`() = runTest {
    val repo = repository(cached = fresh)
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    assertTrue(repo.refreshCalls.isEmpty())
    vm.viewModelScope.cancel()
  }

  @Test
  fun `cold start with a stale cache keeps the values on screen while loading`() = runTest {
    val repo = repository(cached = stale)
    val gate = CompletableDeferred<Unit>()
    repo.gate = gate
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Loading(stale), vm.state.value)
    assertEquals(listOf(false), repo.refreshCalls)

    gate.complete(Unit)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a previously dismissed prompt restores as the collapsed row`() = runTest {
    val preferences = weatherPreferences().apply { setPromptDismissed(true) }
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = true), repository(preferences))

    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a dismissed prompt with a live grant still restores collapsed and never fetches`() = runTest {
    // P-3 (fix contract §1): the persisted "not now" outranks a granted permission.
    // Force-stop + relaunch is modelled by constructing the ViewModel fresh over
    // the same stores, exactly what process recreation does.
    val preferences = weatherPreferences().apply { setPromptDismissed(true) }
    val repo = repository(preferences, cached = fresh)
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    assertEquals(WeatherUiState.Collapsed, vm.uiState.value.state) // seed of the first frame
    assertTrue("a dismissed prompt must not be overridden by a grant", repo.refreshCalls.isEmpty())
    assertTrue(preferences.promptDismissed)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `the first ui state is initialised from the persisted cache, not NotRequested`() = runTest {
    // Fix contract §5: `uiState.value` is what the first composition paints, before
    // any collection starts. It must already be the restored card.
    val repo = repository(cached = fresh)
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Fresh(fresh), vm.uiState.value.state)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `the first ui state keeps a stale cache visible while it refreshes`() = runTest {
    val gate = CompletableDeferred<Unit>()
    val repo = repository(cached = stale)
    repo.gate = gate
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Loading(stale), vm.uiState.value.state)
    gate.complete(Unit)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a denial that can be asked again restores as denied`() = runTest {
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = true), repository(preferences))

    assertEquals(WeatherUiState.Denied, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a permanent denial restores as blocked`() = runTest {
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = false), repository(preferences))

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    vm.viewModelScope.cancel()
  }

  // --- Permission flow -------------------------------------------------------------

  @Test
  fun `the CTA is the only path that raises the dialog`() = runTest {
    val preferences = weatherPreferences()
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = false), repository(preferences))
    val events = mutableListOf<Unit>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      vm.permissionRequests.toList(events)
    }

    vm.requestLocation()

    assertEquals(WeatherUiState.Locating, vm.state.value)
    assertTrue(preferences.requestedBefore)
    assertEquals(1, events.size)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `denying once shows denied`() = runTest {
    val gateway = FakePermissionGateway(granted = false, canAskAgain = false)
    val vm = viewModel(gateway, repository())
    vm.requestLocation()

    gateway.canAskAgain = true
    vm.onPermissionResult(granted = false)

    assertEquals(WeatherUiState.Denied, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `denying permanently shows blocked`() = runTest {
    val gateway = FakePermissionGateway(granted = false, canAskAgain = false)
    val vm = viewModel(gateway, repository())
    vm.requestLocation()

    vm.onPermissionResult(granted = false)

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `granting the permission loads the forecast with a new fix`() = runTest {
    val gateway = FakePermissionGateway(granted = false, canAskAgain = true)
    val repo = repository()
    val vm = viewModel(gateway, repo)
    vm.requestLocation()

    gateway.granted = true
    vm.onPermissionResult(granted = true)

    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    assertEquals(listOf(true), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `blocked never re-requests the dialog`() = runTest {
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = false), repository(preferences))
    val events = mutableListOf<Unit>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      vm.permissionRequests.toList(events)
    }

    vm.requestLocation()

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    assertTrue(events.isEmpty())
    vm.viewModelScope.cancel()
  }

  // --- Failure paths ---------------------------------------------------------------

  @Test
  fun `a failed refresh with a cache keeps the data as stale offline`() = runTest {
    val repo = repository(cached = stale, result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, stale))
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Stale(stale, StaleReason.OFFLINE), vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a failed refresh without a cache is a network error`() = runTest {
    val repo = repository(result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, null))
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Error(WeatherErrorReason.NETWORK), vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a location timeout without a cache is a location timeout error`() = runTest {
    val repo = repository(result = WeatherFetchResult.Failure(WeatherErrorReason.LOCATION_TIMEOUT, null))
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertEquals(WeatherUiState.Error(WeatherErrorReason.LOCATION_TIMEOUT), vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a permission lost mid-flight falls back to denied`() = runTest {
    val gateway = FakePermissionGateway(granted = true, canAskAgain = true)
    val repo = repository(cached = fresh)
    val vm = viewModel(gateway, repo)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    val gate = CompletableDeferred<Unit>()
    repo.gate = gate
    repo.result = WeatherFetchResult.Failure(WeatherErrorReason.PERMISSION_DENIED, null)
    vm.refresh() // starts while the grant is still in place

    gateway.granted = false
    gate.complete(Unit)

    assertEquals(WeatherUiState.Denied, vm.state.value)
    vm.viewModelScope.cancel()
  }

  // --- Actions ---------------------------------------------------------------------

  @Test
  fun `not now collapses the card and persists the dismissal`() = runTest {
    val preferences = weatherPreferences()
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = false), repository(preferences))

    vm.collapse()

    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    assertTrue(preferences.promptDismissed)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `turn on clears the dismissal before asking again`() = runTest {
    val preferences = weatherPreferences().apply { setPromptDismissed(true) }
    val gateway = FakePermissionGateway(granted = false, canAskAgain = true)
    val vm = viewModel(gateway, repository(preferences))
    assertEquals(WeatherUiState.Collapsed, vm.state.value)

    vm.requestLocation()

    assertFalse(preferences.promptDismissed)
    assertEquals(WeatherUiState.Locating, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `refresh does nothing without a grant`() = runTest {
    val repo = repository()
    val vm = viewModel(FakePermissionGateway(granted = false, canAskAgain = false), repo)

    vm.refresh()

    assertTrue(repo.refreshCalls.isEmpty())
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a dismissed card is not a refresh target`() = runTest {
    // Hub pull-to-refresh is screen-wide, so it used to fetch for a user whose card
    // says "Weather is off": a location request, two provider calls and a cache
    // rewrite behind a `Collapsed` row that never changed.
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache).apply { setPromptDismissed(true) }
    val repo = repository(preferences, cached = fresh)
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)
    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    assertTrue(repo.refreshCalls.isEmpty())

    vm.refresh()

    assertTrue("a dismissed card must not fetch", repo.refreshCalls.isEmpty())
    assertEquals("no snapshot may be rewritten while dismissed", 0, repo.persistedWrites)
    assertEquals(0, repo.discardCalls)
    assertNull("the purge is not undone", cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertTrue(preferences.promptDismissed)
    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `refresh still fetches whenever the card is not dismissed`() = runTest {
    val repo = repository(cached = fresh)
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    vm.refresh()

    assertEquals(listOf(false), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `retry after a location timeout asks for a new fix`() = runTest {
    val repo = repository(result = WeatherFetchResult.Failure(WeatherErrorReason.LOCATION_TIMEOUT, null))
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)
    assertEquals(WeatherUiState.Error(WeatherErrorReason.LOCATION_TIMEOUT), vm.state.value)

    vm.retry()

    assertEquals(listOf(false, true), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `retry after a network error reuses the session fix`() = runTest {
    val repo =
      repository(
        result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, null),
      )
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    vm.retry()

    assertEquals(listOf(false, false), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `retry after a forecast timeout reuses the session fix`() = runTest {
    // §2.2 / QA-21: a slow forecast must not spin location again.
    val repo =
      repository(
        result = WeatherFetchResult.Failure(WeatherErrorReason.FETCH_TIMEOUT, null),
      )
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)
    assertEquals(WeatherUiState.Error(WeatherErrorReason.FETCH_TIMEOUT), vm.state.value)

    vm.retry()

    assertEquals(listOf(false, false), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  // --- Lifecycle -------------------------------------------------------------------

  @Test
  fun `resume refreshes an expired snapshot when auto refresh is on`() = runTest {
    var clock = now
    val repo = repository(cached = fresh)
    val vm = WeatherViewModel(repo, FakePermissionGateway(granted = true, canAskAgain = false), clock = { clock })
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    // The snapshot ages past the TTL while the card is on screen.
    clock = now + 20 * 60_000L
    vm.revalidate()
    assertEquals(WeatherUiState.Stale(fresh, StaleReason.AGE), vm.state.value)

    vm.onResume()

    assertEquals(listOf(false), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `resume does not refresh when auto refresh is off`() = runTest {
    var clock = now
    val preferences = weatherPreferences().apply { setAutoRefreshOnOpen(false) }
    val repo = repository(preferences = preferences, cached = fresh)
    val vm = WeatherViewModel(repo, FakePermissionGateway(granted = true, canAskAgain = false), clock = { clock })
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    clock = now + 20 * 60_000L
    vm.revalidate()
    vm.onResume()

    assertTrue(repo.refreshCalls.isEmpty())
    vm.viewModelScope.cancel()
  }

  @Test
  fun `resume recovers once the permission is granted in system settings`() = runTest {
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val gateway = FakePermissionGateway(granted = false, canAskAgain = false)
    val repo = repository(preferences)
    val vm = viewModel(gateway, repo)
    assertEquals(WeatherUiState.Blocked, vm.state.value)

    gateway.granted = true
    vm.onResume()

    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    assertEquals(listOf(true), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `resume after a revocation stops claiming live data`() = runTest {
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val gateway = FakePermissionGateway(granted = true, canAskAgain = false)
    val vm = viewModel(gateway, repository(preferences, cached = fresh))
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    gateway.granted = false
    vm.onResume()

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a revocation during a fetch cancels it and leaves neither fresh nor a snapshot`() = runTest {
    // Fix contract §3: the late result of a fetch that started with a grant must
    // not publish `Fresh` or persist a location-derived snapshot after revocation.
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache).apply { markLocationRequested() }
    val gate = CompletableDeferred<Unit>()
    val repo = repository(preferences, cached = fresh)
    repo.gate = gate
    val gateway = FakePermissionGateway(granted = true, canAskAgain = false)
    val vm = viewModel(gateway, repo)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    vm.refresh() // in flight, blocked on the gate, permission still granted
    assertEquals(listOf(false), repo.refreshCalls)

    gateway.granted = false // revoked while the fetch is running
    vm.onResume()
    assertEquals(WeatherUiState.Blocked, vm.state.value)

    gate.complete(Unit) // the network would have answered now
    assertEquals(WeatherUiState.Blocked, vm.state.value)
    assertEquals("a cancelled fetch must not persist", 0, repo.persistedWrites)
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a late successful fetch cannot publish fresh after revocation`() = runTest {
    // Fix contract §3 guard: a result computed while the permission was live but
    // delivered after the revocation must not reach the card. The repository here
    // revokes mid-call and returns success without suspending, so the fetch job is
    // not cancelled — only the ViewModel's permission guard can reject it.
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache).apply { markLocationRequested() }
    val gateway = FakePermissionGateway(granted = true, canAskAgain = false)
    val base = repository(preferences)
    val revokingRepo =
      object : com.nous.hub.data.weather.WeatherRepository by base {
        override suspend fun refresh(forceNewLocation: Boolean): WeatherFetchResult {
          gateway.granted = false
          return WeatherFetchResult.Success(fresh)
        }
      }
    val vm = WeatherViewModel(revokingRepo, gateway, clock = { now })

    vm.refresh()

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a revocation while in error moves to blocked and retry stays inert`() = runTest {
    // Fix contract §4: an error state is not exempt from a revocation. Leaving it
    // there makes "Try again" an unexplained no-op.
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val repo =
      repository(preferences, result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, null))
    val gateway = FakePermissionGateway(granted = true, canAskAgain = false)
    val vm = viewModel(gateway, repo)
    assertEquals(WeatherUiState.Error(WeatherErrorReason.NETWORK), vm.state.value)

    gateway.granted = false
    vm.onResume()

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    vm.retry() // no grant: must not fetch, and must not leave the state unexplained
    assertEquals(listOf(false), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a collapse purge still lands after the view model is cleared`() = runTest {
    // Fix contract §6: the deletion is a privacy action, so clearing the scope in
    // the same frame (collapse → leave) must not drop it.
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache)
    preferences.saveSnapshot(stale)
    val repo = repository(preferences, cached = stale)
    val gate = CompletableDeferred<Unit>()
    repo.discardGate = gate
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    vm.collapse()
    assertEquals(1, repo.discardCalls) // started and suspended inside the purge
    vm.viewModelScope.cancel()
    gate.complete(Unit)

    assertEquals("a privacy purge must not be lost to cancellation", 1, repo.discardCompleted)
    assertTrue(preferences.promptDismissed)
    assertNull(preferences.loadSnapshot())
  }

  @Test
  fun `revalidate crosses the fifteen minute boundary in both directions`() = runTest {
    var clock = now
    val vm = WeatherViewModel(repository(cached = fresh), FakePermissionGateway(granted = true), clock = { clock })
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    clock = fresh.observedAtEpochMillis + 15 * 60_000L
    vm.revalidate()
    assertEquals(WeatherUiState.Stale(fresh, StaleReason.AGE), vm.state.value)

    // A clock correction back inside the window restores Fresh without a fetch.
    clock = fresh.observedAtEpochMillis + 60_000L
    vm.revalidate()
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    vm.viewModelScope.cancel()
  }

  @Test
  fun `an offline snapshot never drifts back to fresh while connectivity stays away`() = runTest {
    // Regression: `revalidate()` used to promote any Stale whose snapshot was still
    // inside the 15-minute window. For `Stale(Offline)` — a refresh that failed with
    // a young cache — that flipped the card back to `Fresh` without a fetch, and it
    // kept claiming live data for as long as the cache age allowed.
    val repo =
      repository(cached = fresh, result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, fresh))
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    repo.result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, fresh)
    vm.refresh()
    assertEquals(WeatherUiState.Stale(fresh, StaleReason.OFFLINE), vm.state.value)

    vm.revalidate()
    assertEquals(
      "offline must stay offline: the snapshot's age says nothing about connectivity",
      WeatherUiState.Stale(fresh, StaleReason.OFFLINE),
      vm.state.value,
    )
    vm.viewModelScope.cancel()
  }

  // --- Retention & P-3 coherence (fix contract §6, §7) -----------------------------

  @Test
  fun `not now from an error state collapses and purges the cached snapshot`() = runTest {
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache)
    preferences.saveSnapshot(stale)
    val repo = repository(preferences, result = WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, null))
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)
    assertEquals(WeatherUiState.Error(WeatherErrorReason.NETWORK), vm.state.value)

    vm.collapse()

    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    assertTrue(preferences.promptDismissed) // P-3
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY)) // §6 retention
    vm.viewModelScope.cancel()
  }

  @Test
  fun `resume never clears the persisted dismissal while collapsed`() = runTest {
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache)
    val gateway = FakePermissionGateway(granted = true, canAskAgain = false)
    val repo = repository(preferences, cached = fresh)
    val vm = viewModel(gateway, repo)
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    vm.collapse() // "Not now" from a live card
    assertEquals(WeatherUiState.Collapsed, vm.state.value)

    vm.onResume() // Kotlin review M1: resume used to clear the dismissal here

    assertEquals(WeatherUiState.Collapsed, vm.state.value)
    assertTrue(preferences.promptDismissed)
    assertTrue("resume must not fetch while collapsed", repo.refreshCalls.isEmpty())
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a permanent revocation purges the snapshot and shows blocked`() = runTest {
    val cache = MapKeyValueStore()
    // `requestedBefore` is what separates "blocked" from "never asked".
    val preferences = weatherPreferences(snapshotStore = cache).apply { markLocationRequested() }
    preferences.saveSnapshot(fresh)
    val gateway = FakePermissionGateway(granted = true, canAskAgain = false)
    val vm = viewModel(gateway, repository(preferences, cached = fresh))
    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)

    gateway.granted = false
    vm.onResume()

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    vm.viewModelScope.cancel()
  }

  @Test
  fun `an ordinary denial keeps the cache and the re-request flow`() = runTest {
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache).apply { markLocationRequested() }
    preferences.saveSnapshot(fresh)
    val gateway = FakePermissionGateway(granted = true, canAskAgain = true)
    val vm = viewModel(gateway, repository(preferences, cached = fresh))

    gateway.granted = false // revoked, but Android can still ask again
    vm.onResume()

    assertEquals(WeatherUiState.Denied, vm.state.value)
    assertNotNull(
      "an ordinary denial must not purge retryable cache",
      cache.getString(WeatherPreferences.SNAPSHOT_KEY),
    )
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a permanent denial from the dialog purges the snapshot`() = runTest {
    val cache = MapKeyValueStore()
    val preferences = weatherPreferences(snapshotStore = cache)
    preferences.saveSnapshot(fresh)
    val gateway = FakePermissionGateway(granted = false, canAskAgain = false)
    val vm = viewModel(gateway, repository(preferences))
    vm.requestLocation()

    vm.onPermissionResult(granted = false)

    assertEquals(WeatherUiState.Blocked, vm.state.value)
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a swapped permission gateway owner is honoured on the next resume`() = runTest {
    // Rotation/fold: the gateway object survives, the Activity it answers for does
    // not. The ViewModel must consult the *current* owner, never a cached fact.
    var delegate: LocationPermissionGateway = FakePermissionGateway(granted = false, canAskAgain = true)
    val swappable =
      object : LocationPermissionGateway {
        override fun isGranted(): Boolean = delegate.isGranted()

        override fun canAskAgain(): Boolean = delegate.canAskAgain()
      }
    val preferences = weatherPreferences().apply { markLocationRequested() }
    val repo = repository(preferences)
    val vm = WeatherViewModel(repo, swappable, clock = { now })
    assertEquals(WeatherUiState.Denied, vm.state.value)

    delegate = FakePermissionGateway(granted = true, canAskAgain = false)
    vm.onResume()

    assertEquals(WeatherUiState.Fresh(fresh), vm.state.value)
    assertEquals(listOf(true), repo.refreshCalls)
    vm.viewModelScope.cancel()
  }

  // --- Preferences -----------------------------------------------------------------

  @Test
  fun `changing units re-renders without refetching`() = runTest {
    val repo = repository(cached = fresh)
    val vm = viewModel(FakePermissionGateway(granted = true, canAskAgain = false), repo)

    assertTrue(vm.setUnits(TemperatureUnit.FAHRENHEIT))

    assertEquals(TemperatureUnit.FAHRENHEIT, repo.preferences.units)
    assertTrue(repo.refreshCalls.isEmpty())
    vm.viewModelScope.cancel()
  }

  @Test
  fun `a failed preference write is reported so the control can revert`() = runTest {
    val store = MapKeyValueStore()
    val preferences = weatherPreferences(preferencesStore = store)
    val vm = viewModel(FakePermissionGateway(granted = true), repository(preferences))

    store.failWrites = true
    assertFalse(vm.setUnits(TemperatureUnit.FAHRENHEIT))
    assertFalse(vm.setAutoRefreshOnOpen(false))
    assertEquals(TemperatureUnit.CELSIUS, preferences.units)
    assertTrue(preferences.autoRefreshOnOpen)
    vm.viewModelScope.cancel()
  }
}
