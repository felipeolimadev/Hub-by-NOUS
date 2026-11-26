package com.nous.hub.data.ai

import com.nous.hub.data.modelhub.InstalledModel
import com.nous.hub.data.log.AppLogs
import com.nous.hub.data.persistence.KeyValueStore
import com.nous.hub.data.persistence.MapKeyValueStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class LocalInferenceReadiness(
  val modelId: String,
  val modelName: String,
  val isInstalled: Boolean,
  val isLoading: Boolean = false,
  val isReady: Boolean = false,
  val isGenerating: Boolean = false,
  val errorMessage: String? = null,
)

/**
 * App-scoped owner of the local inference engine shared by local consumers.
 *
 * The engine ([LocalInferenceEngine]) and the installed model ([InstalledModel]) are selected
 * independently. The model directory is resolved from the Hugging Face-backed package store;
 * this class never downloads, converts formats, or falls back to another engine. When the
 * selected engine/model cannot run, [readiness] carries an explicit reason.
 */
class LocalInferenceRepository(
  private val cacheDirectory: File,
  /**
   * Resolves the app-private directory for the selected engine/model. Returns null when the
   * package is missing or incomplete; the caller never guesses another location.
   */
  private val modelDirectoryProvider: (LocalInferenceEngine, InstalledModel?) -> File?,
  private val engineFactory: (LocalInferenceEngine, InstalledModel?, File, File, InferenceBackend?) -> LocalGenerationEngine = { engine, _, modelDir, cache, backend ->
    when (engine) {
      LocalInferenceEngine.MNN -> MnnChatEngine(modelDir, cache, backend = backend ?: InferenceBackend.CPU)
      LocalInferenceEngine.ONNX_NEUROPILOT -> error("The ONNX engine requires an application context.")
    }
  },
  private val preferences: KeyValueStore = MapKeyValueStore(),
  private val capabilityProvider: () -> List<BackendCapability> = {
    listOf(
      BackendCapability(InferenceBackend.CPU, true),
      BackendCapability(InferenceBackend.GPU, false, "This app build does not include a verified OpenCL runtime."),
      BackendCapability(InferenceBackend.NPU, false, "No verified NPU execution path is available for this engine. The ONNX NeuroPilot EP is packaged but reports its own status in Model Hub."),
    )
  },
) {
  private val engineMutex = Mutex()
  private val generationLease = Mutex()
  @Volatile private var engine: LocalGenerationEngine? = null
  private var engineDirectory: File? = null
  private var engineBackend: InferenceBackend? = null
  private var engineEngine: LocalInferenceEngine? = null
  private var engineModel: InstalledModel? = null
  private var pendingChatHistory: List<ChatTurn>? = null
  @Volatile private var activeConsumer: Consumer? = null

  private val _selectedModel = MutableStateFlow<InstalledModel?>(null)
  val selectedModel: StateFlow<InstalledModel?> = _selectedModel.asStateFlow()

  private val _readiness = MutableStateFlow(readinessState())
  val readiness: StateFlow<LocalInferenceReadiness> = _readiness.asStateFlow()
  /** Evidence from the ONNX Runtime bridge for the last ONNX load attempt (null for MNN). */
  private val _onnxDiagnostics = MutableStateFlow<OnnxRuntimeDiagnostics?>(null)
  val onnxDiagnostics: StateFlow<OnnxRuntimeDiagnostics?> = _onnxDiagnostics.asStateFlow()
  private val _backendCapabilities = MutableStateFlow(capabilityProvider())
  val backendCapabilities: StateFlow<List<BackendCapability>> = _backendCapabilities.asStateFlow()
  private val _selectedBackend = MutableStateFlow(readBackend())
  val selectedBackend: StateFlow<InferenceBackend> = _selectedBackend.asStateFlow()
  private val _selectedEngine = MutableStateFlow(readEngine())
  val selectedEngine: StateFlow<LocalInferenceEngine> = _selectedEngine.asStateFlow()

  val modelId: String get() = _selectedModel.value?.repoId.orEmpty()
  val modelName: String get() = _selectedModel.value?.repoId ?: "No model selected"

  /** Loads the currently selected model/engine if necessary. This never requests a download. */
  suspend fun prepare(): Boolean = engineMutex.withLock {
    prepareLocked(selectedEngine.value, selectedModel.value, selectedBackend.value, allowGenerationLease = false)
  }

  private suspend fun prepareForBackend(backend: InferenceBackend): Boolean = engineMutex.withLock {
    prepareLocked(selectedEngine.value, selectedModel.value, backend, allowGenerationLease = true)
  }

  private suspend fun prepareLocked(
    engine: LocalInferenceEngine,
    model: InstalledModel?,
    backend: InferenceBackend,
    allowGenerationLease: Boolean,
  ): Boolean {
    if (model == null) {
      AppLogs.w(TAG, "prepare: no model selected")
      _readiness.value = readinessState(error = NO_MODEL_ERROR)
      return false
    }
    if (model.engine != engine) {
      AppLogs.e(
        TAG,
        "prepare: engine/model mismatch (engine=${engine.name}, model=${model.repoId}, modelEngine=${model.engine.name})",
      )
      _readiness.value = readinessState(
        error = "The selected model ${model.repoId} is installed for ${model.engine.displayName}. " +
          "Switch the engine to ${model.engine.displayName} or select an ${engine.displayName} model in Model Hub. No engine fallback was performed.",
      )
      return false
    }
    val modelDir = modelDirectoryProvider(engine, model)
    if (modelDir == null) {
      AppLogs.e(TAG, "prepare: package missing or incomplete for ${model.repoId}")
      _readiness.value = readinessState(
        error = "The installed files for ${model.repoId} are missing or incomplete. " +
          "Open Model Hub to verify or download this model again.",
      )
      return false
    }
    if (!allowGenerationLease && generationLease.isLocked) {
      AppLogs.w(TAG, "prepare: model busy with another request")
      _readiness.value = readinessState(
        ready = this.engine?.readiness?.value is ModelReadiness.Ready,
        generating = true,
        error = "The local model is busy with another request.",
      )
      return false
    }

    val current = this.engine
    if (current != null && engineDirectory == modelDir && engineBackend == backend && engineEngine == engine &&
      engineModel?.repoId == model.repoId && current.readiness.value is ModelReadiness.Ready
    ) {
      _readiness.value = readinessState(ready = true)
      return true
    }
    AppLogs.event(
      "inference.load.start",
      "engine" to engine.name,
      "model" to model.repoId,
      "backend" to backend.name,
      "package" to modelDir.name,
    )
    if (current != null && engineBackend == selectedBackend.value) {
      pendingChatHistory = current.snapshotChatHistory()
    }
    current?.release()
    _readiness.value = readinessState(loading = true)
    val created = engineFactory(engine, model, modelDir, cacheDirectory, backend)
    this.engine = created
    engineDirectory = modelDir
    engineBackend = backend
    engineEngine = engine
    engineModel = model
    return try {
      withContext(Dispatchers.IO) { created.load() }
      if (created is OnnxChatEngine) {
        _onnxDiagnostics.value = created.diagnostics.value
        logOnnxDiagnostics(created.diagnostics.value)
      }
      if (backend == selectedBackend.value) {
        pendingChatHistory?.let { history ->
          created.restoreChatHistory(history)
          pendingChatHistory = null
        }
      }
      when (val state = created.readiness.value) {
        is ModelReadiness.Ready -> {
          AppLogs.event(
            "inference.ready",
            "engine" to engine.name,
            "model" to model.repoId,
            "backend" to backend.name,
          )
          _readiness.value = readinessState(ready = true)
          true
        }
        is ModelReadiness.Unavailable -> {
          AppLogs.e(TAG, "inference unavailable: ${state.reason}")
          _readiness.value = readinessState(error = state.reason)
          false
        }
        is ModelReadiness.Failed -> {
          AppLogs.e(TAG, "inference failed: ${state.reason}")
          _readiness.value = readinessState(error = state.reason)
          false
        }
        else -> {
          _readiness.value = readinessState(error = "The local model is not ready yet.")
          false
        }
      }
    } catch (cancelled: CancellationException) {
      _readiness.value = readinessState()
      throw cancelled
    } catch (error: Exception) {
      if (created is OnnxChatEngine) {
        _onnxDiagnostics.value = created.diagnostics.value
        logOnnxDiagnostics(created.diagnostics.value)
      }
      AppLogs.e(TAG, "inference load threw for ${model.repoId}", error)
      _readiness.value = readinessState(error = error.message ?: "The local model could not be loaded.")
      false
    }
  }

  /** Chat stream uses the persistent Chat session, while sharing the same generation lease. */
  fun generateChat(prompt: String): Flow<GenerationEvent> = guardedGeneration(Consumer.CHAT, prompt) { it.generate(prompt) }

  private fun logOnnxDiagnostics(diagnostics: OnnxRuntimeDiagnostics?) {
    if (diagnostics == null) {
      AppLogs.w(TAG, "ONNX diagnostics were not reported by the native bridge")
      return
    }
    AppLogs.event(
      "onnx.diagnostics",
      "ortVersion" to diagnostics.ortVersion,
      "envCreated" to diagnostics.envCreated,
      "providerLoaded" to diagnostics.providerLoaded,
      "epDeviceCount" to diagnostics.epDeviceCount,
      "epAppended" to diagnostics.epAppended,
      "sessionCreated" to diagnostics.sessionCreated,
      "generationSupported" to diagnostics.generationSupported,
      "devices" to diagnostics.epDeviceNames.distinct().joinToString(","),
      "lastError" to diagnostics.lastError,
    )
  }

  /** Generates one independent prompt without exposing or appending to Chat history. */
  suspend fun generateIsolated(prompt: String): Result<String> {
    return generateIsolatedResult(prompt).map(InferenceResult::text)
  }

  /** Generates one independent prompt using an explicitly selected backend. */
  suspend fun generateIsolatedResult(
    prompt: String,
    backend: InferenceBackend = selectedBackend.value,
  ): Result<InferenceResult> = generateIsolatedResult(prompt, backend, Consumer.ISOLATED)

  /** Benchmark-only isolated request with an owner-specific cancellation handle. */
  suspend fun generateBenchmarkResult(
    prompt: String,
    backend: InferenceBackend,
    collectExecutionProfile: Boolean = false,
    maxNewTokens: Int? = null,
  ): Result<InferenceResult> = generateIsolatedResult(prompt, backend, Consumer.BENCHMARK, collectExecutionProfile, maxNewTokens)

  private suspend fun generateIsolatedResult(
    prompt: String,
    backend: InferenceBackend,
    consumer: Consumer,
    collectExecutionProfile: Boolean = false,
    maxNewTokens: Int? = null,
  ): Result<InferenceResult> {
    if (prompt.isBlank()) return Result.failure(IllegalArgumentException("Prompt must not be blank."))
    AppLogs.event(
      "generation.isolated.start",
      "consumer" to consumer.name,
      "promptChars" to prompt.length,
      "backend" to backend.name,
      "model" to modelName,
    )
    val capability = backendCapabilities.value.firstOrNull { it.backend == backend }
    if (capability?.supported != true) {
      AppLogs.w(TAG, "isolated generation refused: backend ${backend.name} unavailable")
      return Result.failure(IllegalArgumentException(capability?.reason ?: "This backend is unavailable."))
    }
    if (!generationLease.tryLock()) {
      AppLogs.w(TAG, "isolated generation refused: model busy")
      return Result.failure(IllegalStateException("The local model is busy with another request."))
    }
    activeConsumer = consumer
    return try {
      if (!prepareForBackend(backend)) {
        return Result.failure(IllegalStateException(_readiness.value.errorMessage ?: "The local model is unavailable."))
      }
      _readiness.value = readinessState(ready = true, generating = true)
      val active = this.engine ?: return Result.failure(IllegalStateException("The local model is unavailable."))
      val output = StringBuilder()
      var completed = false
      var stats: GenerationStats? = null
      active.generateIsolated(prompt, collectExecutionProfile, maxNewTokens).collect { event ->
        when (event) {
          is GenerationEvent.Token -> output.append(event.text)
          is GenerationEvent.Complete -> {
            output.clear()
            output.append(event.text)
            stats = event.stats?.copy(modelId = modelId)
            completed = true
          }
          is GenerationEvent.Failure -> throw IllegalStateException(event.message)
        }
      }
      if (completed) Result.success(InferenceResult(output.toString(), stats))
      else Result.failure(IllegalStateException("The local response did not finish."))
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      AppLogs.e(TAG, "isolated generation failed", error)
      Result.failure(error)
    } finally {
      activeConsumer = null
      generationLease.unlock()
      _readiness.value = readinessState(ready = this.engine?.readiness?.value is ModelReadiness.Ready)
    }
  }

  fun cancelChatGeneration() {
    if (activeConsumer == Consumer.CHAT) this.engine?.cancelGeneration()
  }

  /** Cancels the active Chat, Gmail or benchmark request at the native engine. */
  fun cancelActiveGeneration() {
    this.engine?.cancelGeneration()
  }

  fun cancelBenchmarkGeneration() {
    if (activeConsumer == Consumer.BENCHMARK) this.engine?.cancelGeneration()
  }

  /** Changes the app-wide backend under the same exclusive lease as inference. */
  suspend fun selectBackend(backend: InferenceBackend): Result<Unit> {
    val capability = backendCapabilities.value.firstOrNull { it.backend == backend }
    if (capability?.supported != true) {
      AppLogs.w(TAG, "backend ${backend.name} refused: ${capability?.reason ?: "unavailable"}")
      return Result.failure(IllegalArgumentException(capability?.reason ?: "This backend is unavailable."))
    }
    if (backend == selectedBackend.value) return Result.success(Unit)
    if (!generationLease.tryLock()) {
      AppLogs.w(TAG, "backend ${backend.name} refused: model busy")
      return Result.failure(IllegalStateException("The local model is busy with another request."))
    }
    return try {
      engineMutex.withLock {
        val previousBackend = _selectedBackend.value
        if (this.engine != null && engineBackend == previousBackend) {
          pendingChatHistory = this.engine?.snapshotChatHistory().orEmpty()
        }
        this.engine?.release()
        this.engine = null
        engineDirectory = null
        engineBackend = null
        _selectedBackend.value = backend
        if (!preferences.putString(BACKEND_PREFERENCE_KEY, backend.name)) {
          _selectedBackend.value = previousBackend
          return@withLock Result.failure(IllegalStateException("The backend preference could not be saved."))
        }
        AppLogs.event("inference.backend.select", "backend" to backend.name, "previous" to previousBackend.name)
        Result.success(Unit)
      }
    } catch (error: Exception) {
      AppLogs.e(TAG, "backend switch threw", error)
      Result.failure(error)
    } finally {
      generationLease.unlock()
      _readiness.value = readinessState()
    }
  }

  /** Selects an engine family independently from the MNN CPU/GPU/NPU backend preference. */
  suspend fun selectEngine(engine: LocalInferenceEngine): Result<Unit> {
    if (engine == selectedEngine.value) return Result.success(Unit)
    if (!generationLease.tryLock()) {
      AppLogs.w(TAG, "engine ${engine.name} refused: model busy")
      return Result.failure(IllegalStateException("The local model is busy with another request."))
    }
    return try {
      engineMutex.withLock {
        val previous = _selectedEngine.value
        if (this.engine != null && engineBackend == selectedBackend.value) {
          pendingChatHistory = this.engine?.snapshotChatHistory().orEmpty()
        }
        this.engine?.release()
        this.engine = null
        engineDirectory = null
        engineBackend = null
        engineEngine = null
        _selectedEngine.value = engine
        _onnxDiagnostics.value = null
        if (!preferences.putString(ENGINE_PREFERENCE_KEY, engine.name)) {
          _selectedEngine.value = previous
          return@withLock Result.failure(IllegalStateException("The inference engine preference could not be saved."))
        }
        AppLogs.event("inference.engine.select", "engine" to engine.name, "previous" to previous.name)
        Result.success(Unit)
      }
    } catch (error: Exception) {
      AppLogs.e(TAG, "engine switch threw", error)
      Result.failure(error)
    } finally {
      generationLease.unlock()
      _readiness.value = readinessState()
    }
  }

  /** Selects an installed model as the active inference model. Engine and model are independent. */
  suspend fun selectModel(model: InstalledModel?): Result<Unit> {
    val currentModel = _selectedModel.value
    if (currentModel?.repoId == model?.repoId && currentModel?.installedAtMs == model?.installedAtMs) {
      return Result.success(Unit)
    }
    if (!generationLease.tryLock()) {
      AppLogs.w(TAG, "model ${model?.repoId ?: "none"} refused: model busy")
      return Result.failure(IllegalStateException("The local model is busy with another request."))
    }
    return try {
      engineMutex.withLock {
        if (this.engine != null && engineBackend == selectedBackend.value) {
          pendingChatHistory = this.engine?.snapshotChatHistory().orEmpty()
        }
        this.engine?.release()
        this.engine = null
        engineDirectory = null
        engineBackend = null
        engineEngine = null
        engineModel = null
        _selectedModel.value = model
        AppLogs.event(
          "inference.model.select",
          "model" to (model?.repoId ?: "none"),
          "engine" to (model?.engine?.name ?: "none"),
        )
        Result.success(Unit)
      }
    } catch (error: Exception) {
      AppLogs.e(TAG, "model selection threw", error)
      Result.failure(error)
    } finally {
      generationLease.unlock()
      _readiness.value = readinessState()
    }
  }

  private fun guardedGeneration(
    consumer: Consumer,
    prompt: String,
    generate: (LocalGenerationEngine) -> Flow<GenerationEvent>,
  ): Flow<GenerationEvent> = flow {
    if (prompt.isBlank()) {
      emit(GenerationEvent.Failure("Write a message before sending it."))
      return@flow
    }
    AppLogs.event(
      "generation.chat.start",
      "consumer" to consumer.name,
      "promptChars" to prompt.length,
      "model" to modelName,
      "engine" to selectedEngine.value.name,
      "backend" to selectedBackend.value.name,
    )
    if (!prepare()) {
      AppLogs.w(TAG, "chat generation refused: ${_readiness.value.errorMessage}")
      emit(GenerationEvent.Failure(_readiness.value.errorMessage ?: "The local model is unavailable."))
      return@flow
    }
    val activeEngine = this@LocalInferenceRepository.engine
    if (!generationLease.tryLock()) {
      AppLogs.w(TAG, "chat generation refused: model busy")
      emit(GenerationEvent.Failure("The local model is busy with another request."))
      return@flow
    }
    activeConsumer = consumer
    _readiness.value = readinessState(ready = true, generating = true)
    try {
      if (activeEngine == null) emit(GenerationEvent.Failure("The local model is unavailable."))
      else generate(activeEngine).collect {
        emit(if (it is GenerationEvent.Complete && it.stats != null) {
          it.copy(stats = it.stats.copy(modelId = modelId))
        } else it)
      }
    } finally {
      activeConsumer = null
      generationLease.unlock()
      _readiness.value = readinessState(ready = activeEngine?.readiness?.value is ModelReadiness.Ready)
    }
  }

  private fun readinessState(
    loading: Boolean = false,
    ready: Boolean = false,
    generating: Boolean = false,
    error: String? = null,
  ): LocalInferenceReadiness {
    val model = _selectedModel.value
    return LocalInferenceReadiness(
      modelId = model?.repoId.orEmpty(),
      modelName = model?.repoId ?: "No model selected",
      isInstalled = model != null && modelDirectoryProvider(model.engine, model) != null,
      isLoading = loading,
      isReady = ready,
      isGenerating = generating,
      errorMessage = error,
    )
  }

  private fun readBackend(): InferenceBackend {
    val stored = preferences.getString(BACKEND_PREFERENCE_KEY)
      ?.let { runCatching { InferenceBackend.valueOf(it) }.getOrNull() }
      ?: InferenceBackend.CPU
    val support = capabilityProvider().firstOrNull { it.backend == stored }?.supported == true
    return if (support) stored else InferenceBackend.CPU
  }

  private fun readEngine(): LocalInferenceEngine = preferences.getString(ENGINE_PREFERENCE_KEY)
    ?.let { runCatching { LocalInferenceEngine.valueOf(it) }.getOrNull() }
    ?: LocalInferenceEngine.MNN

  private enum class Consumer { CHAT, ISOLATED, BENCHMARK }

  private companion object {
    const val TAG = "Inference"
    const val BACKEND_PREFERENCE_KEY = "local_inference_backend"
    const val ENGINE_PREFERENCE_KEY = "local_inference_engine"
    const val NO_MODEL_ERROR =
      "No on-device model is selected. Open Model Hub, download a compatible model, and select it."
  }
}

private val LocalInferenceEngine.displayName: String
  get() = when (this) {
    LocalInferenceEngine.MNN -> "MNN"
    LocalInferenceEngine.ONNX_NEUROPILOT -> "ONNX Runtime · NeuroPilot"
  }

/** Narrow seam that keeps the app-scoped service testable without a native runtime. */
interface LocalGenerationEngine : AutoCloseable {
  val readiness: StateFlow<ModelReadiness>
  suspend fun load()
  fun generate(prompt: String): Flow<GenerationEvent>
  fun generateIsolated(prompt: String): Flow<GenerationEvent>
  fun generateIsolated(prompt: String, collectExecutionProfile: Boolean): Flow<GenerationEvent> = generateIsolated(prompt)
  fun generateIsolated(prompt: String, collectExecutionProfile: Boolean, maxNewTokens: Int?): Flow<GenerationEvent> =
    generateIsolated(prompt, collectExecutionProfile)
  fun cancelGeneration()
  fun snapshotChatHistory(): List<ChatTurn> = emptyList()
  suspend fun restoreChatHistory(history: List<ChatTurn>) = Unit
  suspend fun release() = close()
}
