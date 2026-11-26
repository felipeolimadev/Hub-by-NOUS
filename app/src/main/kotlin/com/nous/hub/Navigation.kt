package com.nous.hub

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.nous.hub.data.NousGraph
import com.nous.hub.data.log.AppLogs
import com.nous.hub.ui.components.BottomNavDestination
import com.nous.hub.ui.components.BrandHeader
import com.nous.hub.ui.components.MobileBottomNav
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.haptics.LocalNousHaptics
import com.nous.hub.ui.overlay.HubModal
import com.nous.hub.ui.overlay.NousModalHost
import com.nous.hub.ui.overlay.NousToast
import com.nous.hub.ui.overlay.OverlayViewModel
import com.nous.hub.ui.screens.hub.HubScreen
import com.nous.hub.ui.screens.hub.HubViewModel
import com.nous.hub.ui.screens.logs.LogViewerScreen
import com.nous.hub.ui.screens.hub.weather.AndroidLocationPermissionGateway
import com.nous.hub.ui.screens.hub.weather.WeatherViewModel
import com.nous.hub.ui.screens.hub.weather.findActivity
import com.nous.hub.ui.screens.hub.weather.rememberWeatherActions
import com.nous.hub.ui.screens.search.SearchScreen
import com.nous.hub.ui.screens.search.SearchViewModel
import com.nous.hub.ui.screens.services.ServicesScreen
import com.nous.hub.ui.screens.services.ServicesViewModel
import com.nous.hub.ui.screens.chat.ChatScreen
import com.nous.hub.ui.screens.chat.ChatViewModel
import com.nous.hub.ui.screens.modelhub.ModelHubScreen
import com.nous.hub.ui.screens.modelhub.ModelHubViewModel
import com.nous.hub.data.modelhub.ModelDownloadManager
import com.nous.hub.ui.screens.settings.AppearanceViewModel
import com.nous.hub.ui.screens.settings.SettingsScreen

/**
 * The NOUS app shell — the mobile pattern from the prototype:
 * a brand header on top, the current page in the middle, the translucent
 * fixed bottom navigation with five destinations, and the app-level overlay
 * layer (detail modal + toast) that the prototype renders at the end of its
 * `App()` tree.
 *
 * Navigation uses Jetpack Navigation 3 with a saveable back stack; tapping a
 * bottom-nav destination replaces the stack with that single top-level
 * destination (mirroring the prototype's `navigate()`, which has no nested
 * per-tab history — and, like `navigate()`, also leaves customize mode).
 *
 * Edge-to-edge: the root column draws behind both system bars; the header
 * pads for the status bar and the bottom nav pads for the navigation bar.
 */
@Composable
fun MainNavigation(injectedWeatherViewModel: WeatherViewModel? = null) {
  val backStack = rememberNavBackStack(HubKey)

  // Screen transitions are operational metadata: the key name only, never user content.
  LaunchedEffect(backStack.lastOrNull()) {
    AppLogs.event("nav.screen", "screen" to screenName(backStack.lastOrNull()))
  }

  // Activity-scoped ViewModels: the prototype keeps all hub state in the App
  // component, so switching bottom-nav tabs must not reset the player,
  // filter or orbit. Creating them here (above NavDisplay) pins them to the
  // Activity's ViewModelStore regardless of any per-entry store Nav3 uses.
  // The overlay ViewModel owns the prototype's modal/toast/joined/saved
  // state and doubles as the `notify()` hub for the other ViewModels.
  val overlayViewModel: OverlayViewModel =
    viewModel { OverlayViewModel(NousGraph.hubRepository, NousGraph.interactionPreferences) }
  val hubViewModel: HubViewModel =
    viewModel {
      HubViewModel(
        NousGraph.hubRepository,
        overlayViewModel::notify,
        NousGraph.interactionPreferences,
      )
    }
  val servicesViewModel: ServicesViewModel = viewModel { ServicesViewModel(NousGraph.hubRepository) }
  val searchViewModel: SearchViewModel = viewModel { SearchViewModel(NousGraph.hubRepository) }
  val settingsViewModel: AppearanceViewModel =
    viewModel { AppearanceViewModel(NousGraph.appearanceRepository, NousGraph.hubRepository, overlayViewModel::notify) }

  val context = LocalContext.current
  val modelDownloadManager: ModelDownloadManager = NousGraph.modelDownloadManager

  val modelHubViewModel: ModelHubViewModel =
    viewModel {
      ModelHubViewModel(
        NousGraph.localInferenceRepository,
        NousGraph.modelLibraryRepository,
        modelDownloadManager,
      )
    }

  // The live weather slice: one ViewModel + one permission launcher for the whole
  // app, so the Hub card and the Settings row share a single permission path.
  // `injectedWeatherViewModel` exists so an instrumented shell test can supply a
  // fake graph instead of touching the platform.
  //
  // S-1: the ViewModel is Activity-retained, so it receives a gateway that keeps
  // the Activity in a WeakReference only. The gateway is pointed at the live owner
  // here (UI boundary) and re-pointed on every rotation below.
  val density = LocalDensity.current
  val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
  val hostActivity = context.findActivity()
  val chatViewModel: ChatViewModel = viewModel {
    ChatViewModel(NousGraph.localInferenceRepository, NousGraph.modelLibraryRepository)
  }
  val chatState by chatViewModel.uiState.collectAsStateWithLifecycle()
  val weatherViewModel =
    injectedWeatherViewModel
      ?: viewModel {
        WeatherViewModel(
          repository = NousGraph.weatherRepository,
          permissionGateway =
            AndroidLocationPermissionGateway(context.applicationContext, hostActivity),
        )
      }

  // Rotation/fold: the ViewModel survives, the Activity does not. Rebind the
  // weak slot to the new owner and drop the outgoing one on teardown.
  DisposableEffect(weatherViewModel, hostActivity) {
    val gateway = weatherViewModel.permissionGateway as? AndroidLocationPermissionGateway
    gateway?.attach(hostActivity)
    onDispose { gateway?.detach(hostActivity) }
  }
  val weatherActions = rememberWeatherActions(weatherViewModel)

  // Cold start, settings round-trips and revocations all resolve here.
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { weatherViewModel.onResume() }

  val hubState by hubViewModel.uiState.collectAsStateWithLifecycle()
  val modal by overlayViewModel.modal.collectAsStateWithLifecycle()
  val toast by overlayViewModel.toast.collectAsStateWithLifecycle()
  val joined by overlayViewModel.joined.collectAsStateWithLifecycle()
  val saved by overlayViewModel.saved.collectAsStateWithLifecycle()
  val connectedCount by overlayViewModel.connectedCount.collectAsStateWithLifecycle()

  // `notify()` = setToast + tick — every toast arrives with a subtle haptic.
  val haptics = LocalNousHaptics.current
  LaunchedEffect(toast) {
    if (toast.isNotEmpty()) haptics.tick()
  }

  val destinations =
    remember {
      listOf<BottomNavDestination<NavKey>>(
        BottomNavDestination("Hub", NousIcons.Hub, HubKey),
        BottomNavDestination("Services", NousIcons.Services, ServicesKey),
        BottomNavDestination("Chat", NousIcons.Chat, ChatKey),
        BottomNavDestination("Search", NousIcons.Search, SearchKey),
        BottomNavDestination("Settings", NousIcons.Settings, SettingsKey),
      )
    }

  Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
      BrandHeader(
        contextTitle = currentContextTitle(backStack.lastOrNull()),
        modifier = Modifier.statusBarsPadding(),
        onOpenNotifications = { overlayViewModel.openModal(HubModal.NOTIFICATIONS) },
        onOpenProfile = { overlayViewModel.openModal(HubModal.PROFILE) },
        onOpenAppLog = {
          AppLogs.event("nav.open", "target" to "log-viewer")
          // Push, so system back returns the user exactly where they were.
          backStack.add(LogViewerKey)
        },
      )
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        NavDisplay(
          backStack = backStack,
          onBack = { backStack.removeLastOrNull() },
          entryProvider =
            entryProvider {
              entry<HubKey> {
                HubScreen(
                  weatherViewModel = weatherViewModel,
                  weatherActions = weatherActions,
                  viewModel = hubViewModel,
                  onOpenCard = overlayViewModel::openCardModal,
                  onOpenBrief = { overlayViewModel.openModal(HubModal.BRIEF) },
                  onOpenChat = {
                    backStack.clear()
                    backStack.add(ChatKey)
                    hubViewModel.setCustomizing(false)
                  },
                )
              }
              entry<ServicesKey> { ServicesScreen(viewModel = servicesViewModel) }
              entry<ChatKey> {
                DisposableEffect(chatViewModel) {
                  chatViewModel.activate()
                  onDispose { chatViewModel.deactivate() }
                }
                ChatScreen(
                  state = chatState,
                  onPromptChange = chatViewModel::updatePrompt,
                  onSend = chatViewModel::send,
                  onCancelGeneration = chatViewModel::cancelGeneration,
                  onRetryLoad = chatViewModel::retryModelLoad,
                  onSelectBackend = chatViewModel::selectBackend,
                  onRunBenchmark = chatViewModel::runBackendBenchmark,
                  onCancelBenchmark = chatViewModel::cancelBackendBenchmark,
                  onOpenModelHub = {
                    backStack.clear()
                    backStack.add(ModelHubKey(returnToChat = true))
                  },
                  onA2uiAction = chatViewModel::onA2uiAction,
                  onA2uiDataChange = chatViewModel::onA2uiDataChange,
                )
              }
              entry<SearchKey> {
                SearchScreen(viewModel = searchViewModel, onOpenItem = { item ->
                  overlayViewModel.openCardModal(item.card)
                })
              }
              entry<SettingsKey> {
                SettingsScreen(
                  weatherViewModel = weatherViewModel,
                  weatherActions = weatherActions,
                  onOpenModelHub = {
                    backStack.clear()
                    backStack.add(ModelHubKey(returnToChat = false))
                  },
                  viewModel = settingsViewModel,
                )
              }
              entry<ModelHubKey> {
                ModelHubScreen(
                  viewModel = modelHubViewModel,
                  onBack = { backStack.removeLastOrNull() },
                  onOpenChat = {
                    backStack.clear()
                    backStack.add(ChatKey)
                  },
                )
              }
              entry<LogViewerKey> {
                LogViewerScreen(onBack = { backStack.removeLastOrNull() })
              }
            },
        )

        // The prototype's `.toast` — fixed 15px above the 79px bottom nav
        // (CSS `bottom: 94px`), i.e. pinned to the content area's bottom.
        NousToast(
          message = toast,
          onDismiss = overlayViewModel::dismissToast,
          modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 15.dp),
        )
      }
      if (backStack.lastOrNull() != ChatKey || !keyboardVisible) {
        MobileBottomNav(
          destinations = destinations,
          selected = backStack.lastOrNull(),
          onSelect = { key ->
            if (key != backStack.lastOrNull()) {
              backStack.clear()
              backStack.add(key)
            }
            // The prototype's navigate() always leaves customize mode.
            hubViewModel.setCustomizing(false)
          },
        )
      }
    }

    // The prototype's `<dialog class="detail-dialog">` — full-screen on mobile.
    NousModalHost(
      modal = modal,
      joined = joined,
      saved = saved,
      liked = hubState.liked,
      playing = hubState.player.playing,
      track = hubViewModel.tracks.getOrNull(hubState.player.trackIndex),
      connectedCount = connectedCount,
      onDismiss = overlayViewModel::closeModal,
      onToggleJoined = overlayViewModel::toggleJoined,
      onToggleSaved = overlayViewModel::toggleSaved,
      onToggleLike = hubViewModel::toggleLike,
      onTogglePlay = hubViewModel::togglePlay,
      onOpenModal = overlayViewModel::openModal,
      onMakeYourselfAtHome = {
        // setModal(null); navigate("Settings") in App.tsx — navigate also
        // leaves customize mode.
        overlayViewModel.closeModal()
        hubViewModel.setCustomizing(false)
        backStack.clear()
        backStack.add(SettingsKey)
      },
    )
  }
}

/**
 * The topbar's context line (prototype `.breadcrumb strong`): "The daily
 * overview" on Hub, the page name elsewhere.
 */
private fun currentContextTitle(key: NavKey?): String =
  when (key) {
    ServicesKey -> "Services"
    ChatKey -> "Chat"
    SearchKey -> "Search"
    SettingsKey -> "Settings"
    LogViewerKey -> "App log"
    else -> "The daily overview"
  }

/** Stable, PII-free screen identifier for the app log. */
private fun screenName(key: NavKey?): String =
  when (key) {
    HubKey -> "hub"
    ServicesKey -> "services"
    ChatKey -> "chat"
    SearchKey -> "search"
    SettingsKey -> "settings"
    is ModelHubKey -> "model-hub"
    LogViewerKey -> "log-viewer"
    null -> "none"
    else -> key::class.simpleName ?: "unknown"
  }
