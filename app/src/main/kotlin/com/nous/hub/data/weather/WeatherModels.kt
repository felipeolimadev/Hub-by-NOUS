package com.nous.hub.data.weather

import kotlinx.serialization.Serializable

/**
 * Provider-agnostic weather presentation model (UI spec rev 2 §2.1).
 *
 * Deliberately **unit-free**: `tempC`/`highC`/`lowC` are always Celsius and the
 * °C/°F toggle is a pure presentation conversion, so switching units never
 * refetches. It carries **no coordinates**: they live in a session field only and
 * are never persisted (persistence contract §4.1).
 *
 * [placeLabel] is the one location-derived string that is kept, and it is kept
 * **only here** — inside `nous_weather_cache.xml`, which is excluded from cloud
 * backup and device transfer, and purged with the snapshot
 * (`weather-place-label-rev5.md` §6). It is the provider's sanitised string,
 * never a coordinate, a raw response body or a `lookupSource`.
 */
@Serializable
data class WeatherSnapshot(
  /** When this snapshot was received (cache freshness anchor). */
  val observedAtEpochMillis: Long,
  val tempC: Int,
  /** WMO weather interpretation code. */
  val conditionCode: Int,
  val highC: Int,
  val lowC: Int,
  val isDay: Boolean,
  /** European AQI when the provider returned one; null means "not available". */
  val aqi: Int? = null,
  /** IANA zone of the forecast location, used for the card's date. */
  val locationTimeZone: String = "UTC",
  /**
   * The sanitised place name that belongs to **this** snapshot, or null when none
   * was resolved. Additive and defaulted: a snapshot written by an older build
   * decodes with `null` and renders `YOUR AREA`.
   *
   * The label is never rendered with a snapshot it does not belong to, never
   * backfilled from cache, and never held as a "last good name"
   * (`weather-place-label-rev5.md` §4.4, §6).
   */
  val placeLabel: String? = null,
)

/** °C / °F — a persisted presentation preference (§4.2, P-1). */
enum class TemperatureUnit { CELSIUS, FAHRENHEIT }

/** Why a rendered snapshot is no longer live (§2.1 `Stale`). */
enum class StaleReason { AGE, OFFLINE }

/**
 * Why a fetch could not produce data (§2.1 `Error`).
 *
 * `LOCATION_TIMEOUT` and `FETCH_TIMEOUT` are **different states on purpose**
 * (E-10, §3.6): copy that blames the user's position must never be shown for a
 * slow forecast. No socket/read timeout may map to [LOCATION_TIMEOUT].
 */
enum class WeatherErrorReason {
  NETWORK,
  LOCATION_TIMEOUT,
  FETCH_TIMEOUT,
  PROVIDER,
  LOCATION_SERVICES_OFF,
  PERMISSION_DENIED,
}

/** Outcome of one fetch attempt. `cached` is always "last known good", never partial. */
sealed interface WeatherFetchResult {
  /**
   * @param persisted whether the snapshot reached disk. A false value means the
   *   data is shown for this session but a cold start will not see it; the UI
   *   must not claim it was saved.
   */
  data class Success(val snapshot: WeatherSnapshot, val persisted: Boolean = true) : WeatherFetchResult

  data class Failure(val reason: WeatherErrorReason, val cached: WeatherSnapshot?) : WeatherFetchResult
}

/**
 * Where a [GeoFix] came from. The place lookup is allowed to name a place only
 * from an **active** request made for this refresh — never from the platform's
 * cached last-known fix (`weather-place-label-rev5.md` §4.1 rule 2, §4.4).
 *
 * Defaults to [UNKNOWN] so anything that does not say otherwise fails closed.
 */
enum class FixSource {
  /** Returned by an active single-shot request made for this refresh. */
  CURRENT_REQUEST,

  /** The platform's cached last-known fix, read as the 6s fallback. */
  LAST_KNOWN,

  /** Provenance was not reported. Never a naming source. */
  UNKNOWN,
}

/**
 * A single device fix. Session-scoped: never persisted, never logged.
 *
 * [elapsedRealtimeNanos] is the platform's own fix timestamp
 * (`Location.elapsedRealtimeNanos`). `lookupSource` proves which *transport* path
 * the vendor used, not how old our coordinates are, so the currency decision has
 * to be made here, before the request exists.
 */
data class GeoFix(
  val latitude: Double,
  val longitude: Double,
  val elapsedRealtimeNanos: Long? = null,
  val source: FixSource = FixSource.UNKNOWN,
)

/** §4.1 rule 2: the naming fix must be inside the 10s refresh budget. */
const val NAMING_FIX_MAX_AGE_NANOS: Long = 10_000L * 1_000_000L

/**
 * Whether this fix may name a place. Two independent conditions, both required:
 *
 *  - **provenance** — it came from an active request in this refresh;
 *  - **currency** — its own platform timestamp is inside [maxAgeNanos].
 *
 * A missing timestamp, a negative age (a clock we cannot trust) or a fix older
 * than the budget is a refusal, not a guess. The forecast may still use such a
 * fix; the label may not.
 */
fun GeoFix.isCurrentForNaming(
  nowElapsedRealtimeNanos: Long,
  maxAgeNanos: Long = NAMING_FIX_MAX_AGE_NANOS,
): Boolean {
  if (source != FixSource.CURRENT_REQUEST) return false
  val stampedAt = elapsedRealtimeNanos ?: return false
  val age = nowElapsedRealtimeNanos - stampedAt
  return age in 0..maxAgeNanos
}

/**
 * A platform last-known fix plus the platform's timestamp for it.
 * Read-only by contract: NOUS never writes a location (§2.2.1).
 */
data class TimedGeoFix(val fix: GeoFix, val timeMillis: Long)

/**
 * Permission status as the card needs it (§2.1). Derived from three live facts —
 * never cached:
 *  - granted: the coarse permission is held right now,
 *  - canAskAgain: `shouldShowRequestPermissionRationale` is true,
 *  - requestedBefore: we have fired the system dialog at least once (persisted).
 */
enum class LocationPermissionStatus { GRANTED, NOT_REQUESTED, DENIED, BLOCKED }

/**
 * Pure mapping of the three permission facts to the card state. Kept pure so the
 * denial → blocked transition is unit-tested without Android.
 */
fun resolveLocationPermission(
  granted: Boolean,
  canAskAgain: Boolean,
  requestedBefore: Boolean,
): LocationPermissionStatus =
  when {
    granted -> LocationPermissionStatus.GRANTED
    // Never asked: rationale is also false before the first request, so the
    // persisted "asked once" flag is what separates the two.
    !requestedBefore && !canAskAgain -> LocationPermissionStatus.NOT_REQUESTED
    canAskAgain -> LocationPermissionStatus.DENIED
    else -> LocationPermissionStatus.BLOCKED
  }

/** The persisted weather preferences, exposed as one immutable value (P-1…P-3). */
data class WeatherPreferencesState(
  val units: TemperatureUnit = TemperatureUnit.CELSIUS,
  val autoRefreshOnOpen: Boolean = true,
  val promptDismissed: Boolean = false,
  val requestedBefore: Boolean = false,
)
