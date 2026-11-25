package com.nous.hub

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.nous.hub.data.NousGraph
import com.nous.hub.ui.theme.NousTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented smoke test — the app shell must show the brand wordmark and all
 * four bottom-nav destinations on launch.
 *
 * The weather ViewModel is injected so the shell never touches the platform
 * (location grant, network). Without this the test depended on
 * `NousGraph` being installed and on the device's permission state.
 *
 * Requires a connected device/emulator (`gradlew connectedDebugAndroidTest`).
 */
class AppShellTest {

  @get:Rule val composeRule = createComposeRule()

  @Before
  fun installGraph() {
    NousGraph.install(ApplicationProvider.getApplicationContext())
  }

  @Test
  fun appShell_showsBrandHeaderAndAllNavDestinations() {
    composeRule.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = TestWeather.viewModel()) }
    }

    // Brand header
    composeRule.onNodeWithText("NOUS").assertExists()
    composeRule.onNodeWithText("PERSONAL OS V. 1.0").assertExists()
    composeRule.onNodeWithText("The daily overview").assertExists()

    // Bottom nav destinations (Hub, Services, Search, Settings)
    listOf("Hub", "Services", "Search", "Settings").forEach { label ->
      composeRule.onNodeWithText(label).assertExists()
    }

    // The context title also appears — "The daily overview" once in the header
    composeRule.onAllNodesWithText("The daily overview").assertCountEquals(1)
  }
}
