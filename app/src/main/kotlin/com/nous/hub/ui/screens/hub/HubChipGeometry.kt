package com.nous.hub.ui.screens.hub

import androidx.compose.ui.unit.dp

/**
 * Pill-chip geometry, taken from the prototype's own CSS rather than from taste.
 *
 * The weather slice briefly routed the hub filters through the shared
 * `NousPillChip` with one geometry for everything, which silently restyled the
 * filter row. The prototype has **two** mobile rules:
 *
 * ```
 * @media (max-width: 760px) {
 *   .filter-tabs button, ... { min-width: 48px; min-height: 48px; }
 *   .filter-tabs button { min-width: 44px; padding: 0 11px; }   ← filters only
 * }
 * ```
 *
 * So the hub filters keep 44dp / 11dp while the weather unit chips (a new control,
 * specified in §4.2) use 48dp / 14dp. Both remain 48dp tall.
 */
internal object HubChipGeometry {

  /** `.filter-tabs button` at ≤760px: `min-width: 44px; padding: 0 11px`. */
  val FilterMinWidth = 44.dp
  val FilterHorizontalPadding = 11.dp

  /** §4.2 units chips: `defaultMinSize(minHeight = 48.dp, minWidth = 48.dp)`, 14dp. */
  val UnitMinWidth = 48.dp
  val UnitHorizontalPadding = 14.dp
}
