package com.nous.hub.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Disclosure copy contract (`weather-place-label-rev5.md` §5.3, QA-94/108).
 *
 * This is a regression guard on the *shipped strings*, not on formatting: the two
 * surfaces read the same keys, so any edit that drops a consent-critical fact, adds
 * a banned claim, or reverts to the superseded sentence fails here.
 */
class WeatherDisclosureCopyTest {

  private val strings: Map<String, String> by lazy {
    val file =
      listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml"))
        .firstOrNull { it.exists() }
        ?: error("Cannot locate strings.xml (working dir: ${File(".").absolutePath})")
    val text = file.readText()
    Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
      .findAll(text)
      .associate { match -> match.groupValues[1] to match.groupValues[2].replace("\\'", "'") }
  }

  private fun string(key: String): String =
    strings[key] ?: error("missing string resource \"$key\"")

  @Test
  fun `the card summary carries all four consent-critical facts`() {
    val summary = string("weather_invite_rationale")

    assertTrue(summary.contains("Open-Meteo"))
    assertTrue(summary.contains("BigDataCloud"))
    assertTrue(summary.contains("your IP"))
    assertTrue(summary.contains("improve its data"))
  }

  @Test
  fun `the summary makes no claim the vendor facts do not support`() {
    val summary = string("weather_invite_rationale").lowercase()
    val banned =
      listOf("anonymous", "anonymised", "only", "never saved", "never stored", "not retained", "gdpr", "encrypted")

    for (phrase in banned) {
      assertFalse("summary must not claim \"$phrase\": $summary", summary.contains(phrase))
    }
    // No retention number may be introduced.
    assertFalse(summary.contains("days"))
    assertFalse(summary.contains("months"))
  }

  @Test
  fun `the pre-approved short form keeps the same four facts`() {
    val short = string("weather_invite_rationale_short")

    assertTrue(short.contains("Open-Meteo"))
    assertTrue(short.contains("BigDataCloud"))
    assertTrue(short.contains("IP"))
    assertTrue(short.contains("improve its data"))
  }

  @Test
  fun `the expanded block states retention jurisdiction and the local cache`() {
    assertEquals(
      "Forecast: Open-Meteo gets your location.",
      string("weather_disclosure_forecast"),
    )
    assertEquals(
      "Place name: BigDataCloud gets the same location.",
      string("weather_disclosure_place"),
    )
    assertEquals(
      "IP address: BigDataCloud also sees this phone's IP address and can link it to those coordinates. " +
        "It may use the pairings to improve its own location data.",
      string("weather_disclosure_ip"),
    )
    assertEquals(
      "Retention: BigDataCloud does not publish how long it keeps them. " +
        "Its data may be stored in Australia or the US.",
      string("weather_disclosure_retention"),
    )
    assertEquals(
      "On this phone: the place name is saved in the weather cache, excluded from cloud backup, " +
        "and deleted with the weather data.",
      string("weather_disclosure_local"),
    )
  }

  @Test
  fun `the control labels and state descriptions match the contract`() {
    assertEquals("Read the details", string("weather_disclosure_open"))
    assertEquals("Hide the details", string("weather_disclosure_close"))
    assertEquals("Read how your location and IP are shared", string("weather_disclosure_open_cd"))
    assertEquals("Hide how your location and IP are shared", string("weather_disclosure_close_cd"))
    assertEquals("Expanded", string("weather_disclosure_expanded"))
    assertEquals("Collapsed", string("weather_disclosure_collapsed"))
  }

  @Test
  fun `each accessible name carries a verb and its object on its own`() {
    // Rev 5.2 (SEC-001 F-7): the content description is announced *instead of* the
    // visible label, so it cannot rely on those words. Each name must say what the
    // control does and what it affects, in its own right, in both directions.
    val open = string("weather_disclosure_open_cd").lowercase()
    val close = string("weather_disclosure_close_cd").lowercase()

    for ((key, name) in listOf("open_cd" to open, "close_cd" to close)) {
      assertTrue("$key must name its object (location/IP): $name", name.contains("location") && name.contains("ip"))
      assertTrue("$key must be distinct from the other direction", open != close)
    }
    assertTrue("open_cd must name the action: $open", open.contains("read"))
    assertTrue("close_cd must name the action: $close", close.contains("hide"))
    // Neither may be the visible label repeated: that is what the description replaces.
    assertFalse(open == string("weather_disclosure_open").lowercase())
    assertFalse(close == string("weather_disclosure_close").lowercase())
  }

  @Test
  fun `the settings row uses the same four-fact wording as a subtitle`() {
    assertEquals("What's shared and kept", string("settings_weather_disclosure_title"))
    assertEquals("Open-Meteo, BigDataCloud, and this phone.", string("settings_weather_disclosure_subtitle"))
  }

  @Test
  fun `the superseded one-recipient sentence is gone`() {
    val all = strings.values.joinToString(" ")

    assertFalse(all.contains("a weather service only"))
    assertFalse(all.contains("never saved to an account"))
  }

  @Test
  fun `no disclosure string carries a line cap hint or an ellipsis`() {
    for ((key, value) in strings.filterKeys { it.startsWith("weather_disclosure_") }) {
      assertFalse("$key must not be pre-truncated", value.trimEnd().endsWith("…"))
      assertFalse("$key must not be pre-truncated", value.contains("..."))
    }
  }
}
