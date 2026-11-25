package com.nous.hub.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii ported from `index.css`.
 *
 * Material slot mapping (radius values are verbatim from the CSS rules named
 * in each comment):
 */
val NousShapes: Shapes =
  Shapes(
    // .soon-pill 6px / .topic-pill 5px / badges 4-6px
    extraSmall = RoundedCornerShape(6.dp),
    // .primary-button / .outline-button / .email-preview-ish small controls 11px
    small = RoundedCornerShape(11.dp),
    // .daily-brief 14-16px / .detail-inset 15px / .info-banner 12px
    medium = RoundedCornerShape(14.dp),
    // .search-box 19px
    large = RoundedCornerShape(19.dp),
    // .widget / .service-card 23px
    extraLarge = RoundedCornerShape(23.dp),
  )

/**
 * Explicit radii for components that need the exact CSS value rather than the
 * nearest Material slot.
 */
object NousRadius {
  /** `.settings-panel` 24px. */
  val Panel = 24.dp

  /** `.detail-dialog` 29px desktop / 26px mobile — mobile is the ported pattern. */
  val Dialog = 26.dp

  /** `.toast` 13px. */
  val Toast = 13.dp

  /** Filter pills — fully rounded (`.filter-tabs button` radius 30px on 33px height). */
  val Pill = 50.dp

  /** `.mobile-nav button > span` active icon pill (radius 20px on 31px height). */
  val NavPill = 20.dp

  /** `.outline-button` 11px. */
  val Button = 11.dp
}
