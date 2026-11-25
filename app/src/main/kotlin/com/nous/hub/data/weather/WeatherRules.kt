package com.nous.hub.data.weather

import kotlin.math.roundToInt

/**
 * Pure weather rules — freshness, unit conversion, relative age and AQI buckets.
 *
 * All of it is Android-free on purpose: the spec's §11 test list (TTL boundary,
 * `18°C → 64°F`, 59s/60s/59min/1h/23h/24h, AQI buckets) is verified in plain
 * JVM unit tests.
 */
object WeatherRules {

  /** A snapshot stays `Fresh` for 15 minutes (§2.2 TTL). */
  const val FRESH_TTL_MILLIS: Long = 15L * 60L * 1000L

  /**
   * Retention (§6 of the fix contract): a snapshot older than a day is not cache,
   * it is litter. It is purged at cold start instead of being rendered as a
   * "N h ago" card or restored from a backup that somehow carried it.
   */
  const val SNAPSHOT_MAX_AGE_MILLIS: Long = 24L * 60L * 60L * 1000L

  /**
   * Freshness at the TTL boundary. A snapshot stamped in the future (clock shift)
   * counts as fresh — the UI clamps its label to "just now".
   */
  fun isFresh(observedAtEpochMillis: Long, nowEpochMillis: Long, ttlMillis: Long = FRESH_TTL_MILLIS): Boolean =
    nowEpochMillis - observedAtEpochMillis < ttlMillis

  /** Past its retention window; a future stamp is never expired. */
  fun isExpired(
    observedAtEpochMillis: Long,
    nowEpochMillis: Long,
    maxAgeMillis: Long = SNAPSHOT_MAX_AGE_MILLIS,
  ): Boolean = nowEpochMillis - observedAtEpochMillis > maxAgeMillis

  /** °C → whole °F, no decimals (§3.1: 18 °C → 64 °F). */
  fun toDisplayTemperature(celsius: Int, units: TemperatureUnit): Int =
    when (units) {
      TemperatureUnit.CELSIUS -> celsius
      TemperatureUnit.FAHRENHEIT -> ((celsius * 9.0 / 5.0) + 32.0).roundToInt()
    }

  /** Relative age tokens for the footer label (§2.2). */
  sealed interface RelativeAge {
    data object JustNow : RelativeAge

    data class Minutes(val minutes: Int) : RelativeAge

    data class Hours(val hours: Int) : RelativeAge

    /** Older than 24h — the caller formats this instant as `MMM d`. */
    data class OlderThanADay(val observedAtEpochMillis: Long) : RelativeAge
  }

  /**
   * Elapsed time since [observedAtEpochMillis], bucketed per §2.2:
   * `< 1 min` → just now · `< 1 h` → N min · `< 24 h` → N h · else → a date.
   * Negative elapsed (future stamp) clamps to "just now".
   */
  fun relativeAge(observedAtEpochMillis: Long, nowEpochMillis: Long): RelativeAge {
    val elapsed = nowEpochMillis - observedAtEpochMillis
    if (elapsed < 60_000L) return RelativeAge.JustNow
    val minutes = elapsed / 60_000L
    if (minutes < 60L) return RelativeAge.Minutes(minutes.toInt())
    val hours = elapsed / 3_600_000L
    if (hours < 24L) return RelativeAge.Hours(hours.toInt())
    return RelativeAge.OlderThanADay(observedAtEpochMillis)
  }

  /** European AQI buckets (§5.2). Anything the provider sends below 0 is ignored. */
  enum class AirQuality {
    GOOD,
    FAIR,
    MODERATE,
    POOR,
    VERY_POOR,
    HAZARDOUS;

    companion object {
      /** null when the value cannot describe air quality at all. */
      fun from(aqi: Int?): AirQuality? =
        when {
          aqi == null || aqi < 0 -> null
          aqi <= 20 -> GOOD
          aqi <= 40 -> FAIR
          aqi <= 60 -> MODERATE
          aqi <= 80 -> POOR
          aqi <= 100 -> VERY_POOR
          else -> HAZARDOUS
        }
    }
  }
}
