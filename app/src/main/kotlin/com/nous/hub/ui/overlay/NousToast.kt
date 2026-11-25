package com.nous.hub.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.dp
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousToastBackground
import com.nous.hub.ui.theme.NousToastBorder
import com.nous.hub.ui.theme.NousToastText

/**
 * The prototype's `.toast` — the light-mint status pill: a check icon, the
 * message, and a dismiss button. Slides in from 15px below over 300ms
 * (keyframes `toast-in`) and slides out on dismiss.
 *
 * The caller hosts it above the bottom navigation (CSS mobile: fixed at
 * `bottom: 94px`, i.e. 15px above the 79px nav).
 */
@Composable
fun NousToast(
  message: String,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = message.isNotEmpty(),
    enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 2 },
    exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
    modifier = modifier,
  ) {
    Row(
      modifier =
        Modifier.clip(RoundedCornerShape(13.dp))
          .background(NousToastBackground)
          .border(1.dp, NousToastBorder, RoundedCornerShape(13.dp))
          .padding(horizontal = 17.dp, vertical = 15.dp)
          .semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = message
          },
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        NousIcons.Check,
        contentDescription = null,
        tint = NousToastText,
        modifier = Modifier.size(18.dp),
      )
      Text(text = message, style = NousCardTextStyles.ToastMessage, color = NousToastText)
      Icon(
        NousIcons.Close,
        contentDescription = "Dismiss message",
        tint = NousToastText,
        modifier =
          Modifier.padding(start = 10.dp)
            .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
            .nousClickable(onClick = onDismiss)
            .graphicsLayer { scaleX = 16f / 24f; scaleY = 16f / 24f }
            .padding(4.dp),
      )
    }
  }
}
