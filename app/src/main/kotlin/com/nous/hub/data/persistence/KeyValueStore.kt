package com.nous.hub.data.persistence

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/**
 * Tiny synchronous key-value port, shared by every NOUS preference store.
 *
 * Why an interface (persistence-and-data-contract.md §2): round-trip, corruption
 * and write-failure behaviour must be unit-testable without Android. Every
 * persisted user choice (P-1…P-7) is read and written through this port, so a
 * test can prove a value survives re-instantiation and that a failed write is
 * never presented as stored.
 *
 * Contract:
 *  - writes are synchronous and report whether they landed (`commit()`);
 *  - `putString(key, null)` / `remove(key)` delete the key so a corrupt value
 *    can be dropped without blocking the rest of the app;
 *  - a read that cannot be decoded returns "absent" (`null` / [default]) rather
 *    than throwing — corruption is per-key, never fatal.
 */
interface KeyValueStore {
  fun getString(key: String): String?

  /** @param value `null` removes the key. @return true when the store accepted it. */
  fun putString(key: String, value: String?): Boolean

  fun getBoolean(key: String, default: Boolean): Boolean

  fun putBoolean(key: String, value: Boolean): Boolean

  /** @return the stored set, or null when absent/unreadable. */
  fun getStringSet(key: String): Set<String>?

  fun putStringSet(key: String, value: Set<String>): Boolean

  fun remove(key: String): Boolean
}

/**
 * Real store. File names are part of the data-minimisation contract:
 *  - [SETTINGS_FILE] holds preferences only (backup allowed, see
 *    `res/xml/backup_rules.xml`);
 *  - [WEATHER_CACHE_FILE] holds the weather snapshot only and is **excluded**
 *    from cloud backup and device transfer. A single file cannot be
 *    half-excluded, hence two stores.
 */
@SuppressLint("ApplySharedPref", "UseKtx")
class SharedPreferencesStore(context: Context, fileName: String) : KeyValueStore {

  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(fileName, Context.MODE_PRIVATE)

  override fun getString(key: String): String? =
    try {
      prefs.getString(key, null)
    } catch (_: ClassCastException) {
      null
    }

  override fun putString(key: String, value: String?): Boolean =
    try {
      if (value == null) prefs.edit().remove(key).commit() else prefs.edit().putString(key, value).commit()
    } catch (_: ClassCastException) {
      false
    }

  override fun getBoolean(key: String, default: Boolean): Boolean =
    try {
      prefs.getBoolean(key, default)
    } catch (_: ClassCastException) {
      default
    }

  override fun putBoolean(key: String, value: Boolean): Boolean =
    try {
      prefs.edit().putBoolean(key, value).commit()
    } catch (_: ClassCastException) {
      false
    }

  @Suppress("UNCHECKED_CAST")
  override fun getStringSet(key: String): Set<String>? =
    try {
      // Copy: SharedPreferences hands out a set it owns.
      prefs.getStringSet(key, null)?.toSet()
    } catch (_: ClassCastException) {
      null
    }

  override fun putStringSet(key: String, value: Set<String>): Boolean =
    try {
      prefs.edit().putStringSet(key, value.toSet()).commit()
    } catch (_: ClassCastException) {
      false
    }

  override fun remove(key: String): Boolean =
    try {
      prefs.edit().remove(key).commit()
    } catch (_: ClassCastException) {
      false
    }

  companion object {
    /** Preferences only (P-1…P-7 + their siblings). May participate in backup. */
    const val SETTINGS_FILE = "nous_settings"

    /** The location-derived snapshot. Excluded from backup and device transfer. */
    const val WEATHER_CACHE_FILE = "nous_weather_cache"
  }
}

/**
 * Process-local store used by unit tests and by the "no context yet" default of
 * a few constructors. It implements the same contract as the real store, so a
 * test that passes on this one is testing the production code path.
 */
class MapKeyValueStore(
  initial: Map<String, Any?> = emptyMap(),
) : KeyValueStore {

  private val values: MutableMap<String, Any?> = initial.toMutableMap()

  /** Test hook: when true every write reports failure and changes nothing. */
  var failWrites: Boolean = false

  override fun getString(key: String): String? = values[key] as? String

  override fun putString(key: String, value: String?): Boolean {
    if (failWrites) return false
    if (value == null) values.remove(key) else values[key] = value
    return true
  }

  override fun getBoolean(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default

  override fun putBoolean(key: String, value: Boolean): Boolean {
    if (failWrites) return false
    values[key] = value
    return true
  }

  @Suppress("UNCHECKED_CAST")
  override fun getStringSet(key: String): Set<String>? {
    val stored = values[key]
    return (stored as? Set<*>)?.mapNotNull { it as? String }?.toSet()
  }

  override fun putStringSet(key: String, value: Set<String>): Boolean {
    if (failWrites) return false
    values[key] = value.toSet()
    return true
  }

  override fun remove(key: String): Boolean {
    if (failWrites) return false
    values.remove(key)
    return true
  }

  /** Raw value for assertions (e.g. "no coordinate key was written"). */
  internal fun raw(key: String): Any? = values[key]
}
