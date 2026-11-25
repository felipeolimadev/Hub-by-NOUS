package com.nous.hub.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Data-minimisation contract, verified on the shipped files rather than by reading
 * the code (persistence-and-data-contract.md §4.3, §6):
 *
 *  - the snapshot's preference file is excluded from cloud backup and device
 *    transfer, and both rules files are wired in the manifest;
 *  - the stock "sample rules" placeholders are gone — an empty rules file means
 *    "back everything", which is exactly how the privacy bug survived review;
 *  - coarse location only: no fine, no background permission;
 *  - reverse geocoding exists exactly once and is named: no `Geocoder`, one host.
 */
class BackupContractTest {

  private fun moduleFile(relative: String): File {
    val candidates = listOf(File(relative), File("app/$relative"))
    return candidates.firstOrNull { it.exists() }
      ?: error("Cannot locate $relative (working dir: ${File(".").absolutePath})")
  }

  private val manifest by lazy { moduleFile("src/main/AndroidManifest.xml").readText() }
  private val backupRules by lazy { moduleFile("src/main/res/xml/backup_rules.xml").readText() }
  private val extractionRules by lazy { moduleFile("src/main/res/xml/data_extraction_rules.xml").readText() }

  @Test
  fun `the manifest declares coarse location only`() {
    assertTrue(manifest.contains("android.permission.ACCESS_COARSE_LOCATION"))
    assertFalse(manifest.contains("android.permission.ACCESS_FINE_LOCATION"))
    assertFalse(manifest.contains("android.permission.ACCESS_BACKGROUND_LOCATION"))
  }

  @Test
  fun `both backup rules files are wired in the manifest`() {
    assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
    assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
    assertTrue(manifest.contains("android:allowBackup=\"true\""))
  }

  @Test
  fun `the weather snapshot is excluded from cloud backup on every API level`() {
    val exclude = "<exclude domain=\"sharedpref\" path=\"nous_weather_cache.xml\""

    assertTrue(backupRules.contains(exclude))
    assertTrue(extractionRules.contains(exclude))
    // 31+: cloud must not carry it; transfer is excluded too (stricter, allowed).
    assertTrue(extractionRules.contains("<cloud-backup>"))
    assertTrue(extractionRules.contains("<device-transfer>"))
  }

  @Test
  fun `the stock sample placeholders are gone`() {
    assertFalse(backupRules.contains("Sample backup rules", ignoreCase = true))
    assertFalse(extractionRules.contains("Sample data extraction rules", ignoreCase = true))
    assertFalse(backupRules.contains("<include domain=\"sharedpref\" path=\".\"/>"))
    assertFalse(extractionRules.contains("TODO"))
  }

  @Test
  fun `preferences are not excluded from backup`() {
    // Comments mention the file name on purpose; what matters is that no
    // <exclude> targets it.
    val exclusion = "<exclude domain=\"sharedpref\" path=\"nous_settings.xml\""

    assertFalse(backupRules.contains(exclusion))
    assertFalse(extractionRules.contains(exclusion))
  }

  @Test
  fun `no Geocoder and exactly one reverse-geocode host`() {
    // Revision 5: one named reverse geocoder is permitted, so the old "no geocoding
    // at all" guard is inverted rather than deleted. What is still forbidden is the
    // platform `Geocoder` and a second lookup host.
    val sources = moduleFile("src/main/kotlin")
    val kotlinFiles = sources.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    val geocoderOffenders = kotlinFiles.filter { it.readText().contains("Geocoder") }.map { it.path }
    assertTrue("Geocoder still referenced in: $geocoderOffenders", geocoderOffenders.isEmpty())

    val hostFiles =
      kotlinFiles
        .filter { it.readText().contains("bigdatacloud.net") }
        .map { it.name }
        .distinct()
    assertEquals(
      "the reverse-geocode host must exist in PlaceLookup.kt only",
      listOf("PlaceLookup.kt"),
      hostFiles,
    )
  }

  @Test
  fun `the weather sources name no unverified response field`() {
    // weather-place-label-rev5.md §3.1/§3.5: only city, locality and lookupSource
    // may be read. A guessed field name is exactly what rev 4 forbade, so the guard
    // is a source scan rather than a convention.
    val sources = moduleFile("src/main/kotlin/com/nous/hub/data/weather")
    val forbidden = listOf("principalSubdivision", "countryName", "district", "localityInfo")

    val offenders =
      sources.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .filter { file ->
          val text = file.readText()
          forbidden.any { text.contains(it) }
        }
        .map { it.name }
        .toList()

    assertTrue("unverified response fields referenced in: $offenders", offenders.isEmpty())
  }

  @Test
  fun `coordinates are not read from anywhere except the approved sources`() {
    // A guard against a future feature quietly persisting a fix: only the location
    // files, the provider adapters and the repository may mention latitude.
    val sources = moduleFile("src/main/kotlin")
    val offenders =
      sources.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .filter { file -> file.readText().contains("latitude") }
        .map { it.name }
        .toSet()

    assertTrue(
      "Unexpected latitude references in: $offenders",
      offenders.all {
        it in
          setOf(
            "LocationSource.kt",
            "WeatherModels.kt",
            "WeatherRepository.kt",
            "WeatherService.kt",
            "PlaceLookup.kt",
          )
      },
    )
  }
}
