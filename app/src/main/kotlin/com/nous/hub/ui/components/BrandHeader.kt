package com.nous.hub.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.NousBackground
import com.nous.hub.ui.theme.NousHeaderDivider
import com.nous.hub.ui.theme.NousPageIntro
import com.nous.hub.ui.theme.NousProfileAvatarBackground
import com.nous.hub.ui.theme.NousProfileAvatarText
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.NousTextStyles
import com.nous.hub.ui.theme.NousTopbarIcon
import com.nous.hub.ui.theme.NousWorkspaceLabel
import com.nous.hub.ui.theme.accentColor

/**
 * The NOUS brand header — the mobile port of the prototype's sidebar wordmark
 * (`.wordmark` + `.workspace-label`) combined with the topbar's context line
 * ("The daily overview" — CSS `.breadcrumb strong`) and, on the right, the
 * topbar's notification bell and JD avatar (`.topbar-actions`).
 *
 * ```
 * ┌──────────────────────────────────────────────┐
 * │ ╱╱  NOUS.      The daily overview    🔔  (JD) │
 * │ ╱╱  PERSONAL OS V. 1.0                        │
 * ├──────────────────────────────────────────────┤  ← 1dp divider #252831
 * ```
 *
 * [onOpenNotifications] / [onOpenProfile] attach the two modal affordances;
 * [onOpenAppLog] pushes the in-app log viewer; leaving any of them null keeps the
 * Phase 2 header for screens that don't need them (used by tests/preview).
 */
@Composable
fun BrandHeader(
  contextTitle: String,
  modifier: Modifier = Modifier,
  onOpenNotifications: (() -> Unit)? = null,
  onOpenProfile: (() -> Unit)? = null,
  onOpenAppLog: (() -> Unit)? = null,
) {
  Column(modifier = modifier.fillMaxWidth().background(NousBackground)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 20.dp).height(75.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
          LogoMark()
          // ".wordmark" — the trailing dot is accent-tinted (.wordmark-dot)
          Text(
            text = "NOUS",
            style = NousTextStyles.Wordmark,
            color = NousTextPrimary,
          )
          Text(
            text = ".",
            style = NousTextStyles.Wordmark,
            color = accentColor(),
          )
        }
        Text(
          text = "PERSONAL OS V. 1.0",
          style = NousTextStyles.WorkspaceLabel,
          color = NousWorkspaceLabel,
          modifier = Modifier.padding(start = 16.dp, top = 2.dp),
        )
      }
      Text(
        text = contextTitle,
        style = NousTextStyles.Breadcrumb,
        color = NousPageIntro,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
        modifier = Modifier.weight(1f),
      )
      if (onOpenAppLog != null) {
        AppLogButton(onClick = onOpenAppLog)
      }
      if (onOpenNotifications != null) {
        NotificationBellButton(onClick = onOpenNotifications)
      }
      if (onOpenProfile != null) {
        TopbarAvatarButton(onClick = onOpenProfile)
      }
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(NousHeaderDivider))
  }
}

/**
 * `.notification-button` (mobile) — the mobile CSS bumps every topbar
 * button to a 48dp minimum target; the 4dp accent dot sits at its top-right,
 * ringed by the app background (`box-shadow: 0 0 0 2px #0c0e12`).
 */
@Composable
private fun NotificationBellButton(onClick: () -> Unit) {
  Box(
    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).nousClickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      NousIcons.Bell,
      contentDescription = "Notifications",
      tint = NousTopbarIcon,
      modifier = Modifier.size(20.dp),
    )
    Box(
      modifier =
        Modifier.align(Alignment.TopEnd)
          .padding(top = 4.dp, end = 5.dp)
          .drawBehind { drawCircle(color = NousBackground, radius = 3.dp.toPx()) }
          .size(4.dp)
          .background(accentColor(), CircleShape)
    )
  }
}

/**
 * The app-log affordance, next to the bell. Same 48dp topbar target as every
 * other header action; the document icon opens the in-app log viewer so the
 * user can copy/share the full log without a PC.
 */
@Composable
private fun AppLogButton(onClick: () -> Unit) {
  Box(
    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).nousClickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      NousIcons.Log,
      contentDescription = "App log",
      tint = NousTopbarIcon,
      modifier = Modifier.size(20.dp),
    )
  }
}

/** `.topbar-avatar` (mobile) — the 30px JD disc. */
@Composable
private fun TopbarAvatarButton(onClick: () -> Unit) {
  Box(
    modifier =
      Modifier.size(30.dp).background(NousProfileAvatarBackground, CircleShape).nousClickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = "JD",
      style = NousTextStyles.TopbarAvatar,
      color = NousProfileAvatarText,
    )
  }
}

/**
 * The skewed 3-bar NOUS logo mark — CSS `.logo-mark`: a 27×29 container with
 * `transform: skewY(-20deg)` holding three bars (width 5, heights 24/15/24,
 * gap 4, corner radius 4) filled with `var(--accent)`.
 *
 * `skewY(-20deg)` leans each bar so its top is raised toward the right; for
 * 5dp-wide bars this is exactly reproduced by rotating each bar 20° clockwise
 * about its own center.
 */
@Composable
private fun LogoMark() {
  val accent = accentColor()
  Canvas(modifier = Modifier.size(width = 27.dp, height = 29.dp).padding(end = 11.dp)) {
    val barWidth = 5.dp.toPx()
    val gap = 4.dp.toPx()
    val radius = 4.dp.toPx()
    val heights = listOf(24.dp.toPx(), 15.dp.toPx(), 24.dp.toPx())
    val totalWidth = heights.size * barWidth + (heights.size - 1) * gap
    var x = (size.width - totalWidth) / 2f
    val centerY = size.height / 2f
    heights.forEach { barHeight ->
      rotate(degrees = 20f, pivot = Offset(x + barWidth / 2f, centerY)) {
        drawRoundRect(
          color = accent,
          topLeft = Offset(x, centerY - barHeight / 2f),
          size = Size(barWidth, barHeight),
          cornerRadius = CornerRadius(radius, radius),
        )
      }
      x += barWidth + gap
    }
  }
}
