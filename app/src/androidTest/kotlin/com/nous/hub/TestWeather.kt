package com.nous.hub

import com.nous.hub.data.persistence.MapKeyValueStore
import com.nous.hub.data.weather.TemperatureUnit
import com.nous.hub.data.weather.WeatherFetchResult
import com.nous.hub.data.weather.WeatherPreferences
import com.nous.hub.data.weather.WeatherRepository
import com.nous.hub.data.weather.WeatherSnapshot
import com.nous.hub.ui.screens.hub.weather.LocationPermissionGateway
import com.nous.hub.ui.screens.hub.weather.WeatherViewModel

/**
 * Instrumented-test doubles.
 *
 * The shell test needs a weather state machine that never touches the platform:
 * the real graph would ask Android for location (and the device may already hold
 * a grant), which makes a UI smoke test non-deterministic. Everything here is the
 * production `WeatherViewModel` + production stores, only the two edges (location
 * and provider) are faked.
 */
object TestWeather {

  val snapshot =
    WeatherSnapshot(
      observedAtEpochMillis = 1_700_000_000_000L,
      tempC = 18,
      conditionCode = 1,
      highC = 21,
      lowC = 14,
      isDay = true,
      aqi = 24,
      locationTimeZone = "UTC",
    )

  class FakeRepository(
    override val preferences: WeatherPreferences,
    var result: WeatherFetchResult = WeatherFetchResult.Success(snapshot),
  ) : WeatherRepository {
    override fun cachedSnapshot(): WeatherSnapshot? =
      (result as? WeatherFetchResult.Success)?.snapshot

    override fun isLocationEnabled(): Boolean = true

    override suspend fun refresh(forceNewLocation: Boolean): WeatherFetchResult = result

    override suspend fun discardSnapshot() {
      // The fake's cache is `result` itself; nothing is persisted to clear.
    }
  }

  /**
   * `canAskAgain = false` with `granted = false` and `requestedBefore = false` is
   * the "never asked" state ? `NotRequested`. A true value there would model
   * "asked and denied", which is a different card state.
   */
  class FakeGateway(
    var granted: Boolean = false,
    var canAskAgain: Boolean = false,
  ) : LocationPermissionGateway {
    override fun isGranted(): Boolean = granted

    override fun canAskAgain(): Boolean = canAskAgain
  }

  fun preferences(): WeatherPreferences =
    WeatherPreferences(MapKeyValueStore(), MapKeyValueStore())
      .also { it.setUnits(TemperatureUnit.CELSIUS) }

  fun viewModel(
    gateway: FakeGateway = FakeGateway(),
    repository: FakeRepository = FakeRepository(preferences()),
  ): WeatherViewModel = WeatherViewModel(repository, gateway, clock = { 1_700_000_000_000L })
}
