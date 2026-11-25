package com.nous.hub.data.weather

import com.nous.hub.data.persistence.KeyValueStore
import com.nous.hub.data.persistence.MapKeyValueStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext

/**
 * Repository contract: the §2.2.1 acquisition order (fresh fix → 6s last-known
 * fallback → 10s budget), session reuse for forecast retries, cache retention,
 * the timeout split, and coordinate-free persistence.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WeatherRepositoryTest {

  private val now = 1_700_000_000_000L

  /** Monotonic clock for the naming gate; [currentStamp] is 1ms before it. */
  private val nowNanos = 2_000_000_000L
  private val currentStamp = nowNanos - 1_000_000L

  private fun currentFix(
    latitude: Double = -25.4284,
    longitude: Double = -49.2733,
  ): GeoFix =
    GeoFix(
      latitude = latitude,
      longitude = longitude,
      elapsedRealtimeNanos = currentStamp,
      source = FixSource.CURRENT_REQUEST,
    )

  private class FakeService(
    var response: ProviderWeather =
      ProviderWeather(
        tempC = 18,
        conditionCode = 1,
        highC = 21,
        lowC = 14,
        isDay = true,
        aqi = 24,
        timeZone = "America/Sao_Paulo",
      ),
    var failure: WeatherErrorReason? = null,
    /** Non-zero to make the forecast settle after the lookup can have answered. */
    var delayMillis: Long = 0,
  ) : WeatherService {
    var calls = 0
    var lastLatitude: Double? = null

    override suspend fun fetch(latitude: Double, longitude: Double): ProviderWeather {
      calls++
      lastLatitude = latitude
      if (delayMillis > 0) delay(delayMillis)
      failure?.let { throw WeatherServiceException(it) }
      return response
    }
  }

  /**
   * @param freshDelayMillis how long the platform takes to produce a fresh fix.
   * @param hang models "the platform never answers" without a virtual-time
   *   overflow (the real `getCurrentLocation` callback that never fires).
   */
  private class FakeLocation(
    var enabled: Boolean = true,
    var freshDelayMillis: Long = 0,
    var hang: Boolean = false,
    var freshFailure: Exception? = null,
    var freshFix: GeoFix = GeoFix(latitude = -25.4284, longitude = -49.2733),
    var lastKnown: TimedGeoFix? = null,
  ) : LocationSource {
    var freshCalls = 0
    var lastKnownCalls = 0

    override fun isLocationEnabled(): Boolean = enabled

    override suspend fun currentFix(): GeoFix {
      freshCalls++
      if (hang) awaitCancellation()
      if (freshDelayMillis > 0) delay(freshDelayMillis)
      freshFailure?.let { throw it }
      return freshFix
    }

    override suspend fun lastKnownFix(): TimedGeoFix? {
      lastKnownCalls++
      return lastKnown
    }
  }

  /**
   * Reverse-geocoder double: counts calls, can delay, hang or fail.
   *
   * It returns a label without any sanitising, so repository tests can assert the
   * *gating* and the *binding*; sanitising itself is covered by `PlaceLabelTest`.
   */
  private class FakePlaceLookup(
    var label: String? = "São Paulo",
    var delayMillis: Long = 0,
    var hang: Boolean = false,
    var failure: Exception? = null,
  ) : PlaceLookup {
    var calls = 0
    var lastLatitude: Double? = null

    override suspend fun lookup(latitude: Double, longitude: Double): String? {
      calls++
      lastLatitude = latitude
      if (hang) awaitCancellation()
      if (delayMillis > 0) delay(delayMillis)
      failure?.let { throw it }
      return label
    }
  }

  private fun repository(
    service: FakeService = FakeService(),
    location: FakeLocation = FakeLocation(),
    settings: MapKeyValueStore = MapKeyValueStore(),
    cache: MapKeyValueStore = MapKeyValueStore(),
    placeLookup: PlaceLookup = FakePlaceLookup(),
  ) = DefaultWeatherRepository(
    service = service,
    locationSource = location,
    preferences = WeatherPreferences(settings, cache),
    placeLookup = placeLookup,
    now = { now },
    elapsedRealtimeNanos = { nowNanos },
    // Dispatch inline: the write still goes through the production `withContext`
    // seam, but virtual time stays deterministic in these tests.
    snapshotIoDispatcher = Dispatchers.Unconfined,
  )

  // --- Happy path -----------------------------------------------------------------

  @Test
  fun `a successful refresh builds the snapshot and persists it`() = runTest {
    val cache = MapKeyValueStore()
    val repository = repository(cache = cache)

    val result = repository.refresh(forceNewLocation = true)

    val success = result as WeatherFetchResult.Success
    val snapshot = success.snapshot
    assertEquals(18, snapshot.tempC)
    assertEquals(21, snapshot.highC)
    assertEquals(14, snapshot.lowC)
    assertEquals(1, snapshot.conditionCode)
    assertEquals(24, snapshot.aqi)
    assertEquals("America/Sao_Paulo", snapshot.locationTimeZone)
    assertEquals(now, snapshot.observedAtEpochMillis)
    // The unnamed default: a fix without provenance never produces a label.
    assertNull(snapshot.placeLabel)
    assertTrue(success.persisted)
    assertEquals(snapshot, repository.cachedSnapshot())
    assertEquals(snapshot, WeatherPreferences(MapKeyValueStore(), cache).loadSnapshot())
  }

  @Test
  fun `a failed snapshot write is reported without failing the fetch`() = runTest {
    val cache = MapKeyValueStore().apply { failWrites = true }
    val repository = repository(cache = cache)

    val result = repository.refresh(forceNewLocation = true)

    val success = result as WeatherFetchResult.Success
    assertEquals(false, success.persisted)
    assertNull(repository.cachedSnapshot())
  }

  // --- Retention (fix contract §6) --------------------------------------------------

  @Test
  fun `a snapshot older than a day is purged instead of returned`() {
    val cache = MapKeyValueStore()
    val old =
      WeatherSnapshot(
        observedAtEpochMillis = now - WeatherRules.SNAPSHOT_MAX_AGE_MILLIS - 1,
        tempC = 10,
        conditionCode = 3,
        highC = 12,
        lowC = 8,
        isDay = false,
      )
    WeatherPreferences(MapKeyValueStore(), cache).saveSnapshot(old)

    val repository = repository(cache = cache)

    assertNull(repository.cachedSnapshot())
    // Deleting it is the point: day-old data must not resurrect on any later read.
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  @Test
  fun `a snapshot inside the day is still cache`() {
    val cache = MapKeyValueStore()
    val recent =
      WeatherSnapshot(
        observedAtEpochMillis = now - WeatherRules.SNAPSHOT_MAX_AGE_MILLIS,
        tempC = 10,
        conditionCode = 3,
        highC = 12,
        lowC = 8,
        isDay = false,
      )
    WeatherPreferences(MapKeyValueStore(), cache).saveSnapshot(recent)

    assertEquals(recent, repository(cache = cache).cachedSnapshot())
  }

  @Test
  fun `the snapshot write is dispatched off the calling thread`() = runTest {
    // `refresh()` runs in `viewModelScope` (Main); the blocking `commit()` must
    // not. The seam is observed here instead of trusting the default dispatcher.
    val recorder = RecordingDispatcher(StandardTestDispatcher(testScheduler))
    val cache = MapKeyValueStore()
    val repository =
      DefaultWeatherRepository(
        service = FakeService(),
        locationSource = FakeLocation(),
        preferences = WeatherPreferences(MapKeyValueStore(), cache),
        placeLookup = FakePlaceLookup(),
        now = { now },
        elapsedRealtimeNanos = { nowNanos },
        snapshotIoDispatcher = recorder,
      )

    val result = repository.refresh(forceNewLocation = true)

    val success = result as WeatherFetchResult.Success
    assertTrue(success.persisted)
    assertTrue("snapshot write never left the caller's dispatcher", recorder.dispatches >= 1)
    assertEquals(success.snapshot, WeatherPreferences(MapKeyValueStore(), cache).loadSnapshot())
  }

  // --- Session fix reuse ----------------------------------------------------------

  @Test
  fun `a forecast retry reuses the session fix instead of asking for a new one`() = runTest {
    val location = FakeLocation()
    val repository = repository(location = location)

    repository.refresh(forceNewLocation = true)
    repository.refresh(forceNewLocation = false)

    assertEquals(1, location.freshCalls)
  }

  @Test
  fun `forcing a new location asks the platform again`() = runTest {
    val location = FakeLocation()
    val repository = repository(location = location)

    repository.refresh(forceNewLocation = true)
    repository.refresh(forceNewLocation = true)

    assertEquals(2, location.freshCalls)
  }

  // --- Place label: fix-source gate, binding and budget (§4.1, §4.4, QA-90/101) -----

  @Test
  fun `a current active fix names the place and binds the label to its snapshot`() = runTest {
    val lookup = FakePlaceLookup(label = "São Paulo")
    val repository = repository(location = FakeLocation(freshFix = currentFix()), placeLookup = lookup)

    val success = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Success

    assertEquals(1, lookup.calls)
    assertEquals("São Paulo", success.snapshot.placeLabel)
    // The persisted copy carries the same label — it is a field of the snapshot.
    assertEquals("São Paulo", repository.cachedSnapshot()?.placeLabel)
  }

  @Test
  fun `a provenance-less fix renders the fallback and issues no lookup`() = runTest {
    // QA-105: the default `FakeLocation` fix reports no source and no timestamp.
    val lookup = FakePlaceLookup()
    val repository = repository(placeLookup = lookup)

    val success = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Success

    assertEquals(0, lookup.calls)
    assertNull(success.snapshot.placeLabel)
  }

  @Test
  fun `a last-known fallback never names a place`() = runTest {
    // QA-105: the fix that serves the forecast came from the platform's cache, so
    // the forecast still renders while the eyebrow stays `YOUR AREA`.
    val lookup = FakePlaceLookup()
    val lastKnown = TimedGeoFix(GeoFix(10.0, 20.0), timeMillis = now - 60_000L)
    val service = FakeService()
    val repository =
      repository(
        service = service,
        location = FakeLocation(hang = true, lastKnown = lastKnown),
        placeLookup = lookup,
      )
    var result: WeatherFetchResult? = null

    launch { result = repository.refresh(forceNewLocation = true) }
    advanceTimeBy(10_500)
    runCurrent()

    val success = result as WeatherFetchResult.Success
    assertEquals(10.0, service.lastLatitude!!, 0.0001)
    assertEquals(0, lookup.calls)
    assertNull(success.snapshot.placeLabel)
  }

  @Test
  fun `an active fix older than the refresh budget is refused for naming only`() = runTest {
    // QA-106: the platform answered the single shot from its own cache.
    val lookup = FakePlaceLookup()
    val stale =
      GeoFix(
        latitude = 10.0,
        longitude = 20.0,
        elapsedRealtimeNanos = nowNanos - NAMING_FIX_MAX_AGE_NANOS - 1_000_000L,
        source = FixSource.CURRENT_REQUEST,
      )
    val repository = repository(location = FakeLocation(freshFix = stale), placeLookup = lookup)

    val success = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Success

    assertEquals(0, lookup.calls)
    assertNull(success.snapshot.placeLabel)
    assertEquals(18, success.snapshot.tempC) // the forecast is unaffected
  }

  @Test
  fun `a forecast retry with the same fix issues no second lookup`() = runTest {
    // QA-101: the reused label is keyed to that fix and held in memory only.
    val lookup = FakePlaceLookup(label = "Pinheiros")
    val repository = repository(location = FakeLocation(freshFix = currentFix()), placeLookup = lookup)

    val first = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Success
    val retry = repository.refresh(forceNewLocation = false) as WeatherFetchResult.Success

    assertEquals(1, lookup.calls)
    assertEquals("Pinheiros", first.snapshot.placeLabel)
    assertEquals("Pinheiros", retry.snapshot.placeLabel)
  }

  @Test
  fun `a new distinct fix issues exactly one more lookup`() = runTest {
    val lookup = FakePlaceLookup()
    val location = FakeLocation(freshFix = currentFix())
    val repository = repository(location = location, placeLookup = lookup)

    repository.refresh(forceNewLocation = true)
    // Two identical fixes are the same fix, so the platform must return a new one.
    location.freshFix = currentFix(latitude = -25.0, longitude = -49.0)
    repository.refresh(forceNewLocation = true)

    assertEquals(2, lookup.calls)
  }

  @Test
  fun `a slow lookup is abandoned at its cap without delaying the card`() = runTest {
    val lookup = FakePlaceLookup(hang = true)
    val repository = repository(location = FakeLocation(freshFix = currentFix()), placeLookup = lookup)
    var result: WeatherFetchResult? = null

    launch { result = repository.refresh(forceNewLocation = true) }
    advanceTimeBy(LOOKUP_TIMEOUT_MILLIS.toLong() + 1)
    runCurrent()

    val success = result as WeatherFetchResult.Success
    assertNull("a slow name is not awaited past its cap", success.snapshot.placeLabel)
    assertEquals(18, success.snapshot.tempC)
  }

  @Test
  fun `a failed lookup is a missing name, never a card failure`() = runTest {
    val lookup = FakePlaceLookup(failure = java.io.IOException("boom"))
    val repository = repository(location = FakeLocation(freshFix = currentFix()), placeLookup = lookup)

    val success = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Success

    assertEquals(1, lookup.calls)
    assertNull(success.snapshot.placeLabel)
  }

  @Test
  fun `a cached snapshot never triggers a lookup and keeps its own label`() = runTest {
    // QA-107: a cached snapshot has no fix by definition, so it cannot name one.
    val cache = MapKeyValueStore()
    val cached =
      WeatherSnapshot(
        observedAtEpochMillis = now - 60_000L,
        tempC = 10,
        conditionCode = 3,
        highC = 12,
        lowC = 8,
        isDay = false,
        placeLabel = "Pinheiros",
      )
    WeatherPreferences(MapKeyValueStore(), cache).saveSnapshot(cached)
    val lookup = FakePlaceLookup()
    val repository = repository(cache = cache, placeLookup = lookup)

    val read = repository.cachedSnapshot()

    assertEquals("Pinheiros", read?.placeLabel)
    assertEquals(0, lookup.calls)
  }

  // --- Replay prevention (SEC-001 F-1) ---------------------------------------------

  @Test
  fun `a forecast failure never re-sends the fix on the retry`() = runTest {
    // The defect: the fix was marked as "named" only *after* the answer arrived, so
    // a PROVIDER failure cancelled the lookup, left no record, and the retry sent the
    // same coordinates to the vendor a second time. The reservation now exists as
    // soon as the request does.
    val lookup = FakePlaceLookup(label = "Pinheiros", delayMillis = 10_000)
    val service = FakeService(failure = WeatherErrorReason.PROVIDER, delayMillis = 100)
    val location = FakeLocation(freshFix = currentFix())
    val repository = repository(service = service, location = location, placeLookup = lookup)

    // The forecast's 100 ms is enough for the lookup to start and be in flight.
    val failed = repository.refresh(forceNewLocation = true)
    assertTrue(failed is WeatherFetchResult.Failure)
    assertEquals("the lookup was emitted once", 1, lookup.calls)

    service.failure = null
    service.delayMillis = 0
    val retry = repository.refresh(forceNewLocation = false) as WeatherFetchResult.Success

    assertEquals("the retry reuses the session fix", 1, location.freshCalls)
    assertEquals("a reused fix must never replay the lookup", 1, lookup.calls)
    assertNull("no answer was obtained, so there is no name", retry.snapshot.placeLabel)
    assertNull(repository.cachedSnapshot()?.placeLabel)
  }

  @Test
  fun `an answer that arrived before the forecast failed is reused, not re-requested`() = runTest {
    // §4.1 rule 5: one lookup per distinct fix, whichever way the forecast went.
    val lookup = FakePlaceLookup(label = "Pinheiros", delayMillis = 1_000)
    val service = FakeService(failure = WeatherErrorReason.PROVIDER, delayMillis = 3_000)
    val location = FakeLocation(freshFix = currentFix())
    val repository = repository(service = service, location = location, placeLookup = lookup)
    var failed: WeatherFetchResult? = null

    launch { failed = repository.refresh(forceNewLocation = true) }
    advanceTimeBy(3_500)
    runCurrent()

    assertTrue(failed is WeatherFetchResult.Failure)
    assertEquals(1, lookup.calls)

    service.failure = null
    val retry = repository.refresh(forceNewLocation = false) as WeatherFetchResult.Success

    assertEquals(1, lookup.calls)
    assertEquals("Pinheiros", retry.snapshot.placeLabel)
  }

  @Test
  fun `a cancelled refresh does not release the fix for a second lookup`() = runTest {
    // Cancellation is the other half of F-1: the forecast coroutine can die with the
    // screen, and a later retry with the same session fix must still not re-send the
    // coordinates. The reservation exists before the request, so it survives this.
    val lookup = FakePlaceLookup(label = "Pinheiros", delayMillis = 10_000)
    val service = FakeService(delayMillis = 5_000)
    val location = FakeLocation(freshFix = currentFix())
    val repository = repository(service = service, location = location, placeLookup = lookup)

    val job = launch { repository.refresh(forceNewLocation = true) }
    advanceTimeBy(500)
    runCurrent()
    assertEquals("the lookup was emitted once", 1, lookup.calls)

    job.cancel()
    runCurrent()

    service.delayMillis = 0
    val retry = repository.refresh(forceNewLocation = false) as WeatherFetchResult.Success

    assertEquals("the retry reuses the session fix", 1, location.freshCalls)
    assertEquals("a cancelled refresh must not unlock a second lookup", 1, lookup.calls)
    assertNull(retry.snapshot.placeLabel)
  }

  // --- Purge invalidates the session state (SEC-001 F-6) ---------------------------

  @Test
  fun `a purge drops the session fix so the next refresh cannot reuse it`() = runTest {
    val lookup = FakePlaceLookup()
    val location = FakeLocation(freshFix = currentFix())
    val repository = repository(location = location, placeLookup = lookup)

    repository.refresh(forceNewLocation = true)
    assertEquals(1, lookup.calls)

    repository.discardSnapshot()

    // A non-forced refresh after a purge must acquire a new fix: the purged
    // coordinates are exactly what the user asked to forget.
    location.freshFix = currentFix(latitude = -25.0, longitude = -49.0)
    val result = repository.refresh(forceNewLocation = false) as WeatherFetchResult.Success

    assertEquals(2, location.freshCalls)
    assertEquals(2, lookup.calls) // a new distinct fix gets its one lookup
    assertEquals(18, result.snapshot.tempC)
  }

  // --- Location failure semantics --------------------------------------------------

  @Test
  fun `location services off fails before any network call`() = runTest {
    val service = FakeService()
    val repository = repository(service = service, location = FakeLocation(enabled = false))

    val result = repository.refresh(forceNewLocation = true)

    assertEquals(WeatherErrorReason.LOCATION_SERVICES_OFF, (result as WeatherFetchResult.Failure).reason)
    assertEquals(0, service.calls)
  }

  @Test
  fun `a revoked permission maps to permission denied`() = runTest {
    val repository =
      repository(location = FakeLocation(freshFailure = SecurityException("revoked")))

    val result = repository.refresh(forceNewLocation = true)

    assertEquals(WeatherErrorReason.PERMISSION_DENIED, (result as WeatherFetchResult.Failure).reason)
  }

  @Test
  fun `a platform without a fix and no last-known fix is a location timeout`() = runTest {
    val repository = repository(location = FakeLocation(freshFailure = NoLocationFixException()))

    val result = repository.refresh(forceNewLocation = true)

    assertEquals(WeatherErrorReason.LOCATION_TIMEOUT, (result as WeatherFetchResult.Failure).reason)
  }

  @Test
  fun `nothing arriving within ten seconds is a location timeout`() = runTest {
    val repository = repository(location = FakeLocation(hang = true))
    var result: WeatherFetchResult? = null

    launch { result = repository.refresh(forceNewLocation = true) }
    advanceUntilIdle()

    assertEquals(WeatherErrorReason.LOCATION_TIMEOUT, (result as WeatherFetchResult.Failure).reason)
  }

  // --- §2.2.1 last-known fallback ---------------------------------------------------

  @Test
  fun `a fresh fix inside six seconds never reads the last-known fix`() = runTest {
    val location = FakeLocation(freshDelayMillis = 1_000)
    val repository = repository(location = location)

    val result = repository.refresh(forceNewLocation = true)

    assertTrue(result is WeatherFetchResult.Success)
    assertEquals(0, location.lastKnownCalls)
  }

  @Test
  fun `a usable last-known fix keeps the card out of the error state within the budget`() = runTest {
    // QA-23: with no fresh fix, a recent platform last-known fix is enough. The
    // fresh request keeps its full 10s window (§2.2.1 item 3), and the fallback
    // is applied without a second emission.
    val lastKnown = TimedGeoFix(GeoFix(10.0, 20.0), timeMillis = now - 60_000L)
    val service = FakeService()
    val repository =
      repository(
        service = service,
        location = FakeLocation(hang = true, lastKnown = lastKnown),
      )
    var result: WeatherFetchResult? = null

    launch { result = repository.refresh(forceNewLocation = true) }
    advanceTimeBy(10_500)
    runCurrent()

    val success = result as WeatherFetchResult.Success
    assertEquals(10.0, service.lastLatitude!!, 0.0001)
    assertEquals(now, success.snapshot.observedAtEpochMillis)
  }

  @Test
  fun `a last-known fix older than twenty four hours is rejected`() = runTest {
    // QA-24: stale last-known must not become a "fresh" reading.
    val lastKnown = TimedGeoFix(GeoFix(10.0, 20.0), timeMillis = now - 25 * 60 * 60 * 1000L)
    val repository =
      repository(location = FakeLocation(hang = true, lastKnown = lastKnown))
    var result: WeatherFetchResult? = null

    launch { result = repository.refresh(forceNewLocation = true) }
    advanceUntilIdle()

    assertEquals(WeatherErrorReason.LOCATION_TIMEOUT, (result as WeatherFetchResult.Failure).reason)
  }

  @Test
  fun `a fresh fix that arrives after the fallback still wins`() = runTest {
    // §2.2.1 item 3: do not emit twice, and prefer the fresh fix.
    val lastKnown = TimedGeoFix(GeoFix(10.0, 20.0), timeMillis = now - 60_000L)
    val service = FakeService()
    val repository =
      repository(
        service = service,
        location =
          FakeLocation(
            freshDelayMillis = 7_000,
            freshFix = GeoFix(11.0, 21.0),
            lastKnown = lastKnown,
          ),
      )
    var result: WeatherFetchResult? = null

    launch { result = repository.refresh(forceNewLocation = true) }
    advanceTimeBy(7_500)
    runCurrent()

    assertTrue(result is WeatherFetchResult.Success)
    assertEquals(1, service.calls)
    assertEquals(11.0, service.lastLatitude!!, 0.0001)
  }

  // --- Forecast failure semantics ---------------------------------------------------

  @Test
  fun `a provider timeout maps to fetch timeout and never to location timeout`() = runTest {
    // QA-22 / E-10: this is the exact defect revision 1 shipped.
    val repository =
      repository(service = FakeService(failure = WeatherErrorReason.FETCH_TIMEOUT))

    val result = repository.refresh(forceNewLocation = true)
    val reason = (result as WeatherFetchResult.Failure).reason

    assertEquals(WeatherErrorReason.FETCH_TIMEOUT, reason)
    assertNotEquals(WeatherErrorReason.LOCATION_TIMEOUT, reason)
  }

  @Test
  fun `provider failure keeps the cached snapshot`() = runTest {
    val cache = MapKeyValueStore()
    val cached =
      WeatherSnapshot(
        // Recent enough to be cache: a day-old blob is purged by retention now.
        observedAtEpochMillis = now - 60_000L,
        tempC = 10,
        conditionCode = 3,
        highC = 12,
        lowC = 8,
        isDay = false,
      )
    WeatherPreferences(MapKeyValueStore(), cache).saveSnapshot(cached)
    val repository = repository(service = FakeService(failure = WeatherErrorReason.PROVIDER), cache = cache)

    val result = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Failure

    assertEquals(WeatherErrorReason.PROVIDER, result.reason)
    assertEquals(cached, result.cached)
    // The old snapshot is still what a cold start would render.
    assertEquals(cached, repository.cachedSnapshot())
  }

  @Test
  fun `network failure with no cache reports null cache`() = runTest {
    val repository = repository(service = FakeService(failure = WeatherErrorReason.NETWORK))

    val result = repository.refresh(forceNewLocation = true) as WeatherFetchResult.Failure

    assertEquals(WeatherErrorReason.NETWORK, result.reason)
    assertNull(result.cached)
  }

  @Test
  fun `unexpected service exceptions are classified as network`() = runTest {
    val service =
      object : WeatherService {
        override suspend fun fetch(latitude: Double, longitude: Double): ProviderWeather =
          throw IllegalStateException("boom")
      }
    val repository =
      DefaultWeatherRepository(
        service = service,
        locationSource = FakeLocation(),
        preferences = WeatherPreferences(MapKeyValueStore(), MapKeyValueStore()),
        placeLookup = FakePlaceLookup(),
        now = { now },
        elapsedRealtimeNanos = { nowNanos },
      )

    val result = repository.refresh(forceNewLocation = true)

    assertEquals(WeatherErrorReason.NETWORK, (result as WeatherFetchResult.Failure).reason)
  }

  @Test
  fun `cancellation propagates instead of being captured as an error`() = runTest {
    val repository = repository(location = FakeLocation(hang = true))
    var cancelled = false

    val job =
      launch {
        try {
          repository.refresh(forceNewLocation = true)
        } catch (_: CancellationException) {
          cancelled = true
        }
      }
    advanceTimeBy(1_000)
    runCurrent()
    job.cancel()
    advanceUntilIdle()

    assertTrue(cancelled)
  }

  // --- Read-repair dispatching (fix contract §7) -------------------------------------

  @Test
  fun `an expired cache is purged on the io seam, never inline on the caller`() = runTest {
    val io = RecordingDispatcher(StandardTestDispatcher(testScheduler))
    val cache = MapKeyValueStore()
    val preferences = WeatherPreferences(MapKeyValueStore(), cache)
    preferences.saveSnapshot(snapshotAt(now - WeatherRules.SNAPSHOT_MAX_AGE_MILLIS - 1))
    val repository = repositoryWith(preferences, io)

    assertNull(repository.cachedSnapshot())
    // The read is synchronous (docs §3); the delete it implies is not.
    assertNotNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))

    advanceUntilIdle()

    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertTrue("expired-cache purge never left the caller's dispatcher", io.dispatches >= 1)
  }

  @Test
  fun `a corrupt cache is dropped on the io seam, never inline on the caller`() = runTest {
    val io = RecordingDispatcher(StandardTestDispatcher(testScheduler))
    val cache = MapKeyValueStore()
    cache.putString(WeatherPreferences.SNAPSHOT_KEY, "{not json")
    val preferences = WeatherPreferences(MapKeyValueStore(), cache)
    val repository = repositoryWith(preferences, io)

    assertNull(repository.cachedSnapshot())
    assertNotNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))

    advanceUntilIdle()

    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertTrue(io.dispatches >= 1)
  }

  @Test
  fun `a legacy city field is canonicalised on the io seam, never inline on the caller`() = runTest {
    val io = RecordingDispatcher(StandardTestDispatcher(testScheduler))
    val cache = MapKeyValueStore()
    val legacy =
      """{"observedAtEpochMillis":${now - 60_000L},"tempC":5,"conditionCode":0,"highC":6,""" +
        """"lowC":4,"isDay":true,"cityLabel":"Curitiba","locationTimeZone":"UTC"}"""
    cache.putString(WeatherPreferences.SNAPSHOT_KEY, legacy)
    val preferences = WeatherPreferences(MapKeyValueStore(), cache)
    val repository = repositoryWith(preferences, io)

    assertNotNull(repository.cachedSnapshot())
    assertTrue("no inline canonicalisation", cache.getString(WeatherPreferences.SNAPSHOT_KEY)!!.contains("cityLabel"))

    advanceUntilIdle()

    val rewritten = cache.getString(WeatherPreferences.SNAPSHOT_KEY)!!
    assertFalse(rewritten.contains("cityLabel"))
    assertFalse(rewritten.contains("Curitiba"))
    assertTrue(rewritten.contains("tempC"))
    assertTrue(io.dispatches >= 1)
  }

  // --- Purge/write serialization (fix contract §6) -----------------------------------

  @Test(timeout = 20_000)
  fun `a purge racing an in-flight save is serialized after it and wins`() = runBlocking {
    val cache = GatedStore(blockWrites = true)
    val preferences = WeatherPreferences(MapKeyValueStore(), cache)
    val repository =
      DefaultWeatherRepository(
        service = FakeService(),
        locationSource = FakeLocation(),
        preferences = preferences,
        placeLookup = FakePlaceLookup(),
        now = { now },
        elapsedRealtimeNanos = { nowNanos },
        snapshotIoDispatcher = Dispatchers.IO,
      )

    val save = launch(Dispatchers.IO) { repository.refresh(forceNewLocation = true) }
    withTimeout(5_000) { cache.writeStarted.await() } // the save is inside the lock

    val purge = launch(Dispatchers.IO) { repository.discardSnapshot() }
    cache.releaseWrite()

    save.join()
    purge.join()

    // Whichever order the two jobs reach the lock in, the delete is last.
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  @Test(timeout = 20_000)
  fun `a purge is not lost when its caller is cancelled mid-delete`() = runBlocking {
    val cache = GatedStore(blockRemoves = true)
    val preferences = WeatherPreferences(MapKeyValueStore(), cache)
    assertTrue(preferences.saveSnapshot(snapshotAt(now - 60_000L)))
    val repository =
      DefaultWeatherRepository(
        service = FakeService(),
        locationSource = FakeLocation(),
        preferences = preferences,
        placeLookup = FakePlaceLookup(),
        now = { now },
        elapsedRealtimeNanos = { nowNanos },
        snapshotIoDispatcher = Dispatchers.IO,
      )

    val job = launch(Dispatchers.IO) { repository.discardSnapshot() }
    withTimeout(5_000) { cache.removeStarted.await() }
    job.cancel()
    cache.releaseRemove()
    job.join()

    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  private fun repositoryWith(
    preferences: WeatherPreferences,
    io: CoroutineDispatcher,
  ) = DefaultWeatherRepository(
    service = FakeService(),
    locationSource = FakeLocation(),
    preferences = preferences,
    placeLookup = FakePlaceLookup(),
    now = { now },
    elapsedRealtimeNanos = { nowNanos },
    snapshotIoDispatcher = io,
  )

  private fun snapshotAt(observedAt: Long): WeatherSnapshot =
    WeatherSnapshot(
      observedAtEpochMillis = observedAt,
      tempC = 18,
      conditionCode = 1,
      highC = 21,
      lowC = 14,
      isDay = true,
      aqi = 24,
      locationTimeZone = "America/Sao_Paulo",
    )

  /**
   * Snapshot store whose write/remove can be held open, so a race can be staged
   * deterministically: `writeStarted` fires while the writer is inside the
   * repository's critical section.
   */
  private class GatedStore(
    private val blockWrites: Boolean = false,
    private val blockRemoves: Boolean = false,
  ) : KeyValueStore {
    private val delegate = MapKeyValueStore()
    private val writeGate = CompletableDeferred<Unit>()
    private val removeGate = CompletableDeferred<Unit>()

    val writeStarted = CompletableDeferred<Unit>()
    val removeStarted = CompletableDeferred<Unit>()

    fun releaseWrite() = writeGate.complete(Unit)

    fun releaseRemove() = removeGate.complete(Unit)

    override fun getString(key: String): String? = delegate.getString(key)

    override fun putString(key: String, value: String?): Boolean {
      writeStarted.complete(Unit)
      if (blockWrites) runBlocking { writeGate.await() }
      return delegate.putString(key, value)
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = delegate.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean): Boolean = delegate.putBoolean(key, value)

    override fun getStringSet(key: String): Set<String>? = delegate.getStringSet(key)

    override fun putStringSet(key: String, value: Set<String>): Boolean = delegate.putStringSet(key, value)

    override fun remove(key: String): Boolean {
      removeStarted.complete(Unit)
      if (blockRemoves) runBlocking { removeGate.await() }
      return delegate.remove(key)
    }
  }

  /** Counts dispatches, then delegates — proves the write hop actually happens. */
  private class RecordingDispatcher(
    private val delegate: CoroutineDispatcher,
  ) : CoroutineDispatcher() {
    var dispatches = 0

    override fun dispatch(context: CoroutineContext, block: Runnable) {
      dispatches++
      delegate.dispatch(context, block)
    }
  }
}
