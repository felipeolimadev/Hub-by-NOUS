package com.nous.hub.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousNavBackground
import com.nous.hub.ui.theme.NousNavBorder
import com.nous.hub.ui.theme.NousNavItem
import com.nous.hub.ui.theme.NousRadius
import com.nous.hub.ui.theme.NousTextStyles

/**
 * The mobile bottom navigation — a 1:1 port of the prototype's `.mobile-nav`:
 * 79dp tall, `#14191f` at 95% alpha with a blurred backdrop (the opacity makes
 * the omitted blur imperceptible), 1dp top border `#2b3438`, four destinations.
 *
 * Active state: accent-tinted label (weight 600) and an icon pill filled with
 * the accent at 10% alpha (CSS `.mobile-active > span` background `#c3f0d41a`).
 */
@Composable
fun <T> MobileBottomNav(
  destinations: List<BottomNavDestination<T>>,
  selected: T?,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = LocalAccent.current
  Column(modifier = modifier.fillMaxWidth()) {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(NousNavBorder))
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .background(NousNavBackground.copy(alpha = NAV_BACKGROUND_ALPHA))
          .windowInsetsPadding(WindowInsets.navigationBars)
          .height(NAV_HEIGHT),
      horizontalArrangement = Arrangement.SpaceAround,
    ) {
      destinations.forEach { destination ->
        BottomNavItem(
          destination = destination,
          selected = destination.key == selected,
          accentColor = accent.swatch,
          onSelect = { onSelect(destination.key) },
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

/** CSS: `.mobile-nav background #14191ff2` → 0xF2/0xFF ≈ 0.95 alpha. */
private const val NAV_BACKGROUND_ALPHA = 0.95f

/** CSS: `.mobile-nav height: 79px` (excluding the safe-area padding). */
private val NAV_HEIGHT = 79.dp

@Composable
private fun <T> BottomNavItem(
  destination: BottomNavDestination<T>,
  selected: Boolean,
  accentColor: Color,
  onSelect: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val contentColor = if (selected) accentColor else NousNavItem
  val interactionSource = remember { MutableInteractionSource() }
  Column(
    modifier =
      modifier.fillMaxHeight().defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
        .clickable(
          interactionSource = interactionSource,
          indication = null,
          role = Role.Tab,
          onClick = onSelect,
        )
        .semantics { this.selected = selected },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    // CSS: `.mobile-nav button > span` — 59×31 icon pill, radius 20dp
    Box(
      modifier =
        Modifier.width(59.dp)
          .height(31.dp)
          .clip(RoundedCornerShape(NousRadius.NavPill))
          .background(accentColor.copy(alpha = if (selected) 0.10f else 0f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = destination.icon,
        contentDescription = null, // the label below carries semantics
        tint = contentColor,
        modifier = Modifier.size(21.dp),
      )
    }
    Spacer(Modifier.height(5.dp))
    Text(
      text = destination.label,
      color = contentColor,
      style = if (selected) NousTextStyles.NavLabelActive else MaterialTheme.typography.labelMedium,
    )
  }
}

/** One bottom-nav destination (icon + label + its navigation key), in prototype order. */
data class BottomNavDestination<T>(
  val label: String,
  val icon: ImageVector,
  val key: T,
)
