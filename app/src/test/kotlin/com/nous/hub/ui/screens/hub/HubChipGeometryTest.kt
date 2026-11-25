package com.nous.hub.ui.screens.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Design QA F-2: the hub's existing filter chips must keep the prototype's own
 * mobile geometry, and the weather unit chips keep the 48/14 pair the slice
 * specifies. The two values are asserted against the prototype CSS itself, so a
 * future "unify the chip" refactor fails here instead of in a design review.
 */
class HubChipGeometryTest {

  private fun repoFile(relative: String): File? =
    listOf(File(relative), File("../$relative"))
      .firstOrNull { it.exists() }

  @Test
  fun `filter chips are 44dp wide with 11dp horizontal padding`() {
    assertEquals(44f, HubChipGeometry.FilterMinWidth.value)
    assertEquals(11f, HubChipGeometry.FilterHorizontalPadding.value)
  }

  @Test
  fun `weather unit chips keep the 48dp and 14dp pair`() {
    assertEquals(48f, HubChipGeometry.UnitMinWidth.value)
    assertEquals(14f, HubChipGeometry.UnitHorizontalPadding.value)
  }

  @Test
  fun `the values still match the prototype's mobile css`() {
    val css =
      repoFile("design/figma/Design-NOUS-Android-Hub/src/index.css")
        ?: error("Cannot locate the prototype index.css from ${File(".").absolutePath}")

    // The mobile override that applies to `.filter-tabs button` on a phone:
    //   min-width: 44px; padding: 0 11px;
    val mobileRule =
      Regex("""\.filter-tabs button\s*\{[^}]*min-width:\s*44px[^}]*padding:\s*0 11px[^}]*}""")
        .find(css.readText())

    assertTrue("prototype mobile filter-chip rule changed or disappeared", mobileRule != null)
  }
}
