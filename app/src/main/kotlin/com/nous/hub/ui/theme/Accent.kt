package com.nous.hub.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The NOUS accent color is MUTABLE at runtime — the prototype exposes a
 * user-selectable accent (Settings → "Your color, your calm.", wired up in a
 * later phase) and every accent-tinted surface must retint together.
 *
 * The four options are copied verbatim from `App.tsx` / `index.css`:
 * `["#c3f0d4", "#d5c8f4", "#bddbfa", "#f3c9ac"]`, default mint.
 *
 * Mechanism (double-layered, as the prototype does):
 * 1. **StateFlow-driven**: [com.nous.hub.data.settings.AppearanceRepository]
 *    holds the selection as a `StateFlow<AccentOption>`; the app theme
 *    recomposes when it changes. The Settings picker calls `setAccent`.
 * 2. **Composition local**: [LocalAccent] exposes the current option (and
 *    [accentColor] the raw color) to any composable that needs to tint
 *    directly, mirroring the prototype's `var(--accent)` CSS custom property.
 *
 * `onAccent` is the dark text color placed ON accent-filled surfaces.
 * For MINT the prototype hardcodes `#24382b` (`.primary-button` color) —
 * the other three are not specified in the prototype; tone-matched dark
 * complements are used (a deliberate, documented adaptation).
 */
enum class AccentOption(
  val swatch: Color,
  val onAccent: Color,
  val label: String,
) {
  MINT(Color(0xFFC3F0D4), Color(0xFF24382B), "Mint"), // default — CSS --accent
  LAVENDER(Color(0xFFD5C8F4), Color(0xFF383150), "Lavender"),
  BLUE(Color(0xFFBDDBFA), Color(0xFF2B3E52), "Blue"),
  PEACH(Color(0xFFF3C9AC), Color(0xFF4A382A), "Peach");

  companion object {
    /** The prototype's default: mint. */
    val DEFAULT: AccentOption = MINT

    /** All selectable options, in prototype order. */
    val ALL: List<AccentOption> = entries.toList()
  }
}

/** Current accent option — the Compose equivalent of CSS `var(--accent)`. */
val LocalAccent = staticCompositionLocalOf { AccentOption.DEFAULT }

/**
 * Convenience accessor for the accent color itself (the equivalent of reading
 * `var(--accent)` for a tint).
 */
@Composable
fun accentColor(): Color = LocalAccent.current.swatch
