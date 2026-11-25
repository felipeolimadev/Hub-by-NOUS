package com.nous.hub.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousToggleOffBackground
import com.nous.hub.ui.theme.NousToggleOffBorder
import com.nous.hub.ui.theme.NousToggleThumb

/**
 * The prototype's `.toggle` — 46×28 (mobile), pill track, 20dp thumb that
 * slides 16dp. ON: accent track + accent border (thumb uses the accent's
 * dark complement, per `.toggle-on > span background #35473c`).
 * Ripple-free like every prototype control.
 *
 * The visual stays 46×28, but the touch target is 48×48 (UI spec §9.1): the
 * wrapper is `defaultMinSize(48.dp)` and centers the track, so the track's own
 * pixels and the row rhythm are unchanged.
 *
 * [`toggleable`] (rather than a bare clickable) is what makes TalkBack announce
 * "on"/"off" with a switch role instead of an unnamed button (§9.3, §9.1).
 */
@Composable
fun NousToggle(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = LocalAccent.current
  val thumbOffset by
    animateDpAsState(
      targetValue = if (checked) 19.dp else 3.dp,
      animationSpec = tween(durationMillis = 250),
      label = "toggle-thumb",
    )
  Box(
    modifier =
      modifier
        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .toggleable(
          value = checked,
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          role = Role.Switch,
        ) { onCheckedChange(it) },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.size(width = 46.dp, height = 28.dp)
          .clip(CircleShape)
          .background(if (checked) accent.swatch else NousToggleOffBackground)
          .border(1.dp, if (checked) accent.swatch else NousToggleOffBorder, CircleShape),
    ) {
      Box(
        modifier =
          Modifier.align(Alignment.CenterStart)
            .size(20.dp)
            .offset(x = thumbOffset)
            .background(if (checked) accent.onAccent else NousToggleThumb, CircleShape),
      )
    }
  }
}
