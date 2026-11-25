package com.nous.hub.ui.screens.hub.weather

import androidx.annotation.StringRes
import com.nous.hub.R
import com.nous.hub.data.weather.WeatherRules
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Copy mapping for the weather slice — WMO codes → §5.2 labels, AQI buckets →
 * §5.2 labels, and the two date formats.
 *
 * Resource ids are returned (not strings) so the label lookups stay testable and
 * every word lives in `strings.xml`.
 */
@StringRes
fun weatherConditionRes(code: Int, isDay: Boolean): Int =
  when (code) {
    0 -> R.string.weather_condition_clear
    1 -> if (isDay) R.string.weather_condition_mostly_sunny else R.string.weather_condition_mostly_clear
    2 -> R.string.weather_condition_partly_cloudy
    3 -> R.string.weather_condition_cloudy
    45, 48 -> R.string.weather_condition_fog
    51 -> R.string.weather_condition_light_drizzle
    53 -> R.string.weather_condition_drizzle
    55 -> R.string.weather_condition_heavy_drizzle
    56, 57 -> R.string.weather_condition_freezing_drizzle
    61 -> R.string.weather_condition_light_rain
    63 -> R.string.weather_condition_rain
    65 -> R.string.weather_condition_heavy_rain
    66, 67 -> R.string.weather_condition_freezing_rain
    71 -> R.string.weather_condition_light_snow
    73 -> R.string.weather_condition_snow
    75 -> R.string.weather_condition_heavy_snow
    77 -> R.string.weather_condition_snow_grains
    80 -> R.string.weather_condition_light_showers
    81 -> R.string.weather_condition_showers
    82 -> R.string.weather_condition_heavy_showers
    85, 86 -> R.string.weather_condition_snow_showers
    95 -> R.string.weather_condition_thunderstorm
    96, 99 -> R.string.weather_condition_thunderstorm_hail
    else -> R.string.weather_condition_unknown
  }

/** Air-quality label, or null when the provider did not send a usable reading (§E-4). */
@StringRes
fun airQualityRes(aqi: Int?): Int? =
  when (WeatherRules.AirQuality.from(aqi)) {
    WeatherRules.AirQuality.GOOD -> R.string.weather_air_good
    WeatherRules.AirQuality.FAIR -> R.string.weather_air_fair
    WeatherRules.AirQuality.MODERATE -> R.string.weather_air_moderate
    WeatherRules.AirQuality.POOR -> R.string.weather_air_poor
    WeatherRules.AirQuality.VERY_POOR -> R.string.weather_air_very_poor
    WeatherRules.AirQuality.HAZARDOUS -> R.string.weather_air_hazardous
    null -> null
  }

/** `EEE, MMM d` in the forecast location's zone, uppercase (`TUE, OCT 24`). */
fun formatWeatherDate(
  epochMillis: Long,
  timeZoneId: String,
  locale: Locale = Locale.getDefault(),
): String =
  SimpleDateFormat("EEE, MMM d", locale)
    .apply { timeZone = zoneOrDefault(timeZoneId) }
    .format(Date(epochMillis))
    .uppercase(locale)

/** `MMM d` for the "older than a day" relative label. */
fun formatMonthDay(
  epochMillis: Long,
  timeZoneId: String,
  locale: Locale = Locale.getDefault(),
): String =
  SimpleDateFormat("MMM d", locale)
    .apply { timeZone = zoneOrDefault(timeZoneId) }
    .format(Date(epochMillis))

/**
 * An unknown zone id falls back to the device zone. `TimeZone.getTimeZone`
 * silently returns GMT for garbage, which would print the wrong day for a
 * location zone the platform doesn't know — so validity is checked first (§10
 * "timezone of location ≠ device").
 */
private fun zoneOrDefault(timeZoneId: String): TimeZone {
  if (timeZoneId.isBlank()) return TimeZone.getDefault()
  val known = runCatching { timeZoneId in TimeZone.getAvailableIDs() }.getOrDefault(false)
  return if (known) TimeZone.getTimeZone(timeZoneId) else TimeZone.getDefault()
}
