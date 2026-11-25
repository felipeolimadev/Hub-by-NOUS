package com.nous.hub.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Guards the design tokens against drift: every value here is copied from
 * the prototype's `src/index.css` / `App.tsx` and must not change without a
 * corresponding change in the prototype (fidelity is the acceptance bar).
 */
class ThemeTokensTest {

  @Test
  fun `core colors match index-css`() {
    assertEquals(Color(0xFF0C0E12), NousBackground) // :root background
    assertEquals(Color(0xFF161A22), NousSurface) // --surface
    assertEquals(Color(0xFFEDF0F3), NousTextPrimary) // :root color
    assertEquals(Color(0xFF8A8E9A), NousTextMuted) // --muted
    assertEquals(Color(0xFF2C313C), NousBorder) // --border
  }

  @Test
  fun `accent options match the prototype picker`() {
    // App.tsx: ["#c3f0d4", "#d5c8f4", "#bddbfa", "#f3c9ac"]
    assertEquals(Color(0xFFC3F0D4), AccentOption.MINT.swatch)
    assertEquals(Color(0xFFD5C8F4), AccentOption.LAVENDER.swatch)
    assertEquals(Color(0xFFBDDBFA), AccentOption.BLUE.swatch)
    assertEquals(Color(0xFFF3C9AC), AccentOption.PEACH.swatch)
  }

  @Test
  fun `default accent is mint and options keep prototype order`() {
    assertEquals(AccentOption.MINT, AccentOption.DEFAULT)
    assertEquals(
      listOf(AccentOption.MINT, AccentOption.LAVENDER, AccentOption.BLUE, AccentOption.PEACH),
      AccentOption.ALL,
    )
  }

  @Test
  fun `mint onAccent matches primary-button text color`() {
    // CSS .primary-button { color: #24382b }
    assertEquals(Color(0xFF24382B), AccentOption.MINT.onAccent)
  }
}
