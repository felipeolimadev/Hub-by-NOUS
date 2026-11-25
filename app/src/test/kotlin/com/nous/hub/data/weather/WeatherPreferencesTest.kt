package com.nous.hub.data.weather

import com.nous.hub.data.persistence.MapKeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Persistence contract (spec §11, persistence-and-data-contract.md §2, §4.3):
 * two stores, per-key corruption recovery, write-failure reporting and survival
 * across a simulated process restart.
 */
class WeatherPreferencesTest {

  private fun snapshot(observedAt: Long = 1_700_000_000_000L) =
    WeatherSnapshot(
      observedAtEpochMillis = observedAt,
      tempC = 18,
      conditionCode = 1,
      highC = 21,
      lowC = 14,
      isDay = true,
      aqi = 24,
      locationTimeZone = "America/Sao_Paulo",
    )

  private fun preferences(
    settings: MapKeyValueStore = MapKeyValueStore(),
    cache: MapKeyValueStore = MapKeyValueStore(),
  ) = WeatherPreferences(settings, cache)

  // --- Defaults & P-1…P-3 ---------------------------------------------------------

  @Test
  fun `defaults are celsius, auto refresh on, no dismissal`() {
    val prefs = preferences()
    assertEquals(TemperatureUnit.CELSIUS, prefs.units)
    assertTrue(prefs.autoRefreshOnOpen)
    assertFalse(prefs.promptDismissed)
    assertFalse(prefs.requestedBefore)
  }

  @Test
  fun `P-1 P-2 P-3 and the request flag survive re-instantiation`() {
    val settings = MapKeyValueStore()
    val cache = MapKeyValueStore()
    val first = preferences(settings, cache)
    assertTrue(first.setUnits(TemperatureUnit.FAHRENHEIT))
    assertTrue(first.setAutoRefreshOnOpen(false))
    assertTrue(first.setPromptDismissed(true))
    assertTrue(first.markLocationRequested())
    first.saveSnapshot(snapshot())

    // A new instance over the same stores == force-stop + relaunch.
    val restarted = preferences(settings, cache)
    assertEquals(TemperatureUnit.FAHRENHEIT, restarted.units)
    assertFalse(restarted.autoRefreshOnOpen)
    assertTrue(restarted.promptDismissed)
    assertTrue(restarted.requestedBefore)
    assertNotNull(restarted.loadSnapshot())
  }

  @Test
  fun `the snapshot lives in its own store and never in the preferences file`() {
    val settings = MapKeyValueStore()
    val cache = MapKeyValueStore()
    preferences(settings, cache).saveSnapshot(snapshot())

    assertNull(settings.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertNotNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  @Test
  fun `preference keys never leak into the cache file`() {
    val settings = MapKeyValueStore()
    val cache = MapKeyValueStore()
    preferences(settings, cache).setUnits(TemperatureUnit.FAHRENHEIT)

    assertNull(cache.getString("weather.units"))
    assertEquals("FAHRENHEIT", settings.getString("weather.units"))
  }

  // --- Snapshot round-trip ---------------------------------------------------------

  @Test
  fun `snapshot round-trips through the store`() {
    val prefs = preferences()
    val original = snapshot()

    assertTrue(prefs.saveSnapshot(original))
    assertEquals(original, prefs.loadSnapshot())
  }

  @Test
  fun `persisted snapshot carries no coordinates and no label when there is none`() {
    val cache = MapKeyValueStore()
    preferences(cache = cache).saveSnapshot(snapshot())

    val raw = cache.getString(WeatherPreferences.SNAPSHOT_KEY)
    assertNotNull(raw)
    assertFalse(raw!!.contains("latitude", ignoreCase = true))
    assertFalse(raw.contains("longitude", ignoreCase = true))
    // A snapshot with no name must not grow an empty field: absent, not "".
    assertFalse(raw.contains("placeLabel"))
    assertFalse(raw.contains("cityLabel"))
  }

  @Test
  fun `the place label round-trips inside the excluded cache only`() {
    // The label is a field of the snapshot, so it lives in the excluded file and
    // nowhere else (rev 5 §6). No new store, no second copy.
    val settings = MapKeyValueStore()
    val cache = MapKeyValueStore()
    val labelled = snapshot().copy(placeLabel = "Pinheiros")

    assertTrue(preferences(settings, cache).saveSnapshot(labelled))

    assertEquals("Pinheiros", preferences(settings, cache).loadSnapshot()?.placeLabel)
    assertNull(settings.getString(WeatherPreferences.SNAPSHOT_KEY))
    val raw = cache.getString(WeatherPreferences.SNAPSHOT_KEY)!!
    assertTrue(raw.contains("placeLabel"))
    assertTrue(raw.contains("Pinheiros"))
    assertFalse(raw.contains("lookupSource", ignoreCase = true))
    assertFalse(raw.contains("latitude", ignoreCase = true))
  }

  @Test
  fun `canonicalisation drops the retired city field and keeps the new label`() {
    val cache = MapKeyValueStore()
    cache.putString(
      WeatherPreferences.SNAPSHOT_KEY,
      """{"cityLabel":"Curitiba","placeLabel":"Pinheiros","observedAtEpochMillis":1,
         "tempC":5,"conditionCode":0,"highC":6,"lowC":4,"isDay":true,
         "aqi":null,"locationTimeZone":"UTC"}""",
    )

    val prefs = preferences(cache = cache)
    val loaded = prefs.loadSnapshot()

    assertEquals("Pinheiros", loaded?.placeLabel)
    val raw = cache.getString(WeatherPreferences.SNAPSHOT_KEY)!!
    assertFalse(raw.contains("cityLabel"))
    assertFalse(raw.contains("Curitiba"))
    assertTrue(raw.contains("Pinheiros"))
  }

  @Test
  fun `corrupt snapshot is dropped instead of crashing`() {
    val cache = MapKeyValueStore()
    cache.putString(WeatherPreferences.SNAPSHOT_KEY, "{\"tempC\":")

    assertNull(preferences(cache = cache).loadSnapshot())
    // The bad blob is removed so the next successful fetch can write.
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  // --- S-2 legacy snapshot migration -----------------------------------------------

  @Test
  fun `a legacy snapshot in the preferences file is moved to the excluded store`() {
    // Pre-split builds wrote the snapshot into `nous_settings.xml`; that file may
    // be backed up, so it must not keep a location-derived blob.
    val settings =
      MapKeyValueStore(
        mapOf(WeatherPreferences.SNAPSHOT_KEY to legacySnapshotJson(cityLabel = "Curitiba"))
      )
    val cache = MapKeyValueStore()

    val prefs = preferences(settings, cache)

    // Purged from the backup-eligible file, present in the excluded one.
    assertNull(settings.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertNotNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    // And the data itself is preserved, canonically (no city field).
    assertEquals(5, prefs.loadSnapshot()?.tempC)
    assertFalse(cache.getString(WeatherPreferences.SNAPSHOT_KEY)!!.contains("cityLabel"))
  }

  @Test
  fun `the legacy migration is idempotent`() {
    val settings =
      MapKeyValueStore(mapOf(WeatherPreferences.SNAPSHOT_KEY to legacySnapshotJson(cityLabel = "X")))
    val cache = MapKeyValueStore()

    val first = preferences(settings, cache)
    val canonical = cache.getString(WeatherPreferences.SNAPSHOT_KEY)
    // A second construction (relaunch) must not re-write or duplicate anything.
    val second = preferences(settings, cache)

    assertNull(settings.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertEquals(canonical, cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertEquals(first.loadSnapshot(), second.loadSnapshot())
  }

  @Test
  fun `the legacy key is purged even when its blob is unreadable`() {
    val settings = MapKeyValueStore(mapOf(WeatherPreferences.SNAPSHOT_KEY to "not json"))
    val cache = MapKeyValueStore()

    val prefs = preferences(settings, cache)

    assertNull(settings.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertNull(prefs.loadSnapshot())
  }

  @Test
  fun `a legacy snapshot with a retired city field still loads and ignores the field`() {
    val cache = MapKeyValueStore()
    cache.putString(WeatherPreferences.SNAPSHOT_KEY, legacySnapshotJson(cityLabel = "X"))

    val loaded = preferences(cache = cache).loadSnapshot()
    assertEquals(5, loaded?.tempC)
    assertEquals("UTC", loaded?.locationTimeZone)
  }

  @Test
  fun `reading a snapshot that carries the retired city field canonicalises it`() {
    // A blob restored from an old backup can still contain the retired field; the
    // first read rewrites it without it, so the string cannot circulate again.
    val cache = MapKeyValueStore()
    cache.putString(WeatherPreferences.SNAPSHOT_KEY, legacySnapshotJson(cityLabel = "Curitiba"))

    val prefs = preferences(cache = cache)
    assertNotNull(prefs.loadSnapshot())

    val raw = cache.getString(WeatherPreferences.SNAPSHOT_KEY)!!
    assertFalse(raw.contains("cityLabel"))
    assertFalse(raw.contains("Curitiba"))
    assertTrue(raw.contains("tempC"))
    // Idempotent: the canonical form is stable across another read.
    val canonical = raw
    prefs.loadSnapshot()
    assertEquals(canonical, cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  // --- Retention --------------------------------------------------------------------

  @Test
  fun `clearSnapshot removes the blob and reports whether it landed`() {
    val cache = MapKeyValueStore()
    val prefs = preferences(cache = cache)
    assertTrue(prefs.saveSnapshot(snapshot()))

    assertTrue(prefs.clearSnapshot())
    assertNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
    assertNull(prefs.loadSnapshot())
  }

  @Test
  fun `a failed clear reports false without throwing`() {
    val cache = MapKeyValueStore()
    val prefs = preferences(cache = cache)
    prefs.saveSnapshot(snapshot())
    cache.failWrites = true

    assertFalse(prefs.clearSnapshot())
    // The blob stays; the repository still stops rendering it.
    assertNotNull(cache.getString(WeatherPreferences.SNAPSHOT_KEY))
  }

  // --- Corruption is per-key --------------------------------------------------------

  @Test
  fun `an unreadable units value falls back to celsius without touching the rest`() {
    val settings =
      MapKeyValueStore(
        mapOf(
          "weather.units" to "KELVIN",
          "weather.auto_refresh_on_open" to false,
        )
      )

    val prefs = preferences(settings)
    assertEquals(TemperatureUnit.CELSIUS, prefs.units)
    assertFalse(prefs.autoRefreshOnOpen)
  }

  @Test
  fun `a corrupt snapshot does not reset the preferences`() {
    val settings = MapKeyValueStore(mapOf("weather.units" to "FAHRENHEIT"))
    val cache = MapKeyValueStore(mapOf(WeatherPreferences.SNAPSHOT_KEY to "not json"))

    val prefs = preferences(settings, cache)

    assertEquals(TemperatureUnit.FAHRENHEIT, prefs.units)
    assertNull(prefs.loadSnapshot())
  }

  // --- Write failures --------------------------------------------------------------

  @Test
  fun `a failed write reports false and does not claim the new value`() {
    val settings = MapKeyValueStore().apply { failWrites = true }
    val prefs = preferences(settings)

    assertFalse(prefs.setUnits(TemperatureUnit.FAHRENHEIT))
    assertEquals(TemperatureUnit.CELSIUS, prefs.units)
    assertEquals(TemperatureUnit.CELSIUS, prefs.state.value.units)

    assertFalse(prefs.setAutoRefreshOnOpen(false))
    assertTrue(prefs.autoRefreshOnOpen)

    assertFalse(prefs.setPromptDismissed(true))
    assertFalse(prefs.promptDismissed)
  }

  @Test
  fun `snapshot write failure is reported but not fatal`() {
    val cache = MapKeyValueStore()
    val prefs = preferences(cache = cache)
    cache.failWrites = true

    assertFalse(prefs.saveSnapshot(snapshot()))
    assertNull(prefs.loadSnapshot())
  }

  /**
   * The exact shape a pre-revision-2 build wrote: a snapshot with the retired
   * reverse-geocoded `cityLabel`. Used by the S-2 migration tests.
   */
  private fun legacySnapshotJson(cityLabel: String): String =
    """{"cityLabel":"$cityLabel","observedAtEpochMillis":1,"tempC":5,"conditionCode":0,
       "highC":6,"lowC":4,"isDay":true,"aqi":null,"locationTimeZone":"UTC"}"""
}
