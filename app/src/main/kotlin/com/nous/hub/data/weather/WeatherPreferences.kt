package com.nous.hub.data.weather

import com.nous.hub.data.persistence.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Outcome of [WeatherPreferences.peekSnapshot]: what was found, and whether the
 * caller should schedule a repair. Deliberately separate from the mutation so a
 * cold-start read can stay synchronous while the write goes to IO.
 */
sealed interface SnapshotRead {
  data class Present(
    val snapshot: WeatherSnapshot,
    /** A retired `cityLabel` (or any legacy field) is still in the stored blob. */
    val needsCanonicalization: Boolean,
  ) : SnapshotRead

  data object Absent : SnapshotRead

  /** Present but undecodable: drop it so the next successful fetch can write. */
  data object Corrupt : SnapshotRead
}

/**
 * Weather preferences + last-known-good snapshot (P-1…P-3, §11 "Persistence").
 *
 * **Two stores, on purpose** (`persistence-and-data-contract.md` §2, §4.3):
 *  - [preferencesStore] (`nous_settings.xml`) holds the preference keys only and
 *    may participate in backup;
 *  - [snapshotStore] (`nous_weather_cache.xml`) holds the weather snapshot — which
 *    describes the weather at a place — and is excluded from cloud backup and
 *    device transfer. A single file cannot be half-excluded.
 *
 * Writes report success so Settings can revert a control that was not actually
 * stored (§4.4.5): the flow only moves when the write did. `commit()` (not
 * `apply()`) is deliberate for the same reason.
 *
 * Corruption is per-key: an unreadable value falls back to that key's default and
 * is dropped, never blocking the rest of the app.
 *
 * **Legacy migration (security review S-2).** Builds before the two-store split
 * wrote the snapshot into the backup-eligible preferences file, and older builds
 * also persisted a reverse-geocoded `cityLabel` inside it. On construction the
 * key is moved to the excluded cache store and then deleted from the preferences
 * file **unconditionally** — leaving a location-derived blob in a file that may
 * back up is the bug the split was meant to remove. A snapshot that still contains
 * the retired `cityLabel` field is rewritten canonically (the field is dropped)
 * the first time it is read. Both steps are idempotent.
 */
class WeatherPreferences(
  private val preferencesStore: KeyValueStore,
  private val snapshotStore: KeyValueStore,
) {
  private val json = Json { ignoreUnknownKeys = true }

  private val _state = MutableStateFlow(readState())
  val state: StateFlow<WeatherPreferencesState> = _state.asStateFlow()

  val units: TemperatureUnit get() = _state.value.units
  val autoRefreshOnOpen: Boolean get() = _state.value.autoRefreshOnOpen
  val promptDismissed: Boolean get() = _state.value.promptDismissed
  val requestedBefore: Boolean get() = _state.value.requestedBefore

  init {
    migrateLegacySnapshot()
  }

  private fun readState(): WeatherPreferencesState =
    WeatherPreferencesState(
      units = readUnits(),
      autoRefreshOnOpen = preferencesStore.getBoolean(KEY_AUTO_REFRESH, true),
      promptDismissed = preferencesStore.getBoolean(KEY_PROMPT_DISMISSED, false),
      requestedBefore = preferencesStore.getBoolean(KEY_REQUESTED_BEFORE, false),
    )

  private fun readUnits(): TemperatureUnit =
    when (preferencesStore.getString(KEY_UNITS)) {
      TemperatureUnit.FAHRENHEIT.name -> TemperatureUnit.FAHRENHEIT
      TemperatureUnit.CELSIUS.name -> TemperatureUnit.CELSIUS
      // Absent (clean install) or corrupt: Celsius is the prototype default.
      else -> TemperatureUnit.CELSIUS
    }

  /** @return false when the write did not land (caller must not claim the new value). */
  fun setUnits(units: TemperatureUnit): Boolean {
    val stored = preferencesStore.putString(KEY_UNITS, units.name)
    if (stored) _state.update { it.copy(units = units) }
    return stored
  }

  fun setAutoRefreshOnOpen(enabled: Boolean): Boolean {
    val stored = preferencesStore.putBoolean(KEY_AUTO_REFRESH, enabled)
    if (stored) _state.update { it.copy(autoRefreshOnOpen = enabled) }
    return stored
  }

  fun setPromptDismissed(dismissed: Boolean): Boolean {
    val stored = preferencesStore.putBoolean(KEY_PROMPT_DISMISSED, dismissed)
    if (stored) _state.update { it.copy(promptDismissed = dismissed) }
    return stored
  }

  fun markLocationRequested(): Boolean {
    val stored = preferencesStore.putBoolean(KEY_REQUESTED_BEFORE, true)
    if (stored) _state.update { it.copy(requestedBefore = true) }
    return stored
  }

  /**
   * Read-only snapshot read plus the repair it implies, without performing it.
   *
   * This is the cold-start path's read (fix contract §7): decoding is cheap and
   * stays on the caller (restore ordering, docs §3), while every **mutation**
   * (drop corrupt, canonicalise a retired field) is reported here and dispatched
   * by the repository to the snapshot IO dispatcher. A `commit()` therefore never
   * runs on the frame thread.
   */
  fun peekSnapshot(): SnapshotRead {
    val raw = snapshotStore.getString(SNAPSHOT_KEY) ?: return SnapshotRead.Absent
    val snapshot = decode(raw)
      ?: // Corruption is not fatal: the caller schedules the drop, the fetch can still write.
      return SnapshotRead.Corrupt
    return SnapshotRead.Present(
      snapshot = snapshot,
      // The retired reverse-geocoded field must not survive in any file (§0.2.1).
      needsCanonicalization = raw.contains(RETIRED_CITY_FIELD),
    )
  }

  /**
   * Last known good snapshot; null when absent, unreadable or purged.
   *
   * A blob that still carries the retired `cityLabel` is rewritten canonically
   * (without it) so a location-derived string cannot survive in any file — this
   * migration is idempotent: a canonical blob is returned untouched.
   *
   * Performs its repair inline, so callers on the frame thread must use
   * [peekSnapshot] instead and dispatch [rewriteCanonically]/[clearSnapshot] to
   * IO. The repository does exactly that (fix contract §7); this convenience stays
   * for synchronous call sites and tests.
   */
  fun loadSnapshot(): WeatherSnapshot? =
    when (val read = peekSnapshot()) {
      SnapshotRead.Absent -> null
      SnapshotRead.Corrupt -> {
        snapshotStore.remove(SNAPSHOT_KEY)
        null
      }
      is SnapshotRead.Present -> {
        if (read.needsCanonicalization) snapshotStore.putString(SNAPSHOT_KEY, encode(read.snapshot))
        read.snapshot
      }
    }

  /** Canonical rewrite of an already-decoded snapshot the caller read. IO-bound caller. */
  fun rewriteCanonically(snapshot: WeatherSnapshot): Boolean =
    try {
      snapshotStore.putString(SNAPSHOT_KEY, encode(snapshot))
    } catch (_: SerializationException) {
      false
    }

  /** @return false when the snapshot could not be written (data is still shown). */
  fun saveSnapshot(snapshot: WeatherSnapshot): Boolean =
    try {
      snapshotStore.putString(SNAPSHOT_KEY, encode(snapshot))
    } catch (_: SerializationException) {
      false
    }

  /**
   * Retention (§6 of the fix contract): a snapshot is cleared on an explicit
   * collapse, on a permanent revocation, and when it is older than 24h.
   *
   * @return false when the delete did not land; the caller still stops rendering it.
   */
  fun clearSnapshot(): Boolean = snapshotStore.remove(SNAPSHOT_KEY)

  // --- Internals -------------------------------------------------------------------

  /**
   * S-2: move a legacy `weather.last_snapshot` out of the backup-eligible file and
   * delete it there. Never edits the whole preferences file: only this one key.
   */
  private fun migrateLegacySnapshot() {
    val legacy = preferencesStore.getString(SNAPSHOT_KEY) ?: return
    if (snapshotStore.getString(SNAPSHOT_KEY) == null) {
      decode(legacy)?.let { snapshotStore.putString(SNAPSHOT_KEY, encode(it)) }
    }
    // Always removed: even an undecodable legacy blob is location-derived data in
    // a file that may be backed up.
    preferencesStore.remove(SNAPSHOT_KEY)
  }

  private fun decode(raw: String): WeatherSnapshot? =
    try {
      json.decodeFromString(WeatherSnapshot.serializer(), raw)
    } catch (_: SerializationException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    }

  private fun encode(snapshot: WeatherSnapshot): String =
    json.encodeToString(WeatherSnapshot.serializer(), snapshot)

  companion object {
    /**
     * The one key the snapshot lives under, in its own store.
     *
     * Exposed so tests and guards derive it instead of duplicating the literal
     * (a second copy of this string is how the two-store split silently regresses).
     */
    internal const val SNAPSHOT_KEY = "weather.last_snapshot"

    /** Retired reverse-geocoded field; must never be written again (§0.2.1). */
    private const val RETIRED_CITY_FIELD = "cityLabel"

    private const val KEY_UNITS = "weather.units"
    private const val KEY_AUTO_REFRESH = "weather.auto_refresh_on_open"
    private const val KEY_PROMPT_DISMISSED = "weather.prompt_dismissed"
    private const val KEY_REQUESTED_BEFORE = "weather.location_requested_before"
  }
}
