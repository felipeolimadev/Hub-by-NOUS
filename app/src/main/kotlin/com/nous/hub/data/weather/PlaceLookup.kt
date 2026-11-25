package com.nous.hub.data.weather

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/**
 * Reverse-geocoding port: **one** host, one call, one optional name
 * (`weather-place-label-rev5.md` §3, §4.2).
 *
 * Implementations must never throw past themselves for an expected failure: a
 * lookup that fails is `null` → `YOUR AREA`, never a card error.
 */
interface PlaceLookup {
  /** The sanitised place name for these coordinates, or null. Never throws for a failure. */
  suspend fun lookup(latitude: Double, longitude: Double): String?
}

/**
 * BigDataCloud's key-less *client* endpoint — the only reverse geocoder in the app
 * (`docs/research/bigdatacloud-reverse-geocode-preflight.md` §1, §3).
 *
 * Posture, inherited from the existing transport rather than re-invented (§4.2):
 *  - HTTPS only, redirects refused, bounded body, no cookies/auth/user agent;
 *  - a **3.5 s total deadline**, split at the transport into connect (1.5 s) +
 *    read (2.0 s) so the blocking call cannot spend the whole budget twice, and
 *    enforced at the coroutine level by abandoning the call and closing its
 *    socket when the deadline wins (SEC-001 F-2);
 *  - JSON content type required, as on the forecast path — a renamed or HTML
 *    answer is not parsed (SEC-001 F-5, no copy change);
 *  - **no logging** of URL, body, coordinates, label or `lookupSource`;
 *  - a body that is oversized, non-object or unparseable is a **label** failure.
 *
 * Only `city`, `locality` and `lookupSource` are read. The endpoint can answer
 * from the caller's IP address when it has no usable coordinates, so an answer
 * whose `lookupSource` is not coordinate reverse geocoding is discarded — an
 * IP-derived name would describe a position the user never shared.
 *
 * Deadline limitation, stated rather than hidden: the connect/read budgets and the
 * disconnect above cover everything this app controls. The platform resolver's DNS
 * lookup runs inside `connect()` and is not interruptible by either, so a hostile
 * or broken resolver can still add its own latency. That residual is documented in
 * the preflight §4.5; it is not claimed to be zero.
 */
class BigDataCloudPlaceLookup(
  private val fetcher: HttpTextFetcher =
    HttpUrlConnectionFetcher(
      connectTimeoutMillis = LOOKUP_CONNECT_TIMEOUT_MILLIS,
      readTimeoutMillis = LOOKUP_READ_TIMEOUT_MILLIS,
    ),
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val json: Json = Json { ignoreUnknownKeys = true },
  private val deadlineMillis: Long = LOOKUP_TIMEOUT_MILLIS.toLong(),
) : PlaceLookup {

  override suspend fun lookup(latitude: Double, longitude: Double): String? = withContext(io) {
    try {
      val response = fetchWithinDeadline(buildLookupUrl(latitude, longitude)) ?: return@withContext null
      if (response.code !in 200..299) return@withContext null
      if (!isJsonContentType(response.contentType)) return@withContext null

      val root = json.parseToJsonElement(response.body) as? JsonObject ?: return@withContext null
      if (!acceptsLookupSource(root.stringOrNull(FIELD_LOOKUP_SOURCE))) return@withContext null

      resolvePlaceLabel(
        city = root.stringOrNull(FIELD_CITY),
        locality = root.stringOrNull(FIELD_LOCALITY),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Oversized body, socket timeout, TLS/DNS failure, unparseable JSON: a name
      // we could not get, never a forecast failure.
      null
    }
  }

  /**
   * Runs the **blocking** transport call on its own coroutine and waits no longer
   * than [deadlineMillis].
   *
   * A `withTimeout` around the blocking call would not shorten anything: the call
   * does not check for cancellation, so the timeout would only surface after the
   * read returned. Launching it separately makes the deadline real for the caller
   * (proved by a genuinely blocking fetcher in `PlaceLookupTest`), and
   * [AbortableHttpTextFetcher.abortInFlight] closes the socket so the abandoned
   * thread also ends promptly instead of running to its own timeout.
   */
  private suspend fun fetchWithinDeadline(url: String): HttpResponse? {
    // Detached on purpose: the blocking transport must not be a child of the caller's
    // job, or the caller would still wait for it at the end of the block.
    val scope = CoroutineScope(SupervisorJob() + io)
    val call = scope.async { fetcher.get(url) }
    try {
      return withTimeoutOrNull(deadlineMillis) { call.await() }
    } finally {
      if (!call.isCompleted) {
        call.cancel()
        (fetcher as? AbortableHttpTextFetcher)?.abortInFlight()
      }
      scope.cancel()
    }
  }
}

/**
 * §4.2: the lookup's **total** budget, and the repository's outer cap. The
 * forecast keeps its own 8 s; this one is shorter on purpose.
 */
internal const val LOOKUP_TIMEOUT_MILLIS = 3_500

/**
 * Transport split of the budget above: connect + read must not exceed it, or a
 * dead endpoint would cost 3.5 s twice. `PlaceLookupTest` asserts the sum.
 */
internal const val LOOKUP_CONNECT_TIMEOUT_MILLIS = 1_500
internal const val LOOKUP_READ_TIMEOUT_MILLIS = 2_000

// G-1: the one permitted host/path. Named constants, never an inline string.
private const val LOOKUP_HOST = "api.bigdatacloud.net"
private const val LOOKUP_PATH = "/data/reverse-geocode-client"

// G-1b: the only two query parameters. No locale/language parameter (G-4, §3.4).
private const val PARAM_LATITUDE = "latitude"
private const val PARAM_LONGITUDE = "longitude"

// G-3: the only three response fields this app may read (§3.1, §3.2).
private const val FIELD_CITY = "city"
private const val FIELD_LOCALITY = "locality"
private const val FIELD_LOOKUP_SOURCE = "lookupSource"

/**
 * The `lookupSource` allowlist (§3.2). Fail closed: a missing, blank, differently
 * cased or unrecognised value is a rejection, never a pass.
 *
 * `coordinates` is the token observed in the live capture recorded in
 * `docs/research/bigdatacloud-reverse-geocode-preflight.md` §4.4, and the capture
 * is replayed by `PlaceLookupTest` as a fixture.
 */
private val COORDINATE_LOOKUP_SOURCES = setOf("coordinates")

/** Same accept rule as the forecast path: `application/json` or a `+json` type. */
internal fun isJsonContentType(raw: String?): Boolean {
  val mediaType = raw?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT) ?: return false
  return mediaType == "application/json" || mediaType.endsWith("+json")
}

/** The built URL: HTTPS, coordinates only, no key, no locale, no identifier. */
internal fun buildLookupUrl(latitude: Double, longitude: Double): String {
  val endpoint = "https://$LOOKUP_HOST$LOOKUP_PATH"
  val query = "?$PARAM_LATITUDE=%1\$.4f&$PARAM_LONGITUDE=%2\$.4f"
  return (endpoint + query).format(Locale.US, latitude, longitude)
}

/** Whether [raw] (after trim + `Locale.ROOT` lowercase) denotes a coordinate lookup. */
internal fun acceptsLookupSource(raw: String?): Boolean {
  val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return false
  return normalized in COORDINATE_LOOKUP_SOURCES
}

/** Reads a string field without projecting an object/array or a number into a name. */
private fun JsonObject.stringOrNull(field: String): String? =
  (this[field] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
