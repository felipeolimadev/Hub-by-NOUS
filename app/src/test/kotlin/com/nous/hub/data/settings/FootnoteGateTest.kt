package com.nous.hub.data.settings

import com.nous.hub.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * E-1 honesty gate (spec §4.5, persistence-and-data-contract.md §5).
 *
 * These tests are the guard rail the first implementation lacked: they fail if the
 * final sentence is selected without recorded device evidence, and they fail if the
 * pending sentence claims a persisted preference resets. They verify the shipped
 * resource text from `strings.xml`, not a copy in code.
 */
class FootnoteGateTest {

  private fun moduleFile(relative: String): File {
    val candidates = listOf(File(relative), File("app/$relative"))
    return candidates.firstOrNull { it.exists() }
      ?: error("Cannot locate $relative (working dir: ${File(".").absolutePath})")
  }

  private val strings by lazy { moduleFile("src/main/res/values/strings.xml").readText() }

  private fun stringValue(key: String): String {
    val match = Regex("""<string name="$key">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).find(strings)
      ?: error("string/$key is missing from strings.xml")
    return match.groupValues[1]
  }

  @Test
  fun `the final footnote stays gated until the device sweep is recorded`() {
    assertFalse(
      "Flip this only with a recorded P-1…P-7 force-stop run " +
        "(docs/verification/preferences-force-stop-sweep.md).",
      FootnoteGate.ALL_PREFERENCES_VERIFIED_ON_DEVICE,
    )
    assertEquals(R.string.settings_footnote_pending, FootnoteGate.footnoteRes())
  }

  @Test
  fun `both variants exist so the gate has a real choice`() {
    assertTrue(strings.contains("name=\"settings_footnote\""))
    assertTrue(strings.contains("name=\"settings_footnote_pending\""))
    assertTrue(
      stringValue("settings_footnote").startsWith("Preferences are saved on this device."),
    )
  }

  @Test
  fun `the pending footnote claims weather persistence and no reset list`() {
    val pending = stringValue("settings_footnote_pending")

    // Design owner's correction: only the weather claim ships while the sweep has
    // not run. P-4…P-7 do persist, so naming them as resetting is a false claim.
    assertEquals(
      "Weather settings are saved on this device. Other hub cards still show sample content.",
      pending,
    )
    listOf("color", "haptics", "layout", "tasks", "saved moments", "reset").forEach { claim ->
      assertFalse(
        "pending footnote must not claim '$claim' (P-4…P-7 persist): $pending",
        pending.contains(claim, ignoreCase = true),
      )
    }
    // The mock-card sentence stays true and stays attached.
    assertTrue(pending.contains("Other hub cards still show sample content."))
    // The final sentence must not be smuggled in through the pending variant.
    assertFalse(pending.contains("Preferences are saved on this device."))
  }
}
