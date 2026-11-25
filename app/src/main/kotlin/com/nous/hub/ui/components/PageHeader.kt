package com.nous.hub.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.nous.hub.ui.theme.NousGreetingEyebrow
import com.nous.hub.ui.theme.NousGreetingEyebrowIcon
import com.nous.hub.ui.theme.NousPageIntro
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.accentColor

/**
 * The shared page header pattern from the prototype: a small uppercase eyebrow
 * with an icon (`.greeting-eyebrow`), a Manrope h1 whose trailing period is
 * accent-tinted (`h1 > span { color: var(--accent) }`), and a muted intro line
 * (`.page-intro`).
 *
 * [trailing] is the optional right-hand slot of the prototype's `.greeting`
 * flex row — the Hub uses it for the "Customize hub" outline button; it is
 * bottom-aligned per the mobile CSS (`align-items: flex-end`).
 */
@Composable
fun PageHeader(
  eyebrowIcon: ImageVector,
  eyebrowText: String,
  title: String,
  intro: String,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
    Column(modifier = Modifier.weight(1f).padding(top = 31.dp, bottom = 24.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = eyebrowIcon,
          contentDescription = null,
          tint = NousGreetingEyebrowIcon,
          modifier = Modifier.padding(end = 8.dp).size(16.dp),
        )
        Text(
          text = eyebrowText,
          style = MaterialTheme.typography.labelSmall,
          color = NousGreetingEyebrow,
        )
      }
      Row(verticalAlignment = Alignment.Bottom) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          color = NousTextPrimary,
          modifier = Modifier.padding(top = 11.dp),
        )
        // Accent-tinted period — the prototype's `<span>.</span>` inside h1
        Text(
          text = ".",
          style = MaterialTheme.typography.titleLarge,
          color = accentColor(),
          modifier = Modifier.padding(top = 11.dp),
        )
      }
      Text(
        text = intro,
        style = MaterialTheme.typography.bodyLarge,
        color = NousPageIntro,
        modifier = Modifier.padding(top = 9.dp),
      )
    }
    trailing?.invoke()
  }
}
