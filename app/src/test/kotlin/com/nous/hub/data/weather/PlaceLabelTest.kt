package com.nous.hub.data.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Sanitiser + role selection (`weather-place-label-rev4.md` §3.1–§3.2, narrowed to
 * two roles by `weather-place-label-rev5.md` §3.1).
 *
 * The sanitizer is total: every input either becomes one clean, verbatim name or
 * `null` → `YOUR AREA`. It runs once, when the snapshot is built, so the persisted
 * and rendered values are the same string.
 */
class PlaceLabelTest {

  // --- Resolution: city → locality, and nothing else --------------------------------

  @Test
  fun `city wins over locality`() {
    assertEquals("São Paulo", resolvePlaceLabel(city = "São Paulo", locality = "Pinheiros"))
  }

  @Test
  fun `locality is used when the city is absent`() {
    assertEquals("Pinheiros", resolvePlaceLabel(city = null, locality = "Pinheiros"))
  }

  @Test
  fun `a city that sanitises to null falls through to the locality`() {
    assertEquals("Pinheiros", resolvePlaceLabel(city = "12345", locality = "Pinheiros"))
  }

  @Test
  fun `both roles absent is no place at all`() {
    assertNull(resolvePlaceLabel(city = null, locality = null))
    assertNull(resolvePlaceLabel(city = " ", locality = ""))
  }

  @Test
  fun `roles are never concatenated`() {
    val resolved = resolvePlaceLabel(city = "São Paulo", locality = "Pinheiros")
    assertEquals("São Paulo", resolved)
    assertEquals(false, resolved!!.contains("Pinheiros"))
  }

  // --- Sanitizer --------------------------------------------------------------------

  @Test
  fun `null and blank are rejected`() {
    assertNull(resolvePlaceLabel(null))
    assertNull(resolvePlaceLabel(""))
    assertNull(resolvePlaceLabel("   "))
    assertNull(resolvePlaceLabel("\u00A0\u2007\u202F\u3000"))
  }

  @Test
  fun `whitespace runs collapse to a single space and the result is trimmed`() {
    assertEquals("São Paulo", resolvePlaceLabel("  São\u00A0\u00A0Paulo \t"))
    assertEquals("St. John's", resolvePlaceLabel(" St.  John's "))
    assertEquals("a b", resolvePlaceLabel("a\u202Fb"))
    assertEquals("a b", resolvePlaceLabel("a\u3000b"))
  }

  @Test
  fun `NFC normalisation composes decomposed input`() {
    // "Sa" + combining tilde + "o Paulo" must come back as the precomposed form.
    assertEquals("São Paulo", resolvePlaceLabel("Sa\u0303o Paulo"))
  }

  @Test
  fun `controls zero-width and bidi characters are stripped`() {
    // Stripped, not replaced by a space (rev 4 §3.2 step 3 runs before the
    // whitespace collapse), so a control between two words joins them.
    assertEquals("SãoPaulo", resolvePlaceLabel("São\u0000Paulo"))
    assertEquals("SãoPaulo", resolvePlaceLabel("São\u200BPaulo"))
    assertEquals("SãoPaulo", resolvePlaceLabel("São\u202EPaulo"))
    assertEquals("SãoPaulo", resolvePlaceLabel("São\u2066Paulo"))
    assertEquals("SãoPaulo", resolvePlaceLabel("São\u0085Paulo"))
    // A leading BOM disappears without eating the space that follows it.
    assertEquals("São Paulo", resolvePlaceLabel("\uFEFFSão Paulo"))
  }

  @Test
  fun `letterless values are rejected`() {
    assertNull(resolvePlaceLabel("12345"))
    assertNull(resolvePlaceLabel("---"))
    assertNull(resolvePlaceLabel("42 7"))
  }

  @Test
  fun `the sixty-four code point cap is inclusive`() {
    val sixtyFour = "a".repeat(64)
    val sixtyFive = "a".repeat(65)

    assertEquals(sixtyFour, resolvePlaceLabel(sixtyFour))
    assertNull(resolvePlaceLabel(sixtyFive))
  }

  @Test
  fun `the cap counts code points not UTF-16 units`() {
    // 1 letter + 63 emoji = 64 code points but 127 UTF-16 units: it must pass,
    // which proves the boundary is measured in code points.
    val sixtyFourCodePoints = "a" + "\uD83D\uDE00".repeat(63)
    assertEquals(64, sixtyFourCodePoints.codePointCount(0, sixtyFourCodePoints.length))
    assertEquals(sixtyFourCodePoints, resolvePlaceLabel(sixtyFourCodePoints))

    val sixtyFiveCodePoints = sixtyFourCodePoints + "\uD83D\uDE00"
    assertNull(resolvePlaceLabel(sixtyFiveCodePoints))
  }

  @Test
  fun `placeholder values name nothing`() {
    for (placeholder in listOf("null", "N/A", "na", "Unknown", "undefined", "-", "—", ".")) {
      assertNull("placeholder \"$placeholder\" must be rejected", resolvePlaceLabel(placeholder))
    }
  }

  @Test
  fun `real names are returned verbatim`() {
    val names = listOf("São Paulo", "Zürich", "東京", "St. John's", "O'Brien", "Zuid-Beijerland")
    for (name in names) {
      assertEquals(name, resolvePlaceLabel(name))
    }
  }

  @Test
  fun `no case folding no transliteration and no language guessing`() {
    assertEquals("İSTANBUL", resolvePlaceLabel("İSTANBUL"))
    assertEquals("istanbul", resolvePlaceLabel("istanbul"))
    assertEquals("München", resolvePlaceLabel("München"))
  }
}
