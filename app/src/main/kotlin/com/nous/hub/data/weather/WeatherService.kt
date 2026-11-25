package com.nous.hub.data.weather

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException
import kotlin.math.roundToInt

/** Provider-shaped values, still unit-labelled (°C) and location-free. */
data class ProviderWeather(
  val tempC: Int,
  val conditionCode: Int,
  val highC: Int,
  val lowC: Int,
  val isDay: Boolean,
  val aqi: Int?,
  val timeZone: String,
)

/**
 * Typed provider failure so the repository can map it to
 * `Error(Network | FetchTimeout | Provider)`.
 */
class WeatherServiceException(val reason: WeatherErrorReason) : Exception(reason.name)

/** Weather provider port — one method, so tests fake it in three lines. */
interface WeatherService {
  suspend fun fetch(latitude: Double, longitude: Double): ProviderWeather
}

/** One HTTP response, already reduced to what the classifier needs. */
data class HttpResponse(val code: Int, val contentType: String?, val body: String)

/** Thrown by the fetcher when the body exceeds the configured cap. */
class ResponseTooLargeException : IOException("response body exceeded the cap")

/**
 * HTTP transport port. Injecting it is what makes redirect / oversize /
 * content-type / timeout handling testable without a network or a server.
 */
fun interface HttpTextFetcher {
  fun get(url: String): HttpResponse
}

/**
 * A transport whose **in-flight blocking call can be abandoned from another
 * thread** (`weather-place-label-rev5.md` §4.2).
 *
 * `withTimeout` alone cannot stop a `HttpURLConnection` blocked in a socket read:
 * cancellation is cooperative and that read is not. [abortInFlight] closes the
 * connection of the call currently inside [get], so the abandoned lookup thread
 * ends at the deadline instead of at its own socket timeout — the difference
 * between a 3.5 s cap and a 3.5 s cap plus one abandoned read.
 *
 * The platform's DNS resolution happens inside `connect()` and is performed by
 * the resolver, not by the socket: neither the connect timeout nor
 * [abortInFlight] bounds it. See `docs/research/
 * bigdatacloud-reverse-geocode-preflight.md` §4.5.
 */
interface AbortableHttpTextFetcher : HttpTextFetcher {
  /**
   * Releases a read blocked inside [get]. Safe to call when nothing is in flight.
   * The app issues one lookup at a time (one per distinct fix), so a single
   * in-flight handle is enough.
   */
  fun abortInFlight()
}

/**
 * `HttpURLConnection` transport with the security posture from the M1 contract:
 *  - **HTTPS only** — a cleartext URL is refused before any socket opens;
 *  - **redirects refused** (`instanceFollowRedirects = false`; the caller treats
 *    3xx as a provider error) so a provider cannot bounce the request elsewhere;
 *  - **bounded body** — [maxBodyBytes] caps what is read, so a hostile or broken
 *    response cannot exhaust memory;
 *  - **bounded time** — connect/read timeouts, mapped to `FetchTimeout` by the
 *    service;
 *  - **no logging** — no URL, no body, no coordinates.
 */
class HttpUrlConnectionFetcher(
  private val connectTimeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
  private val readTimeoutMillis: Int = DEFAULT_TIMEOUT_MILLIS,
  private val maxBodyBytes: Int = DEFAULT_MAX_BODY_BYTES,
) : AbortableHttpTextFetcher {

  /**
   * The connection of the call currently inside [get], so [abortInFlight] can
   * close it from the caller's deadline thread. Volatile: written by the transport
   * thread, read by whoever aborts.
   */
  @Volatile private var inFlight: HttpURLConnection? = null

  override fun abortInFlight() {
    // `disconnect()` is the only platform call that unblocks a pending read.
    runCatching { inFlight?.disconnect() }
  }

  override fun get(url: String): HttpResponse {
    if (!url.startsWith("https://")) throw IOException("cleartext HTTP is not allowed")

    var connection: HttpURLConnection? = null
    try {
      connection =
        (URL(url).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = connectTimeoutMillis
          readTimeout = readTimeoutMillis
          useCaches = false
          instanceFollowRedirects = false
          setRequestProperty("Accept", "application/json")
        }
      inFlight = connection
      val code = connection.responseCode
      val contentType = connection.contentType
      val stream: InputStream? =
        if (code in 200..299) connection.inputStream else connection.errorStream
      val body = stream?.use { readCapped(it, maxBodyBytes) }.orEmpty()
      return HttpResponse(code = code, contentType = contentType, body = body)
    } finally {
      if (inFlight === connection) inFlight = null
      connection?.disconnect()
    }
  }

  private fun readCapped(stream: InputStream, cap: Int): String {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(READ_CHUNK_BYTES)
    var total = 0
    while (true) {
      val read = stream.read(chunk)
      if (read == -1) break
      total += read
      if (total > cap) throw ResponseTooLargeException()
      out.write(chunk, 0, read)
    }
    return out.toString("UTF-8")
  }

  private companion object {
    const val DEFAULT_TIMEOUT_MILLIS = 8_000
    const val DEFAULT_MAX_BODY_BYTES = 256 * 1024
    const val READ_CHUNK_BYTES = 8 * 1024
  }
}

/**
 * Open-Meteo client (key-less, HTTPS only) — docs confirmed 2026-11:
 *  - forecast: `https://api.open-meteo.com/v1/forecast?latitude=…&longitude=…&
 *    current=temperature_2m,weather_code,is_day&
 *    daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1`
 *  - air quality: `https://air-quality-api.open-meteo.com/v1/air-quality?…&current=european_aqi`
 *
 * `timezone=auto` is what makes the response carry the location's IANA zone, and
 * it is required whenever `daily` variables are requested. AQI is optional: if
 * that call fails the snapshot simply has `aqi = null` and the card must not
 * invent a reading (§E-4).
 *
 * Failure classification (E-10, §3.6):
 *  - socket/read timeout → `FETCH_TIMEOUT` (never `LOCATION_TIMEOUT`);
 *  - DNS / refused / TLS / other IO → `NETWORK`;
 *  - non-2xx (including a redirect), unexpected content type, oversized body,
 *    unparseable JSON or a missing required field → `PROVIDER`.
 */
class OpenMeteoWeatherService(
  private val fetcher: HttpTextFetcher = HttpUrlConnectionFetcher(),
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val json: Json = Json { ignoreUnknownKeys = true },
) : WeatherService {

  override suspend fun fetch(latitude: Double, longitude: Double): ProviderWeather = withContext(io) {
    val forecast = request(FORECAST_ENDPOINT.format(Locale.US, latitude, longitude))
    val current = forecast.current ?: throw WeatherServiceException(WeatherErrorReason.PROVIDER)
    val daily = forecast.daily ?: throw WeatherServiceException(WeatherErrorReason.PROVIDER)

    val temp = current.temperature2m
    val code = current.weatherCode
    val high = daily.max.firstOrNull()
    val low = daily.min.firstOrNull()
    if (temp == null || code == null || high == null || low == null) {
      // A missing temperature must never render as 0° (§10).
      throw WeatherServiceException(WeatherErrorReason.PROVIDER)
    }

    ProviderWeather(
      tempC = temp.roundToInt(),
      conditionCode = code,
      highC = high.roundToInt(),
      lowC = low.roundToInt(),
      isDay = current.isDay != 0,
      aqi = fetchAqi(latitude, longitude),
      timeZone = forecast.timezone.ifBlank { "UTC" },
    )
  }

  /** Best-effort: any failure (including a slow provider) leaves AQI unknown. */
  private fun fetchAqi(latitude: Double, longitude: Double): Int? =
    try {
      val body = requestBody(AIR_QUALITY_ENDPOINT.format(Locale.US, latitude, longitude))
      val response: AirQualityResponse = json.decodeFromString(AirQualityResponse.serializer(), body)
      response.current?.europeanAqi?.roundToInt()?.takeIf { it >= 0 }
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }

  private fun request(url: String): ForecastResponse =
    try {
      json.decodeFromString(ForecastResponse.serializer(), requestBody(url))
    } catch (e: WeatherServiceException) {
      throw e
    } catch (_: SerializationException) {
      throw WeatherServiceException(WeatherErrorReason.PROVIDER)
    } catch (_: IllegalArgumentException) {
      throw WeatherServiceException(WeatherErrorReason.PROVIDER)
    }

  /** Performs one request and classifies every failure mode (§3.6, hardening). */
  private fun requestBody(url: String): String {    if (!url.startsWith("https://")) throw WeatherServiceException(WeatherErrorReason.PROVIDER)

    val response =
      try {
        fetcher.get(url)
      } catch (_: SocketTimeoutException) {
        // A read/connect timeout is a *forecast* problem, never a location one.
        throw WeatherServiceException(WeatherErrorReason.FETCH_TIMEOUT)
      } catch (_: ResponseTooLargeException) {
        throw WeatherServiceException(WeatherErrorReason.PROVIDER)
      } catch (_: UnknownHostException) {
        throw WeatherServiceException(WeatherErrorReason.NETWORK)
      } catch (_: ConnectException) {
        throw WeatherServiceException(WeatherErrorReason.NETWORK)
      } catch (_: SSLException) {
        throw WeatherServiceException(WeatherErrorReason.NETWORK)
      } catch (_: IOException) {
        throw WeatherServiceException(WeatherErrorReason.NETWORK)
      }

    // 2xx only: a 3xx means the provider tried to redirect us, which the
    // transport refuses to follow — treat it as an unexpected answer.
    if (response.code !in 200..299) throw WeatherServiceException(WeatherErrorReason.PROVIDER)

    val mediaType = response.contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
    if (mediaType != "application/json" && mediaType?.endsWith("+json") != true) {
      throw WeatherServiceException(WeatherErrorReason.PROVIDER)
    }

    return response.body
  }

  @Serializable
  private data class ForecastResponse(
    val timezone: String = "UTC",
    val current: Current? = null,
    val daily: Daily? = null,
  )

  @Serializable
  private data class Current(
    val time: String = "",
    @kotlinx.serialization.SerialName("temperature_2m") val temperature2m: Double? = null,
    @kotlinx.serialization.SerialName("weather_code") val weatherCode: Int? = null,
    @kotlinx.serialization.SerialName("is_day") val isDay: Int = 0,
  )

  @Serializable
  private data class Daily(
    @kotlinx.serialization.SerialName("temperature_2m_max") val max: List<Double?> = emptyList(),
    @kotlinx.serialization.SerialName("temperature_2m_min") val min: List<Double?> = emptyList(),
  )

  @Serializable
  private data class AirQualityResponse(val current: AirQualityCurrent? = null)

  @Serializable
  private data class AirQualityCurrent(
    @kotlinx.serialization.SerialName("european_aqi") val europeanAqi: Double? = null,
  )

  private companion object {
    const val FORECAST_ENDPOINT =
      "https://api.open-meteo.com/v1/forecast?latitude=%1$.4f&longitude=%2$.4f" +
        "&current=temperature_2m,weather_code,is_day" +
        "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1"
    const val AIR_QUALITY_ENDPOINT =
      "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%1$.4f&longitude=%2$.4f" +
        "&current=european_aqi"
  }
}
