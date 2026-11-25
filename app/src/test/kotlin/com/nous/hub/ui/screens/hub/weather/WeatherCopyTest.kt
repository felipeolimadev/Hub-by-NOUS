package com.nous.hub.ui.screens.hub.weather

import com.nous.hub.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** §5.2 mappings and the two date formats, kept pure so no device is needed. */
class WeatherCopyTest {

  @Test
  fun `wmo codes map to the spec labels`() {
    assertEquals(R.string.weather_condition_clear, weatherConditionRes(0, isDay = true))
    assertEquals(R.string.weather_condition_mostly_sunny, weatherConditionRes(1, isDay = true))
    assertEquals(R.string.weather_condition_mostly_clear, weatherConditionRes(1, isDay = false))
    assertEquals(R.string.weather_condition_partly_cloudy, weatherConditionRes(2, isDay = true))
    assertEquals(R.string.weather_condition_cloudy, weatherConditionRes(3, isDay = true))
    assertEquals(R.string.weather_condition_fog, weatherConditionRes(45, isDay = true))
    assertEquals(R.string.weather_condition_fog, weatherConditionRes(48, isDay = false))
    assertEquals(R.string.weather_condition_light_drizzle, weatherConditionRes(51, isDay = true))
    assertEquals(R.string.weather_condition_drizzle, weatherConditionRes(53, isDay = true))
    assertEquals(R.string.weather_condition_heavy_drizzle, weatherConditionRes(55, isDay = true))
    assertEquals(R.string.weather_condition_freezing_drizzle, weatherConditionRes(57, isDay = true))
    assertEquals(R.string.weather_condition_light_rain, weatherConditionRes(61, isDay = true))
    assertEquals(R.string.weather_condition_rain, weatherConditionRes(63, isDay = true))
    assertEquals(R.string.weather_condition_heavy_rain, weatherConditionRes(65, isDay = true))
    assertEquals(R.string.weather_condition_freezing_rain, weatherConditionRes(66, isDay = true))
    assertEquals(R.string.weather_condition_light_snow, weatherConditionRes(71, isDay = true))
    assertEquals(R.string.weather_condition_snow, weatherConditionRes(73, isDay = true))
    assertEquals(R.string.weather_condition_heavy_snow, weatherConditionRes(75, isDay = true))
    assertEquals(R.string.weather_condition_snow_grains, weatherConditionRes(77, isDay = true))
    assertEquals(R.string.weather_condition_light_showers, weatherConditionRes(80, isDay = true))
    assertEquals(R.string.weather_condition_showers, weatherConditionRes(81, isDay = true))
    assertEquals(R.string.weather_condition_heavy_showers, weatherConditionRes(82, isDay = true))
    assertEquals(R.string.weather_condition_snow_showers, weatherConditionRes(85, isDay = true))
    assertEquals(R.string.weather_condition_thunderstorm, weatherConditionRes(95, isDay = true))
    assertEquals(R.string.weather_condition_thunderstorm_hail, weatherConditionRes(96, isDay = true))
    assertEquals(R.string.weather_condition_thunderstorm_hail, weatherConditionRes(99, isDay = true))
    assertEquals(R.string.weather_condition_unknown, weatherConditionRes(1234, isDay = true))
  }

  @Test
  fun `air quality labels follow the european bucket edges`() {
    assertEquals(R.string.weather_air_good, airQualityRes(0))
    assertEquals(R.string.weather_air_good, airQualityRes(20))
    assertEquals(R.string.weather_air_fair, airQualityRes(21))
    assertEquals(R.string.weather_air_fair, airQualityRes(40))
    assertEquals(R.string.weather_air_moderate, airQualityRes(41))
    assertEquals(R.string.weather_air_moderate, airQualityRes(60))
    assertEquals(R.string.weather_air_poor, airQualityRes(61))
    assertEquals(R.string.weather_air_poor, airQualityRes(80))
    assertEquals(R.string.weather_air_very_poor, airQualityRes(81))
    assertEquals(R.string.weather_air_very_poor, airQualityRes(100))
    assertEquals(R.string.weather_air_hazardous, airQualityRes(101))
  }

  @Test
  fun `no aqi means no air label so the slot falls back to freshness`() {
    assertNull(airQualityRes(null))
  }

  @Test
  fun `the card date is uppercase and locale-shaped`() {
    // 2024-01-01T12:00:00Z
    assertEquals("MON, JAN 1", formatWeatherDate(1_704_110_400_000L, "UTC", Locale.US))
  }

  @Test
  fun `the card date uses the location time zone`() {
    // 2024-01-01T02:00:00Z is still 2023-12-31 in São Paulo (UTC-3).
    assertEquals("SUN, DEC 31", formatWeatherDate(1_704_074_400_000L, "America/Sao_Paulo", Locale.US))
  }

  @Test
  fun `month day format for old snapshots`() {
    assertEquals("Jan 1", formatMonthDay(1_704_110_400_000L, "UTC", Locale.US))
  }

  @Test
  fun `stale and permission states carry a spoken state description`() {
    // §5.4.1 / designer minor: the merged container announces Loading / Offline /
    // Location off; buttons never announce a state. The strings must ship.
    val strings =
      listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml"))
        .first { it.exists() }
        .readText()

    listOf(
        "weather_state_loading",
        "weather_state_offline",
        "weather_state_outdated",
        "weather_state_location_off",
        "weather_state_blocked",
      )
      .forEach { key -> assertTrue("string/$key is missing", strings.contains("name=\"$key\"")) }
  }
}
