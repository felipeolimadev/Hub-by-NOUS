package com.nous.hub.data.settings

import com.nous.hub.data.persistence.KeyValueStore
import com.nous.hub.ui.theme.AccentOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Appearance preferences, persisted on the device (P-4 accent, P-5 haptics).
 *
 * Both values are read **synchronously in the constructor**, which is what makes
 * "restore before the first frame" true: `MainActivity` installs the graph before
 * `setContent`, so the theme is composed with the stored accent and there is no
 * mint flash before lavender (persistence-and-data-contract.md §1.1, §3).
 *
 * A write only moves the exposed flow when it actually landed, so a control never
 * renders a value that was not stored.
 */
class AppearanceRepository(private val store: KeyValueStore) {

  private val _accent = MutableStateFlow(readAccent())
  val accent: StateFlow<AccentOption> = _accent.asStateFlow()

  /** Subtle haptic ticks on supported devices — the Settings toggle gates every tick(). */
  private val _hapticsEnabled = MutableStateFlow(store.getBoolean(KEY_HAPTICS, true))
  val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

  /** @return false when the write did not land (the selection is unchanged). */
  fun setAccent(option: AccentOption): Boolean {
    val stored = store.putString(KEY_ACCENT, option.name)
    if (stored) _accent.value = option
    return stored
  }

  /** @return false when the write did not land (the toggle is unchanged). */
  fun setHapticsEnabled(enabled: Boolean): Boolean {
    val stored = store.putBoolean(KEY_HAPTICS, enabled)
    if (stored) _hapticsEnabled.value = enabled
    return stored
  }

  private fun readAccent(): AccentOption {
    val name = store.getString(KEY_ACCENT) ?: return AccentOption.DEFAULT
    // An unknown name (older build, hand-edited file) falls back per key.
    return AccentOption.entries.firstOrNull { it.name == name } ?: AccentOption.DEFAULT
  }

  private companion object {
    const val KEY_ACCENT = "appearance.accent"
    const val KEY_HAPTICS = "appearance.haptics_enabled"
  }
}
