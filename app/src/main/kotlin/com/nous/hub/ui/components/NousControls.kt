package com.nous.hub.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousFilterActiveBackground
import com.nous.hub.ui.theme.NousFilterActiveBorder
import com.nous.hub.ui.theme.NousFilterActiveText
import com.nous.hub.ui.theme.NousFilterInactiveText
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.accentColor

/**
 * Accent-filled primary action (§3 "Button specs"): 48dp min, 11dp radius,
 * 16dp horizontal padding, `labelLarge` on `onAccent`.
 *
 * Extracted from the inline `HubEmptyState` / calendar "Join meeting" pattern so
 * the three weather states that need a primary CTA share one implementation.
 */
@Composable
fun NousPrimaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val accent = accentColor()
  val onAccent = LocalAccent.current.onAccent
  Box(
    modifier =
      modifier
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .clip(RoundedCornerShape(11.dp))
        // A disabled control has a visible disabled treatment, not just a dead
        // click: TalkBack reads the `disabled` semantics from `clickable`.
        .background(if (enabled) accent else accent.copy(alpha = 0.28f))
        .nousClickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
      color = if (enabled) onAccent else onAccent.copy(alpha = 0.55f),
      // ?9.4: a CTA label wraps to two lines at 200%; it is never ellipsized.
      maxLines = 2,
      softWrap = true,
      textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
  }
}

/**
 * Ripple-free text action (`Not now`, `Update`, `Retry`): 48dp tall target,
 * 12dp horizontal padding, 10sp `OutlineButton`, colour supplied by the caller.
 */
@Composable
fun NousTextAction(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  color: Color = NousTextMuted,
  enabled: Boolean = true,
  /** Adds a distinguishable accessible name where the label is ambiguous ("Update"). */
  contentDescription: String? = null,
) {
  Box(
    modifier =
      modifier
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .nousClickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .then(
          if (contentDescription != null) {
            Modifier.semantics { this.contentDescription = contentDescription }
          } else {
            Modifier
          }
        )
        .padding(horizontal = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      style = NousCardTextStyles.OutlineButton,
      color = color,
      // Same rule as the primary: wrap, never ellipsize, at large font scales.
      maxLines = 2,
      softWrap = true,
      textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
  }
}

/**
 * Fully rounded pill chip shared by the hub filters and the Settings unit picker.
 *
 * The two call sites do **not** share geometry: the prototype's mobile CSS gives
 * the filter row `min-width: 44px; padding: 0 11px` while this slice's unit chips
 * are 48dp / 14dp (§4.2). Callers pass their own [minWidth] and
 * [horizontalPadding] from [HubChipGeometry]; the defaults are the 48/14 pair.
 *
 * [announceSelected] is `true` for the unit pair (radio semantics — TalkBack says
 * "selected") and `false` for the hub's tab chips, whose semantics stay exactly as
 * they were before this slice.
 */
@Composable
fun NousPillChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  role: Role,
  modifier: Modifier = Modifier,
  announceSelected: Boolean = true,
  contentDescription: String? = null,
  leadingIcon: (@Composable () -> Unit)? = null,
  minWidth: Dp = 48.dp,
  horizontalPadding: Dp = 14.dp,
) {
  val shape = RoundedCornerShape(50)
  val interaction = remember { MutableInteractionSource() }
  val selection =
    if (announceSelected) {
      Modifier.selectable(
        selected = selected,
        interactionSource = interaction,
        indication = null,
        role = role,
        onClick = onClick,
      )
    } else {
      Modifier.nousClickable(role = role, onClick = onClick)
    }
  val description = if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier
  Row(
    modifier =
      modifier
        .defaultMinSize(minWidth = minWidth, minHeight = 48.dp)
        .background(if (selected) NousFilterActiveBackground else Color.Transparent, shape)
        .border(
          width = 1.dp,
          color = if (selected) NousFilterActiveBorder else Color.Transparent,
          shape = shape,
        )
        .clip(shape)
        .then(selection)
        .then(description)
        .padding(horizontal = horizontalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    leadingIcon?.invoke()
    Text(
      text = label,
      style = NousCardTextStyles.FilterChip,
      color = if (selected) NousFilterActiveText else NousFilterInactiveText,
    )
  }
}
