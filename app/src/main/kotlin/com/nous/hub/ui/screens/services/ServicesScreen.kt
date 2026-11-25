package com.nous.hub.ui.screens.services

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nous.hub.data.NousGraph
import com.nous.hub.data.model.ServiceBrand
import com.nous.hub.data.repository.HubRepository
import com.nous.hub.ui.components.BrandMark
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.components.NousToggle
import com.nous.hub.ui.components.PageHeader
import com.nous.hub.ui.haptics.LocalNousHaptics
import com.nous.hub.ui.screens.hub.HairlineDivider
import com.nous.hub.ui.theme.NousBrandInstagram
import com.nous.hub.ui.theme.NousCardBorder
import com.nous.hub.ui.theme.NousCardTextStyles
import com.nous.hub.ui.theme.NousInfoBannerBorder
import com.nous.hub.ui.theme.NousInfoBannerText
import com.nous.hub.ui.theme.NousLiveDot
import com.nous.hub.ui.theme.NousOfflineDot
import com.nous.hub.ui.theme.NousServiceDescription
import com.nous.hub.ui.theme.NousServiceStatus
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.NousTextPrimary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * Services screen — the prototype's "Better, together." page: the info
 * banner and the five connectable services, each with its brand mark,
 * blurb, orbit status and preview toggle. Toggles re-shape the hub live
 * (the orbit is shared through [com.nous.hub.data.NousGraph]).
 */
@Composable
fun ServicesScreen(
  modifier: Modifier = Modifier,
  viewModel: ServicesViewModel = viewModel { ServicesViewModel(NousGraph.hubRepository) },
) {
  val connected by viewModel.connectedServices.collectAsStateWithLifecycle()
  val haptics = LocalNousHaptics.current

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
  ) {
    PageHeader(
      eyebrowIcon = NousIcons.Services,
      eyebrowText = "YOUR DIGITAL ORBIT",
      title = "Better, together",
      intro = "Your favorite services. One thoughtful space.",
    )
    InfoBanner()
    Spacer(Modifier.height(24.dp))
    ServiceBrand.entries.forEach { brand ->
      ServiceCard(
        brand = brand,
        connected = brand in connected,
        onToggle = {
          haptics.tick() // prototype: toggleService calls tick()
          viewModel.toggleService(brand)
        },
      )
      Spacer(Modifier.height(17.dp))
    }
  }
}

/** `.info-banner` — the demo-orbit explainer. */
@Composable
private fun InfoBanner() {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, NousInfoBannerBorder, RoundedCornerShape(12.dp))
        .padding(15.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(
      NousIcons.Spark,
      contentDescription = null,
      tint = NousInfoBannerText,
      modifier = Modifier.size(18.dp),
    )
    Text(
      text = "This is your demo orbit. Toggle services to preview how they shape your hub. No accounts are connected.",
      style = NousCardTextStyles.InfoBanner,
      color = NousInfoBannerText,
    )
  }
}

/** `.service-card` — brand mark, name, blurb, status line + toggle. */
@Composable
private fun ServiceCard(brand: ServiceBrand, connected: Boolean, onToggle: () -> Unit) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(NousSurface, RoundedCornerShape(23.dp))
        .border(1.dp, NousCardBorder, RoundedCornerShape(23.dp))
        .padding(25.dp),
  ) {
    // `.service-brand` — 40dp-high mark slot.
    Box(modifier = Modifier.height(40.dp), contentAlignment = Alignment.CenterStart) {
      BrandMark(
        brand = brand,
        size = 30.dp,
        tint = if (brand == ServiceBrand.INSTAGRAM) NousBrandInstagram else NousTextPrimary,
      )
    }
    Text(
      text = brand.displayName,
      style = NousCardTextStyles.ServiceTitle,
      color = NousTextPrimary,
      modifier = Modifier.padding(top = 15.dp),
    )
    Text(
      text = brand.description,
      style = NousCardTextStyles.ServiceDescription,
      color = NousServiceDescription,
      modifier = Modifier.padding(top = 12.dp),
    )
    HairlineDivider(Modifier.padding(top = 20.dp))
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 21.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Box(Modifier.size(5.dp).background(if (connected) NousLiveDot else NousOfflineDot, RoundedCornerShape(50)))
        Text(
          text = if (connected) "Enabled in preview" else "Not in your hub",
          style = NousCardTextStyles.ServiceStatus,
          color = NousServiceStatus,
        )
      }
      NousToggle(checked = connected, onCheckedChange = { onToggle() })
    }
  }
}

/** Exposes the orbit; toggles delegate to the shared hub repository. */
class ServicesViewModel(private val repository: HubRepository) : ViewModel() {
  val connectedServices: StateFlow<List<ServiceBrand>> =
    repository.connectedServices.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = repository.connectedServices.value,
    )

  fun toggleService(brand: ServiceBrand) = repository.toggleService(brand)
}
