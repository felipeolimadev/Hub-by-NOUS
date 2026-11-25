package com.nous.hub.data

import android.content.Context
import java.io.File
import com.nous.hub.data.persistence.SharedPreferencesStore
import com.nous.hub.data.modeldelivery.ModelDeliveryRepository
import com.nous.hub.data.ai.LocalInferenceRepository
import com.nous.hub.data.repository.HubRepository
import com.nous.hub.data.repository.InMemoryHubRepository
import com.nous.hub.data.settings.AppearanceRepository
import com.nous.hub.data.settings.InteractionPreferences
import com.nous.hub.data.weather.AndroidLocationSource
import com.nous.hub.data.weather.BigDataCloudPlaceLookup
import com.nous.hub.data.weather.DefaultWeatherRepository
import com.nous.hub.data.weather.OpenMeteoWeatherService
import com.nous.hub.data.weather.WeatherPreferences
import com.nous.hub.data.weather.WeatherRepository
import com.nous.hub.BuildConfig

/**
 * The app's tiny service locator — the Compose equivalent of the React
 * prototype's single set of `useState` hooks living in one `App` component.
 *
 * Every repository is created **after** [install] and reads its persisted values
 * synchronously in its constructor. That is the restore-ordering contract
 * (persistence-and-data-contract.md §3): `MainActivity` installs the graph in
 * `onCreate` before `setContent`, so the accent is known before the theme
 * composes, the hub order before the list is built, and task completion before
 * the Tasks card renders.
 *
 * Two stores, deliberately:
 *  - `nous_settings.xml` — preferences only (P-1…P-7). May back up.
 *  - `nous_weather_cache.xml` — the weather snapshot only. Excluded from cloud
 *    backup and device transfer by `res/xml/backup_rules.xml` and
 *    `res/xml/data_extraction_rules.xml`.
 */
object NousGraph {

  private var appContext: Context? = null

  /** Idempotent; safe to call from every Activity creation. */
  fun install(context: Context) {
    appContext = context.applicationContext
  }

  /** Preferences only: accent, haptics, hub layout, tasks, weather prefs (P-1…P-7). */
  private val settingsStore: SharedPreferencesStore
    get() = SharedPreferencesStore(requireContext(), SharedPreferencesStore.SETTINGS_FILE)

  /** The location-derived snapshot, in its own file so it can be excluded from backup. */
  private val weatherCacheStore: SharedPreferencesStore
    get() = SharedPreferencesStore(requireContext(), SharedPreferencesStore.WEATHER_CACHE_FILE)

  /** Local inference choice is independent from appearance, weather, and content settings. */
  private val inferenceSettingsStore: SharedPreferencesStore
    get() = SharedPreferencesStore(requireContext(), "nous_inference_settings")

  /** Hub state: cards (P-6), tasks (P-7), orbit, soundtrack, search items. */
  val hubRepository: HubRepository by lazy { InMemoryHubRepository(settingsStore) }

  /** Appearance preferences: persisted accent (P-4) + haptics toggle (P-5). */
  val appearanceRepository: AppearanceRepository by lazy { AppearanceRepository(settingsStore) }

  /** Instagram like + save (retired P-8; deleted by the later Instagram removal cycle). */
  val interactionPreferences: InteractionPreferences by lazy { InteractionPreferences(settingsStore) }

  /** Persisted weather preferences (P-1…P-3) + last-known-good snapshot. */
  val weatherPreferences: WeatherPreferences by lazy {
    WeatherPreferences(preferencesStore = settingsStore, snapshotStore = weatherCacheStore)
  }

  /** Location → Open-Meteo (+ BigDataCloud label) → snapshot. Session fix, no coordinates stored. */
  val weatherRepository: WeatherRepository by lazy {
    DefaultWeatherRepository(
      service = OpenMeteoWeatherService(),
      locationSource = AndroidLocationSource(requireContext()),
      preferences = weatherPreferences,
      // The one reverse geocoder. It is reached only from a current foreground fix
      // obtained for the refresh — never from the cache, a replay or the last-known
      // fix (`weather-place-label-rev5.md` §4.1).
      placeLookup = BigDataCloudPlaceLookup(),
    )
  }

  /** Local model downloads shared by the Chat destination for the Activity lifetime. */
  val modelDeliveryRepository: ModelDeliveryRepository by lazy {
    ModelDeliveryRepository(requireContext())
  }

  /** One installed MNN engine shared by Chat and isolated on-device consumers. */
  val localInferenceRepository: LocalInferenceRepository by lazy {
    LocalInferenceRepository(
      modelDeliveryRepository,
      File(requireContext().cacheDir, "local-inference"),
      preferences = inferenceSettingsStore,
      capabilityProvider = {
        listOf(
          com.nous.hub.data.ai.BackendCapability(com.nous.hub.data.ai.InferenceBackend.CPU, true),
          com.nous.hub.data.ai.BackendCapability(
            com.nous.hub.data.ai.InferenceBackend.GPU,
            BuildConfig.MNN_OPENCL_PACKAGED,
            if (BuildConfig.MNN_OPENCL_PACKAGED) {
              "OpenCL is packaged experimentally. MNN 3.6.2 does not expose per-operation placement; results may include CPU fallback."
            } else {
              "This app build does not include an OpenCL runtime."
            },
          ),
          com.nous.hub.data.ai.BackendCapability(
            com.nous.hub.data.ai.InferenceBackend.NPU,
            false,
            "No supported, verified NPU execution path is packaged for this model/device.",
          ),
        )
      },
    )
  }

  private fun requireContext(): Context =
    appContext ?: error("NousGraph.install(context) must run before the graph is used")
}
