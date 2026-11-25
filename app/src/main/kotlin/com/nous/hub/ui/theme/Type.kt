package com.nous.hub.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nous.hub.R

/**
 * Typography ported from the prototype (`index.css` mobile breakpoint,
 * which is the pattern this Android app targets).
 *
 * - Body font: **DM Sans** (downloaded from Google Fonts, OFL license, bundled
 *   as TTFs in `res/font/`). Weights: 400 / 500 / 600.
 * - Headings font: **Manrope**, always weight 500 (per `h1`, `.widget h2`,
 *   `.service-card h2`, `.detail-dialog h2` in the CSS).
 * - The wordmark uses Manrope 800 (`.wordmark font-weight: 800`).
 *
 * Font sizes/letter-spacing mirror the CSS pixel values (1px web = 1dp here).
 */

val DMSans: FontFamily = FontFamily(
  Font(R.font.dmsans_regular, FontWeight.Normal),
  Font(R.font.dmsans_medium, FontWeight.Medium),
  Font(R.font.dmsans_semibold, FontWeight.SemiBold),
)

val Manrope: FontFamily = FontFamily(
  Font(R.font.manrope_medium, FontWeight.Medium),
  Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

val Typography: Typography =
  Typography(
    // h1 — Manrope 500, mobile 29px, ls -1.3px, lh 1.35 (CSS .greeting h1)
    titleLarge =
      TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 29.sp,
        lineHeight = 39.sp,
        letterSpacing = (-1.3).sp,
      ),
    // Card titles — Manrope 500, 24px, ls -0.85px, lh 1.3 (CSS .widget h2)
    titleMedium =
      TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.85).sp,
      ),
    // Track title inside the Spotify card — Manrope 500, 20px, ls -0.6px
    titleSmall =
      TextStyle(
        fontFamily = Manrope,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.6).sp,
      ),
    // Page intro / greeting paragraph — DM Sans 400, 12-13px (CSS .page-intro)
    bodyLarge =
      TextStyle(
        fontFamily = DMSans,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
      ),
    // General body copy — DM Sans 400, 12px
    bodyMedium =
      TextStyle(
        fontFamily = DMSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 20.sp,
      ),
    bodySmall =
      TextStyle(
        fontFamily = DMSans,
        fontWeight = FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 17.sp,
      ),
    // Primary button — DM Sans 650 (≈600), 12px mobile (CSS .primary-button)
    labelLarge =
      TextStyle(
        fontFamily = DMSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
      ),
    // Bottom nav labels — DM Sans, 9px; active weight 600 (CSS .mobile-nav)
    labelMedium =
      TextStyle(
        fontFamily = DMSans,
        fontWeight = FontWeight.Normal,
        fontSize = 9.sp,
        lineHeight = 12.sp,
      ),
    // Eyebrows / uppercase micro labels — DM Sans 550 (≈500), ls 1.3px
    labelSmall =
      TextStyle(
        fontFamily = DMSans,
        fontWeight = FontWeight.Medium,
        fontSize = 8.sp,
        lineHeight = 13.sp,
        letterSpacing = 1.3.sp,
      ),
  )

/** Extra named styles that don't map onto Material slots. */
object NousTextStyles {
  /** `.wordmark` — Manrope 800, 26px mobile, ls 2px. */
  val Wordmark =
    TextStyle(
      fontFamily = Manrope,
      fontWeight = FontWeight.ExtraBold,
      fontSize = 26.sp,
      letterSpacing = 2.sp,
    )

  /** `.workspace-label` — DM Sans 600, 8px, ls 1.55px (the header subtitle). */
  val WorkspaceLabel =
    TextStyle(
      fontFamily = DMSans,
      fontWeight = FontWeight.SemiBold,
      fontSize = 8.sp,
      lineHeight = 10.sp,
      letterSpacing = 1.55.sp,
    )

  /** Breadcrumb-style muted line (CSS .breadcrumb strong, 9px). */
  val Breadcrumb =
    TextStyle(
      fontFamily = DMSans,
      fontWeight = FontWeight.Normal,
      fontSize = 9.sp,
      lineHeight = 12.sp,
    )

  /** `.mobile-nav .mobile-active` — 9px, weight 600, accent-tinted at call site. */
  val NavLabelActive =
    TextStyle(
      fontFamily = DMSans,
      fontWeight = FontWeight.SemiBold,
      fontSize = 9.sp,
      lineHeight = 12.sp,
    )

  /** `.topbar-avatar` (mobile) — 9px, weight 700. */
  val TopbarAvatar =
    TextStyle(
      fontFamily = DMSans,
      fontWeight = FontWeight.Bold,
      fontSize = 9.sp,
      lineHeight = 12.sp,
    )
}
