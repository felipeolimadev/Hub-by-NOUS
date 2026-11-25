package com.nous.hub.testing

import com.nous.hub.data.persistence.KeyValueStore
import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.weather.TemperatureUnit
import com.nous.hub.data.weather.WeatherFetchResult
import com.nous.hub.data.weather.WeatherPreferences
import com.nous.hub.data.weather.WeatherRepository
import com.nous.hub.data.weather.WeatherSnapshot
import com.nous.hub.ui.screens.hub.weather.LocationPermissionGateway
import kotlinx.coroutines.CompletableDeferred

/**
 * A provider-shaped snapshot: unit-free and **coordinate/place-free**.
 * `cityLabel` is gone from the model (UI spec rev 2 §0.2.1) — nothing here can
 * reintroduce a location-derived string.
 */
fun weatherSnapshot(observedAtEpochMillis: Long, tempC: Int = 18): WeatherSnapshot =
  WeatherSnapshot(
    observedAtEpochMillis = observedAtEpochMillis,
    tempC = tempC,
    conditionCode = 1,
    highC = 21,
    lowC = 14,
    isDay = true,
    aqi = 24,
    locationTimeZone = "America/Sao_Paulo",
  )

/** Scriptable weather repository: records calls, optionally suspends on [gate]. */
class FakeWeatherRepository(
  override val preferences: WeatherPreferences,
  var result: WeatherFetchResult,
  var cached: WeatherSnapshot? = null,
  var locationEnabled: Boolean = true,
) : WeatherRepository {

  val refreshCalls = mutableListOf<Boolean>()
  var gate: CompletableDeferred<Unit>? = null

  /** Successful snapshots written, mirroring the production save path. */
  var persistedWrites = 0

  var discardGate: CompletableDeferred<Unit>? = null
  var discardCalls = 0
  var discardCompleted = 0

  override fun cachedSnapshot(): WeatherSnapshot? = cached

  override fun isLocationEnabled(): Boolean = locationEnabled

  override suspend fun refresh(forceNewLocation: Boolean): WeatherFetchResult {
    refreshCalls += forceNewLocation
    gate?.await()
    if (result is WeatherFetchResult.Success) {
      val snapshot = (result as WeatherFetchResult.Success).snapshot
      cached = snapshot
      if (preferences.saveSnapshot(snapshot)) persistedWrites++
    }
    return result
  }

  override suspend fun discardSnapshot() {
    discardCalls++
    discardGate?.await()
    cached = null
    preferences.clearSnapshot()
    discardCompleted++
  }
}

/** Mutable permission facts, standing in for the Activity-backed gateway. */
class FakePermissionGateway(
  var granted: Boolean = false,
  var canAskAgain: Boolean = true,
) : LocationPermissionGateway {
  override fun isGranted(): Boolean = granted

  override fun canAskAgain(): Boolean = canAskAgain
}

/**
 * Convenience: weather preferences over two in-memory stores (preferences and
 * snapshot), matching the production split. Celsius is persisted first, which is
 * exactly what a clean-install default is.
 */
fun weatherPreferences(
  preferencesStore: KeyValueStore = MapKeyValueStore(),
  snapshotStore: KeyValueStore = MapKeyValueStore(),
): WeatherPreferences =
  WeatherPreferences(preferencesStore, snapshotStore)
    .also { it.setUnits(TemperatureUnit.CELSIUS) }
