package com.nous.hub

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nous.hub.data.NousGraph
import com.nous.hub.data.log.AppLogs
import com.nous.hub.ui.haptics.LocalNousHaptics
import com.nous.hub.ui.haptics.ViewHaptics
import com.nous.hub.ui.theme.NousBackground
import com.nous.hub.ui.theme.NousTheme

/**
 * Single-activity entry point. Edge-to-edge is enabled via
 * [enableEdgeToEdge] (the dark-only theme gets light system-bar icons
 * automatically); navigation-bar contrast enforcement is disabled so the
 * translucent bottom nav extends cleanly to the physical bottom.
 *
 * **Restore before the first frame** (persistence-and-data-contract.md §3):
 * [NousGraph.install] runs before `setContent`, and every repository reads its
 * persisted values synchronously in its constructor. The accent below is
 * therefore the stored one on the very first composition — no mint flash before
 * lavender (P-4) — and the hub order, tasks and likes are already restored when
 * `MainNavigation` builds them.
 *
 * There is exactly one `AppearanceViewModel`, created in `MainNavigation` where
 * the toast [com.nous.hub.ui.overlay.Notifier] lives; this Activity observes the
 * repository directly so a second instance can never shadow it.
 */
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    // The Application already installed the durable app log; installing again is a no-op and
    // keeps the logger available if this Activity is ever hosted without NousApplication.
    AppLogs.install(applicationContext)
    NousGraph.install(applicationContext)
    AppLogs.logStartupEnvironment()
    AppLogs.event(
      "activity.create",
      "restored" to (savedInstanceState != null),
      "state" to (savedInstanceState?.size() ?: 0),
    )

    enableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false

    setContent {
      val accent by NousGraph.appearanceRepository.accent.collectAsStateWithLifecycle()

      val haptics =
        ViewHaptics(window.decorView) { NousGraph.appearanceRepository.hapticsEnabled.value }

      CompositionLocalProvider(LocalNousHaptics provides haptics) {
        NousTheme(accent = accent) {
          Surface(modifier = Modifier.fillMaxSize(), color = NousBackground) { MainNavigation() }
        }
      }
    }
  }

  override fun onStart() {
    super.onStart()
    AppLogs.d(TAG, "onStart")
  }

  override fun onResume() {
    super.onResume()
    AppLogs.d(TAG, "onResume")
  }

  override fun onPause() {
    AppLogs.d(TAG, "onPause")
    // Make the last lines durable before the activity can be killed in the background.
    AppLogs.instance().flushNow()
    super.onPause()
  }

  override fun onStop() {
    super.onStop()
    AppLogs.d(TAG, "onStop")
  }

  override fun onDestroy() {
    AppLogs.event("activity.destroy", "finishing" to isFinishing)
    super.onDestroy()
  }

  private companion object {
    const val TAG = "MainActivity"
  }
}
