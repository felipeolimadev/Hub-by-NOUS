package com.nous.hub.data.weather

import java.io.IOException
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The BigDataCloud adapter (`docs/research/bigdatacloud-reverse-geocode-preflight.md`
 * §4, `weather-place-label-rev5.md` §3.2, §4.2, QA-89/91/92/93).
 *
 * The transport is faked, so these tests prove the URL shape, the `lookupSource`
 * gate, the two-role reading and the "a lookup failure is only a missing name"
 * rule without touching a network. Two of them use a genuinely blocking transport
 * to prove the deadline is real (SEC-001 F-2), and one replays the captured live
 * response (SEC-001 F-3).
 */
class PlaceLookupTest {

  private class FakeFetcher(
    var response: HttpResponse =
      HttpResponse(
        code = 200,
        contentType = "application/json",
        body = """{"city":"São Paulo","locality":"Pinheiros","lookupSource":"coordinates"}""",
      ),
    var failure: Exception? = null,
  ) : HttpTextFetcher {
    var lastUrl: String? = null
    var calls = 0

    override fun get(url: String): HttpResponse {
      calls++
      lastUrl = url
      failure?.let { throw it }
      return response
    }
  }

  private fun lookup(fetcher: FakeFetcher) =
    BigDataCloudPlaceLookup(fetcher = fetcher, io = Dispatchers.Unconfined)

  // --- Captured response (SEC-001 F-3, preflight §4.1/§4.4) --------------------------

  /**
   * The verbatim body of one live request to the official endpoint, captured
   * 23 Nov 2026 with a public landmark coordinate (48.8566, 2.3522). It is the
   * evidence the adapter is written against: the field names, the `lookupSource`
   * token and the JSON content type all come from it. No personal data: the
   * coordinate is a city centre, and no IP, device id or identifier was recorded.
   */
  private val capturedBody: String by lazy {
    val stream =
      checkNotNull(javaClass.getResourceAsStream("/bdc-reverse-geocode-client-2026-11-23.json")) {
        "missing captured-response fixture on the test classpath"
      }
    stream.use { it.readBytes().toString(Charsets.UTF_8) }
  }

  @Test
  fun `the captured live response yields its city through the same adapter`() = runTest {
    val fetcher =
      FakeFetcher(
        response =
          HttpResponse(
            code = 200,
            contentType = "application/json; charset=utf-8",
            body = capturedBody,
          )
      )

    // `city` outranks `locality`, and the unverified fields in the capture
    // (principalSubdivision, countryName, localityInfo) are not read.
    assertEquals("Paris", lookup(fetcher).lookup(48.8566, 2.3522))
  }

  @Test
  fun `the captured fixture confirms the coordinate token and no locale parameter`() = runTest {
    // The vendor's own answer carries `localityLanguageRequested: "en"` — the
    // provider default, not something we sent (§3.4, D-8).
    assertTrue(capturedBody.contains("\"lookupSource\": \"coordinates\""))
    assertFalse(buildLookupUrl(48.8566, 2.3522).lowercase().contains("language"))
  }

  // --- URL (QA-89) ------------------------------------------------------------------

  @Test
  fun `the url is https on the one permitted host with two coordinate parameters`() {
    val url = buildLookupUrl(-25.4284, -49.2733)
    val uri = URI(url)

    assertEquals("https", uri.scheme)
    assertEquals("api.bigdatacloud.net", uri.host)
    assertEquals("/data/reverse-geocode-client", uri.path)

    val params = uri.query.split('&').map { it.substringBefore('=') }
    assertEquals(listOf("latitude", "longitude"), params)
    assertTrue(url.contains("latitude=-25.4284"))
    assertTrue(url.contains("longitude=-49.2733"))
  }

  @Test
  fun `the url carries no key, locale, language or identifier`() {
    val url = buildLookupUrl(10.0, 20.0).lowercase()

    for (forbidden in listOf("key", "token", "apikey", "language", "locale", "localitylanguage", "lang", "id=", "device")) {
      assertFalse("the lookup URL must not carry \"$forbidden\": $url", url.contains(forbidden))
    }
  }

  @Test
  fun `the request goes straight to the vendor host with no proxy path`() {
    val fetcher = FakeFetcher()
    runTest { lookup(fetcher).lookup(10.0, 20.0) }

    assertEquals(1, fetcher.calls)
    assertTrue(fetcher.lastUrl!!.startsWith("https://api.bigdatacloud.net/"))
  }

  // --- lookupSource gate (QA-91) ----------------------------------------------------

  @Test
  fun `a coordinate lookup source is accepted including surrounding whitespace`() {
    assertTrue(acceptsLookupSource("coordinates"))
    assertTrue(acceptsLookupSource(" coordinates "))
    assertTrue(acceptsLookupSource("COORDINATES"))
  }

  @Test
  fun `anything else fails closed`() {
    assertFalse(acceptsLookupSource(null))
    assertFalse(acceptsLookupSource(""))
    assertFalse(acceptsLookupSource("   "))
    assertFalse(acceptsLookupSource("ip"))
    assertFalse(acceptsLookupSource("ipLocation"))
    assertFalse(acceptsLookupSource("ip-location"))
    assertFalse(acceptsLookupSource("coordinate"))
    assertFalse(acceptsLookupSource("device"))
  }

  @Test
  fun `an IP derived answer is discarded even when it carries a city`() = runTest {
    val fetcher = FakeFetcher(response = json(city = "São Paulo", lookupSource = "ip"))

    assertNull(lookup(fetcher).lookup(10.0, 20.0))
  }

  @Test
  fun `a missing lookupSource is discarded`() = runTest {
    val fetcher = FakeFetcher(response = json(city = "São Paulo", lookupSource = null))

    assertNull(lookup(fetcher).lookup(10.0, 20.0))
  }

  @Test
  fun `an unknown lookupSource is discarded`() = runTest {
    val fetcher = FakeFetcher(response = json(city = "São Paulo", lookupSource = "guess"))

    assertNull(lookup(fetcher).lookup(10.0, 20.0))
  }

  // --- Field reading (QA-92/93) -----------------------------------------------------

  @Test
  fun `city is preferred and returned sanitised`() = runTest {
    val fetcher =
      FakeFetcher(
        response = json(city = "  São\u00A0Paulo ", locality = "Pinheiros", lookupSource = "coordinates")
      )

    assertEquals("São Paulo", lookup(fetcher).lookup(10.0, 20.0))
  }

  @Test
  fun `locality is used when the city is absent or blank`() = runTest {
    assertEquals(
      "Pinheiros",
      lookup(FakeFetcher(response = json(city = null, locality = "Pinheiros"))).lookup(10.0, 20.0),
    )
    assertEquals(
      "Pinheiros",
      lookup(FakeFetcher(response = json(city = "  ", locality = "Pinheiros"))).lookup(10.0, 20.0),
    )
  }

  @Test
  fun `both roles absent is null, not a placeholder`() = runTest {
    assertNull(lookup(FakeFetcher(response = json(city = null, locality = null))).lookup(10.0, 20.0))
  }

  @Test
  fun `a non latin name is returned verbatim with no translation`() = runTest {
    assertEquals(
      "東京",
      lookup(FakeFetcher(response = json(city = "東京"))).lookup(10.0, 20.0),
    )
  }

  @Test
  fun `unverified fields are never read even when present`() = runTest {
    // The response deliberately carries the fields rev 5 forbids; the answer must
    // come from `city` alone and must not leak any of them.
    val body =
      """{"city":"Curitiba","locality":"","district":"Trindade","principalSubdivision":"Paraná",""" +
        """"countryName":"Brazil","localityInfo":[{"name":"Trindade"}],"lookupSource":"coordinates"}"""
    val result = lookup(FakeFetcher(response = HttpResponse(200, "application/json", body))).lookup(10.0, 20.0)

    assertEquals("Curitiba", result)
    for (forbidden in listOf("Trindade", "Paraná", "Brazil")) {
      assertFalse(result!!.contains(forbidden))
    }
  }

  // --- Failure handling (§4.2, F-15) -----------------------------------------------

  @Test
  fun `a non 2xx answer is a missing name`() = runTest {
    val fetcher = FakeFetcher(response = json(city = "São Paulo").copy(code = 500))

    assertNull(lookup(fetcher).lookup(10.0, 20.0))
  }

  @Test
  fun `an oversized body is a missing name`() = runTest {
    val fetcher = FakeFetcher(failure = ResponseTooLargeException())

    assertNull(lookup(fetcher).lookup(10.0, 20.0))
  }

  @Test
  fun `a network failure is a missing name`() = runTest {
    val fetcher = FakeFetcher(failure = IOException("offline"))

    assertNull(lookup(fetcher).lookup(10.0, 20.0))
  }

  @Test
  fun `a body that is not a json object is a missing name`() = runTest {
    for (body in listOf("not json", "[]", "\"coordinates\"", "null", "{}")) {
      val fetcher = FakeFetcher(response = HttpResponse(200, "application/json", body))
      if (body == "{}") {
        // A valid object without `lookupSource` is a rejection, not a crash.
        assertNull(lookup(fetcher).lookup(10.0, 20.0))
      } else {
        assertNull("body $body must not yield a name", lookup(fetcher).lookup(10.0, 20.0))
      }
    }
  }

  @Test
  fun `a non string field is ignored rather than coerced`() = runTest {
    val body = """{"city":42,"locality":null,"lookupSource":"coordinates"}"""

    assertNull(lookup(FakeFetcher(response = HttpResponse(200, "application/json", body))).lookup(10.0, 20.0))
  }

  private fun json(
    city: String?,
    locality: String? = null,
    lookupSource: String? = "coordinates",
  ): HttpResponse {
    val fields = buildList {
      if (city != null) add("\"city\":\"$city\"")
      if (locality != null) add("\"locality\":\"$locality\"")
      if (lookupSource != null) add("\"lookupSource\":\"$lookupSource\"")
    }
    return HttpResponse(
      code = 200,
      contentType = "application/json",
      body = "{${fields.joinToString(",")}}",
    )
  }

  // --- Transport budget & real deadline (SEC-001 F-2, preflight §4.5) --------------

  @Test
  fun `connect plus read stays inside the total lookup budget`() {
    // A dead endpoint used to be able to cost the budget twice: both timeouts were
    // set to 3.5 s. The split is what makes the cap mean one number.
    assertTrue(
      LOOKUP_CONNECT_TIMEOUT_MILLIS + LOOKUP_READ_TIMEOUT_MILLIS <= LOOKUP_TIMEOUT_MILLIS,
    )
    assertTrue(LOOKUP_TIMEOUT_MILLIS < 8_000) // still shorter than the forecast's
  }

  /**
   * A transport that really blocks (a latch, not a suspension point), the way a
   * socket read does. `withTimeout` around it would only surface after the read
   * returned; the adapter must return at the deadline and close the call.
   */
  private class BlockingFetcher(private val blockMillis: Long) : AbortableHttpTextFetcher {
    private val gate = java.util.concurrent.CountDownLatch(1)

    @Volatile var aborts = 0

    @Volatile var returnedAtMillis = -1L

    override fun get(url: String): HttpResponse {
      gate.await(blockMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
      returnedAtMillis = System.currentTimeMillis()
      return HttpResponse(200, "application/json", """{"city":"Paris","lookupSource":"coordinates"}""")
    }

    override fun abortInFlight() {
      aborts++
      gate.countDown()
    }
  }

  @Test(timeout = 20_000)
  fun `a blocking transport is abandoned at the deadline, not awaited`() = runBlocking {
    val fetcher = BlockingFetcher(blockMillis = 10_000)
    val lookup = BigDataCloudPlaceLookup(fetcher = fetcher, io = Dispatchers.IO, deadlineMillis = 250)
    val started = System.currentTimeMillis()

    val label = lookup.lookup(48.8566, 2.3522)
    val elapsed = System.currentTimeMillis() - started

    assertNull("a call abandoned at the deadline produced no name", label)
    assertTrue("lookup blocked for ${elapsed}ms past a 250ms deadline", elapsed < 2_000)
    assertTrue("the blocked read must be aborted, not merely ignored", fetcher.aborts >= 1)
  }

  @Test(timeout = 20_000)
  fun `an aborted lookup releases its thread instead of running to its own timeout`() = runBlocking {
    val fetcher = BlockingFetcher(blockMillis = 10_000)
    val lookup = BigDataCloudPlaceLookup(fetcher = fetcher, io = Dispatchers.IO, deadlineMillis = 100)
    val started = System.currentTimeMillis()

    lookup.lookup(48.8566, 2.3522)
    val abortedAt = System.currentTimeMillis()

    // The abort path is what ends the abandoned call; without it the thread would
    // sit in the read for the full ten seconds.
    assertTrue("abort was not requested", fetcher.aborts >= 1)
    while (fetcher.returnedAtMillis < 0 && System.currentTimeMillis() - started < 5_000) {
      Thread.sleep(10)
    }
    assertTrue(
      "the abandoned read never ended (returnedAt=${fetcher.returnedAtMillis})",
      fetcher.returnedAtMillis > 0,
    )
    assertTrue(
      "the abandoned call outlived the deadline",
      fetcher.returnedAtMillis - abortedAt < 2_000,
    )
  }

  // --- Content type (SEC-001 F-5) ---------------------------------------------------

  @Test
  fun `only a json content type is parsed`() {
    assertTrue(isJsonContentType("application/json"))
    assertTrue(isJsonContentType("application/json; charset=utf-8"))
    assertTrue(isJsonContentType("APPLICATION/JSON"))
    assertTrue(isJsonContentType("application/geo+json"))
    assertFalse(isJsonContentType(null))
    assertFalse(isJsonContentType(""))
    assertFalse(isJsonContentType("text/html"))
    assertFalse(isJsonContentType("text/plain"))
  }

  @Test
  fun `an html answer is a missing name even when the body parses as json`() = runTest {
    // Without the content-type check a mislabelled/intercepted answer would be read
    // as vertex data; with it, the style alone is enough to fail closed.
    val fetcher =
      FakeFetcher(
        response =
          HttpResponse(
            code = 200,
            contentType = "text/html; charset=utf-8",
            body = """{"city":"Paris","lookupSource":"coordinates"}""",
          )
      )

    assertNull(lookup(fetcher).lookup(48.8566, 2.3522))
  }

  @Test
  fun `a missing content type is a missing name`() = runTest {
    val fetcher =
      FakeFetcher(
        response = HttpResponse(200, null, """{"city":"Paris","lookupSource":"coordinates"}""")
      )

    assertNull(lookup(fetcher).lookup(48.8566, 2.3522))
  }
}
