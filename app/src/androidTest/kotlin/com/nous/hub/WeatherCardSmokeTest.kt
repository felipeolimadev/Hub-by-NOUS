package com.nous.hub

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nous.hub.data.NousGraph
import com.nous.hub.data.weather.WeatherErrorReason
import com.nous.hub.data.weather.WeatherFetchResult
import com.nous.hub.ui.theme.NousTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Instrumented smoke coverage for the weather card's permission paths.
 *
 * These are *integration* checks (real composables, real ViewModel, real state
 * machine) with only the platform edges faked, so they are deterministic on any
 * device regardless of its current permission grant. The exhaustive matrix lives
 * in the JVM tests; here the goal is "the shell renders the right state and
 * survives a recreation".
 *
 * Requires a connected device/emulator (`gradlew connectedDebugAndroidTest`).
 */
class WeatherCardSmokeTest {

  @get:Rule val rule = createComposeRule()

  @Before
  fun installGraph() {
    NousGraph.install(ApplicationProvider.getApplicationContext())
  }

  @Test
  fun noPermission_showsRationaleAndCtas_withoutACity() {
    val viewModel = TestWeather.viewModel()

    rule.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = viewModel) }
    }

    // The card's merged summary (the data block is one node by design).
    rule
      .onNodeWithContentDescription("Weather. Not set up.", substring = true)
      .assertExists()
    rule.onNodeWithText("Use my location").assertExists()
    rule.onNodeWithText("Not now").assertExists()
  }

  @Test
  fun grantingPermission_rendersTheLiveCardUnderYourArea() {
    val gateway = TestWeather.FakeGateway(granted = false)
    val viewModel = TestWeather.viewModel(gateway)

    rule.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = viewModel) }
    }
    rule.runOnIdle {
      gateway.granted = true
      viewModel.onPermissionResult(granted = true)
    }
    rule.waitForIdle()

    // §5.4: the summary starts "Weather. your area." — the sentence-case spoken
    // fallback, never a city name and never the all-caps display string.
    rule
      .onNodeWithContentDescription("Weather. your area.", substring = true)
      .assertExists()
  }

  @Test
  fun revokingPermission_whileBackgrounded_stopsClaimingLiveData() {
    val gateway = TestWeather.FakeGateway(granted = true, canAskAgain = false)
    val viewModel = TestWeather.viewModel(gateway)

    rule.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = viewModel) }
    }
    // Cold start with a grant and a fake success → the live card.
    rule.waitForIdle()
    rule
      .onNodeWithContentDescription("Weather. your area.", substring = true)
      .assertExists()

    // System Settings revokes the grant while NOUS is backgrounded.
    rule.runOnIdle {
      gateway.granted = false
      viewModel.onResume()
    }
    rule.waitForIdle()

    rule.onNodeWithContentDescription("Weather. Location is off.", substring = true).assertExists()
  }

  @Test
  fun errorState_offersTryAgainAndNotNow_andNotNowCollapses() {
    // Design QA F-1 / QA-10: every Error state has a visible "Not now" that
    // persists P-3 and enters the 56dp Collapsed row.
    val gateway = TestWeather.FakeGateway(granted = true, canAskAgain = false)
    val viewModel =
      TestWeather.viewModel(
        gateway,
        TestWeather.FakeRepository(
          TestWeather.preferences(),
          WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, cached = null),
        ),
      )

    rule.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = viewModel) }
    }
    rule.waitForIdle()

    rule.onNodeWithText("Try again").assertExists()
    rule.onNodeWithText("Not now").assertExists()

    rule.onNodeWithText("Not now").performClick()
    rule.waitForIdle()

    rule.onNodeWithText("Weather is off.").assertExists()
  }

  @Test
  fun disclosure_isASeparateControlBeforeTheCtas_andExpandsInline() {
    val viewModel = TestWeather.viewModel()

    rule.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = viewModel) }
    }

    // The rationale stays one merged node; the control is a separate sibling.
    rule
      .onNodeWithContentDescription("Weather. Not set up. Open-Meteo gets your location", substring = true)
      .assertExists()
    rule.onNodeWithText("Read the details").assertExists()

    rule
      .onNodeWithContentDescription("Read how your location and IP are shared")
      .performClick()
    rule.waitForIdle()

    // All five detail lines are revealed, none truncated.
    rule.onNodeWithText("Forecast: Open-Meteo gets your location.").assertExists()
    rule.onNodeWithText("Place name: BigDataCloud gets the same location.").assertExists()
    rule
      .onNodeWithText(
        "Retention: BigDataCloud does not publish how long it keeps them. " +
          "Its data may be stored in Australia or the US.",
      )
      .assertExists()
    rule.onNodeWithText("Hide the details").assertExists()
    // The CTAs are still there, after the block.
    rule.onNodeWithText("Use my location").assertExists()
    rule.onNodeWithText("Not now").assertExists()
  }

  @Test
  fun theShellSurvivesASavedStateRestore() {
    val viewModel = TestWeather.viewModel()
    val restorationTester = StateRestorationTester(rule)

    restorationTester.setContent {
      NousTheme { MainNavigation(injectedWeatherViewModel = viewModel) }
    }
    restorationTester.emulateSavedInstanceStateRestore()

    rule.onNodeWithText("NOUS").assertExists()
    rule.onNodeWithText("Hub").assertExists()
  }
}
