package com.nous.hub.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure rules from the spec's §11 test list: unit conversion, relative-time
 * thresholds, the 15-minute TTL boundary and the AQI buckets.
 */
class WeatherRulesTest {

  // --- Units ---------------------------------------------------------------------

  @Test
  fun `18 celsius renders 64 fahrenheit`() {
    assertEquals(64, WeatherRules.toDisplayTemperature(18, TemperatureUnit.FAHRENHEIT))
  }

  @Test
  fun `celsius is passed through unchanged`() {
    assertEquals(18, WeatherRules.toDisplayTemperature(18, TemperatureUnit.CELSIUS))
  }

  @Test
  fun `negative celsius converts without truncation drift`() {
    assertEquals(23, WeatherRules.toDisplayTemperature(-5, TemperatureUnit.FAHRENHEIT))
  }

  // --- Freshness -----------------------------------------------------------------

  @Test
  fun `a snapshot is fresh right up to but not including 15 minutes`() {
    val observed = 1_000_000L
    assertTrue(WeatherRules.isFresh(observed, observed))
    assertTrue(WeatherRules.isFresh(observed, observed + 14 * 60_000L + 59_999L))
    assertFalse(WeatherRules.isFresh(observed, observed + WeatherRules.FRESH_TTL_MILLIS))
    assertFalse(WeatherRules.isFresh(observed, observed + 60 * 60_000L))
  }

  @Test
  fun `a snapshot stamped in the future counts as fresh`() {
    val now = 1_000_000L
    assertTrue(WeatherRules.isFresh(observedAtEpochMillis = now + 5 * 60_000L, nowEpochMillis = now))
  }

  // --- Relative age --------------------------------------------------------------

  @Test
  fun `relative age thresholds match the spec`() {
    val observed = 10_000_000L
    assertEquals(WeatherRules.RelativeAge.JustNow, WeatherRules.relativeAge(observed, observed + 59_000L))
    assertEquals(WeatherRules.RelativeAge.JustNow, WeatherRules.relativeAge(observed, observed + 60_000L - 1))
    assertEquals(WeatherRules.RelativeAge.Minutes(1), WeatherRules.relativeAge(observed, observed + 60_000L))
    assertEquals(WeatherRules.RelativeAge.Minutes(59), WeatherRules.relativeAge(observed, observed + 59 * 60_000L))
    assertEquals(WeatherRules.RelativeAge.Hours(1), WeatherRules.relativeAge(observed, observed + 60 * 60_000L))
    assertEquals(WeatherRules.RelativeAge.Hours(23), WeatherRules.relativeAge(observed, observed + 23 * 3_600_000L))
    assertEquals(
      WeatherRules.RelativeAge.OlderThanADay(observed),
      WeatherRules.relativeAge(observed, observed + 24 * 3_600_000L),
    )
  }

  @Test
  fun `a future stamp clamps to just now`() {
    assertEquals(
      WeatherRules.RelativeAge.JustNow,
      WeatherRules.relativeAge(observedAtEpochMillis = 5_000L, nowEpochMillis = 1_000L),
    )
  }

  // --- AQI buckets ---------------------------------------------------------------

  @Test
  fun `european aqi bucket boundaries`() {
    assertEquals(WeatherRules.AirQuality.GOOD, WeatherRules.AirQuality.from(0))
    assertEquals(WeatherRules.AirQuality.GOOD, WeatherRules.AirQuality.from(20))
    assertEquals(WeatherRules.AirQuality.FAIR, WeatherRules.AirQuality.from(21))
    assertEquals(WeatherRules.AirQuality.FAIR, WeatherRules.AirQuality.from(40))
    assertEquals(WeatherRules.AirQuality.MODERATE, WeatherRules.AirQuality.from(41))
    assertEquals(WeatherRules.AirQuality.MODERATE, WeatherRules.AirQuality.from(60))
    assertEquals(WeatherRules.AirQuality.POOR, WeatherRules.AirQuality.from(61))
    assertEquals(WeatherRules.AirQuality.POOR, WeatherRules.AirQuality.from(80))
    assertEquals(WeatherRules.AirQuality.VERY_POOR, WeatherRules.AirQuality.from(81))
    assertEquals(WeatherRules.AirQuality.VERY_POOR, WeatherRules.AirQuality.from(100))
    assertEquals(WeatherRules.AirQuality.HAZARDOUS, WeatherRules.AirQuality.from(101))
  }

  @Test
  fun `missing or negative aqi has no label`() {
    assertNull(WeatherRules.AirQuality.from(null))
    assertNull(WeatherRules.AirQuality.from(-1))
  }

  // --- Permission mapping ---------------------------------------------------------

  @Test
  fun `a snapshot expires only after a full day`() {
    val observed = 1_700_000_000_000L
    val day = 24L * 60L * 60L * 1000L

    assertFalse(WeatherRules.isExpired(observed, observed + day - 1))
    assertFalse("exactly 24h is still inside the window", WeatherRules.isExpired(observed, observed + day))
    assertTrue(WeatherRules.isExpired(observed, observed + day + 1))
    // A clock moved backwards must not delete the snapshot: the UI clamps it.
    assertFalse(WeatherRules.isExpired(observed, observed - 60_000L))
  }

  @Test
  fun `permission facts map to the four card statuses`() {
    assertEquals(
      LocationPermissionStatus.GRANTED,
      resolveLocationPermission(granted = true, canAskAgain = false, requestedBefore = false),
    )
    assertEquals(
      LocationPermissionStatus.NOT_REQUESTED,
      resolveLocationPermission(granted = false, canAskAgain = false, requestedBefore = false),
    )
    assertEquals(
      LocationPermissionStatus.DENIED,
      resolveLocationPermission(granted = false, canAskAgain = true, requestedBefore = true),
    )
    assertEquals(
      LocationPermissionStatus.BLOCKED,
      resolveLocationPermission(granted = false, canAskAgain = false, requestedBefore = true),
    )
  }
}
