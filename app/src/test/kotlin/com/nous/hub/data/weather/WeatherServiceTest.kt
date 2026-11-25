package com.nous.hub.data.weather

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Provider-client contract: parsing, and every rejection the hardening review
 * asked for — redirects, unexpected content types, oversized bodies, timeouts.
 *
 * The transport is injected, so none of this needs a network or a server.
 */
class WeatherServiceTest {

  private val forecastJson =
    """
    {
      "timezone": "America/Sao_Paulo",
      "current": { "time": "2026-11-19T10:00", "temperature_2m": 18.4, "weather_code": 1, "is_day": 1 },
      "daily": { "temperature_2m_max": [21.6], "temperature_2m_min": [13.5] }
    }
    """.trimIndent()

  private val aqiJson = """{"current":{"european_aqi":24.2}}"""

  /** Records every URL and answers per-request, so the AQI call is scriptable. */
  private class FakeFetcher(
    var onRequest: (String) -> HttpResponse,
  ) : HttpTextFetcher {
    val urls = mutableListOf<String>()

    override fun get(url: String): HttpResponse {
      urls += url
      return onRequest(url)
    }
  }

  private fun jsonResponse(body: String) =
    HttpResponse(code = 200, contentType = "application/json; charset=utf-8", body = body)

  private fun service(fetcher: HttpTextFetcher) = OpenMeteoWeatherService(fetcher = fetcher)

  /** Runs one fetch and returns the classified failure reason. */
  private suspend fun failureReason(service: WeatherService): WeatherErrorReason {
    val error = runCatching { service.fetch(1.0, 2.0) }.exceptionOrNull()
    assertTrue("expected a WeatherServiceException, got $error", error is WeatherServiceException)
    return (error as WeatherServiceException).reason
  }

  @Test
  fun `a valid response parses into provider values`() = runTest {
    val fetcher =
      FakeFetcher { url ->
        if (url.contains("air-quality")) jsonResponse(aqiJson) else jsonResponse(forecastJson)
      }

    val weather = service(fetcher).fetch(-25.4284, -49.2733)

    assertEquals(18, weather.tempC)
    assertEquals(22, weather.highC) // 21.6 rounds to 22
    assertEquals(14, weather.lowC) // 13.5 rounds to 14
    assertEquals(1, weather.conditionCode)
    assertTrue(weather.isDay)
    assertEquals(24, weather.aqi)
    assertEquals("America/Sao_Paulo", weather.timeZone)
  }

  @Test
  fun `every request is https`() = runTest {
    val fetcher =
      FakeFetcher { url ->
        if (url.contains("air-quality")) jsonResponse(aqiJson) else jsonResponse(forecastJson)
      }

    service(fetcher).fetch(1.0, 2.0)

    assertTrue(fetcher.urls.isNotEmpty())
    assertTrue(fetcher.urls.all { it.startsWith("https://") })
  }

  @Test
  fun `a redirect is rejected as a provider error`() = runTest {
    val fetcher = FakeFetcher { HttpResponse(code = 302, contentType = "text/html", body = "") }

    assertEquals(WeatherErrorReason.PROVIDER, failureReason(service(fetcher)))
  }

  @Test
  fun `an unexpected content type is rejected`() = runTest {
    val fetcher = FakeFetcher { HttpResponse(code = 200, contentType = "text/html", body = forecastJson) }

    assertEquals(WeatherErrorReason.PROVIDER, failureReason(service(fetcher)))
  }

  @Test
  fun `a missing content type is rejected`() = runTest {
    val fetcher = FakeFetcher { HttpResponse(code = 200, contentType = null, body = forecastJson) }

    assertEquals(WeatherErrorReason.PROVIDER, failureReason(service(fetcher)))
  }

  @Test
  fun `an oversized body is rejected as a provider error`() = runTest {
    val fetcher = FakeFetcher { throw ResponseTooLargeException() }

    assertEquals(WeatherErrorReason.PROVIDER, failureReason(service(fetcher)))
  }

  @Test
  fun `a socket timeout is a fetch timeout and never a location timeout`() = runTest {
    val fetcher = FakeFetcher { throw SocketTimeoutException("read timed out") }

    val reason = failureReason(service(fetcher))

    assertEquals(WeatherErrorReason.FETCH_TIMEOUT, reason)
    assertNotEquals(WeatherErrorReason.LOCATION_TIMEOUT, reason)
  }

  @Test
  fun `dns and connection failures are network errors`() = runTest {
    val fetcher = FakeFetcher { throw java.net.UnknownHostException("api.open-meteo.com") }

    assertEquals(WeatherErrorReason.NETWORK, failureReason(service(fetcher)))
  }

  @Test
  fun `unparseable json is a provider error`() = runTest {
    val fetcher = FakeFetcher { jsonResponse("{not json") }

    assertEquals(WeatherErrorReason.PROVIDER, failureReason(service(fetcher)))
  }

  @Test
  fun `a missing temperature is a provider error and never renders zero degrees`() = runTest {
    val fetcher =
      FakeFetcher {
        jsonResponse(
          """{"timezone":"UTC","current":{"weather_code":0,"is_day":1},
             "daily":{"temperature_2m_max":[10],"temperature_2m_min":[4]}}"""
        )
      }

    assertEquals(WeatherErrorReason.PROVIDER, failureReason(service(fetcher)))
  }

  @Test
  fun `an air quality failure leaves aqi unknown instead of failing the forecast`() = runTest {
    val fetcher =
      FakeFetcher { url ->
        if (url.contains("air-quality")) {
          throw SocketTimeoutException("slow")
        } else {
          jsonResponse(forecastJson)
        }
      }

    val weather = service(fetcher).fetch(1.0, 2.0)

    assertNull(weather.aqi)
    assertEquals(18, weather.tempC)
  }

  @Test
  fun `the transport refuses cleartext urls before opening a socket`() {
    val fetcher = HttpUrlConnectionFetcher()

    assertThrows(IOException::class.java) { fetcher.get("http://api.open-meteo.com/v1/forecast") }
  }
}
