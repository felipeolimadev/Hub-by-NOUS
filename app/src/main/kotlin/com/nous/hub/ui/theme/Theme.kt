package com.nous.hub.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

/**
 * NOUS is dark-only — the prototype has no light mode, so [NousTheme] never
 * reacts to the system theme.
 *
 * The mutable accent (see [AccentOption]) flows in from
 * [com.nous.hub.data.settings.AppearanceRepository] and drives:
 *  - `colorScheme.primary` / `onPrimary` (accent-filled surfaces), and
 *  - the [LocalAccent] composition local for direct `var(--accent)`-style
 *    tinting (logo mark, nav highlight, wordmark dot…).
 */
@Composable
fun NousTheme(
  accent: AccentOption = AccentOption.DEFAULT,
  content: @Composable () -> Unit,
) {
  val accentColor = accent.swatch
  val colorScheme =
    darkColorScheme(
      // Accent — mutable
      primary = accentColor,
      onPrimary = accent.onAccent,
      primaryContainer = accentColor.copy(alpha = 0.10f),
      onPrimaryContainer = accentColor,
      // Core tokens from index.css
      background = NousBackground,
      onBackground = NousTextPrimary,
      surface = NousSurface,
      onSurface = NousTextPrimary,
      onSurfaceVariant = NousTextMuted,
      outline = NousBorder,
      outlineVariant = NousBorder,
      // Elevated dark containers used by the prototype's darker surfaces
      surfaceContainerLowest = NousSidebarBackground, // #101217
      surfaceContainerLow = NousNavBackground, // #14191f
      surfaceContainer = Color(0xFF1A2028), // .search-box background
      surfaceContainerHigh = Color(0xFF252A33), // .toggle background
      surfaceContainerHighest = Color(0xFF2E343D), // .avatar.extra background
      secondary = accentColor,
      onSecondary = accent.onAccent,
      tertiary = accentColor,
      onTertiary = accent.onAccent,
    )

  CompositionLocalProvider(LocalAccent provides accent) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = NousShapes,
      content = content,
    )
  }
}
