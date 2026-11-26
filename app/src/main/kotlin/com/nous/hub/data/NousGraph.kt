package com.nous.hub.data

import android.content.Context
import com.nous.hub.BuildConfig
import com.nous.hub.data.ai.BackendCapability
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.LocalInferenceEngine
import com.nous.hub.data.ai.LocalInferenceRepository
import com.nous.hub.data.ai.MnnChatEngine
import com.nous.hub.data.ai.OnnxChatEngine
import com.nous.hub.data.modelhub.LocalModelLibraryRepository
import com.nous.hub.data.modelhub.ModelDownloadManager
import com.nous.hub.data.modelhub.ModelPackageStore
import com.nous.hub.data.persistence.SharedPreferencesStore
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
import java.io.File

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

  private var installedContext: Context? = null

  /** Idempotent; safe to call from every Activity creation. */
  fun install(context: Context) {
    installedContext = context.applicationContext
  }

  /** Application context, available after [install]. */
  val appContext: Context
    get() = requireContext()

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

  /** App-private storage for Hugging Face model packages (`filesDir/models`). */
  val modelPackageStore: ModelPackageStore by lazy {
    ModelPackageStore(File(requireContext().filesDir, "models"))
  }

  /** Persistent, resumable downloads from Hugging Face. Survives process death. */
  val modelDownloadManager: ModelDownloadManager by lazy {
    ModelDownloadManager(requireContext(), modelPackageStore)
  }

  /** Persisted installed-model library (engine-aware, survives engine switches). */
  val modelLibraryRepository: LocalModelLibraryRepository by lazy {
    LocalModelLibraryRepository(requireContext())
  }

  /** One installed inference engine shared by Chat, Gmail and isolated consumers. */
  val localInferenceRepository: LocalInferenceRepository by lazy {
    LocalInferenceRepository(
      cacheDirectory = File(requireContext().cacheDir, "local-inference"),
      // The directory comes from the verified Hugging Face package only. There is no
      // Play Asset Delivery path and no silent fallback to another location.
      modelDirectoryProvider = { _, model ->
        model?.let { modelPackageStore.installedDirectory(it.repoId) }
      },
      engineFactory = { engine, _, modelDir, cache, backend ->
        when (engine) {
          LocalInferenceEngine.MNN -> MnnChatEngine(
            modelDir,
            cache,
            backend = backend ?: InferenceBackend.CPU,
          )
          LocalInferenceEngine.ONNX_NEUROPILOT -> OnnxChatEngine(
            modelDir,
            cache,
            requireContext().applicationContext,
          )
        }
      },
      preferences = inferenceSettingsStore,
      capabilityProvider = {
        listOf(
          BackendCapability(InferenceBackend.CPU, true),
          BackendCapability(
            InferenceBackend.GPU,
            BuildConfig.MNN_OPENCL_PACKAGED,
            if (BuildConfig.MNN_OPENCL_PACKAGED) {
              "OpenCL is packaged experimentally. MNN 3.6.2 does not expose per-operation placement; results may include CPU fallback."
            } else {
              "This app build does not include an OpenCL runtime."
            },
          ),
          BackendCapability(
            InferenceBackend.NPU,
            false,
            "No verified NPU execution path is available for MNN. The ONNX NeuroPilot plugin EP is packaged and reports its own status in Model Hub.",
          ),
        )
      },
    )
  }

  private fun requireContext(): Context =
    installedContext ?: error("NousGraph.install(context) must run before the graph is used")
}
