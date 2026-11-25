package com.nous.hub.data.ai

import com.nous.hub.data.modeldelivery.ModelDeliveryRepository
import com.nous.hub.data.modeldelivery.ModelDescriptor
import com.nous.hub.data.modeldelivery.DeliveryState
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

/** App-scoped owner of the single installed MNN engine shared by local consumers. */
class LocalInferenceRepository(
  private val descriptorProvider: () -> ModelDescriptor,
  private val deliveryState: StateFlow<DeliveryState>,
  private val modelDirectoryProvider: () -> File?,
  private val cacheDirectory: File,
  private val engineFactory: (File, File, InferenceBackend) -> LocalGenerationEngine = { modelDirectory, cache, backend ->
    MnnChatEngine(modelDirectory, cache, backend = backend)
  },
  private val preferences: KeyValueStore = MapKeyValueStore(),
  private val capabilityProvider: () -> List<BackendCapability> = {
    listOf(
      BackendCapability(InferenceBackend.CPU, true),
      BackendCapability(InferenceBackend.GPU, false, "This app build does not include a verified OpenCL runtime."),
      BackendCapability(InferenceBackend.NPU, false, "No supported NPU runtime is packaged for this model/device."),
    )
  },
) {
  constructor(
    delivery: ModelDeliveryRepository,
    cacheDirectory: File,
    engineFactory: (File, File, InferenceBackend) -> LocalGenerationEngine = { modelDirectory, cache, backend ->
      MnnChatEngine(modelDirectory, cache, backend = backend)
    },
    preferences: KeyValueStore = MapKeyValueStore(),
    capabilityProvider: () -> List<BackendCapability> = {
      listOf(
        BackendCapability(InferenceBackend.CPU, true),
        BackendCapability(InferenceBackend.GPU, false, "This app build does not include a verified OpenCL runtime."),
        BackendCapability(InferenceBackend.NPU, false, "No supported NPU runtime is packaged for this model/device."),
      )
    },
  ) : this(delivery::descriptor, delivery.state, delivery::getModelDirectory, cacheDirectory, engineFactory, preferences, capabilityProvider)

  private val engineMutex = Mutex()
  private val generationLease = Mutex()
  @Volatile private var engine: LocalGenerationEngine? = null
  private var engineDirectory: File? = null
  private var engineBackend: InferenceBackend? = null
  private var pendingChatHistory: List<ChatTurn>? = null
  @Volatile private var activeConsumer: Consumer? = null

  private val _readiness = MutableStateFlow(readinessState())
  val readiness: StateFlow<LocalInferenceReadiness> = _readiness.asStateFlow()
  private val _backendCapabilities = MutableStateFlow(capabilityProvider())
  val backendCapabilities: StateFlow<List<BackendCapability>> = _backendCapabilities.asStateFlow()
  private val _selectedBackend = MutableStateFlow(readBackend())
  val selectedBackend: StateFlow<InferenceBackend> = _selectedBackend.asStateFlow()
  val modelId: String get() = descriptorProvider().id
  val modelName: String get() = descriptorProvider().displayName

  /** Loads the already-installed model if necessary. This never requests a download. */
  suspend fun prepare(): Boolean = engineMutex.withLock {
    prepareLocked(selectedBackend.value, allowGenerationLease = false)
  }

  private suspend fun prepareForBackend(backend: InferenceBackend): Boolean = engineMutex.withLock {
    prepareLocked(backend, allowGenerationLease = true)
  }

  private suspend fun prepareLocked(backend: InferenceBackend, allowGenerationLease: Boolean): Boolean {
    val installedDirectory = modelDirectoryProvider()
    if (!deliveryState.value.isInstalled || installedDirectory == null) {
      _readiness.value = readinessState(error = "Download the local model from Chat first.")
      return false
    }
    if (!allowGenerationLease && generationLease.isLocked) {
      _readiness.value = readinessState(
        ready = engine?.readiness?.value is ModelReadiness.Ready,
        generating = true,
        error = "The local model is busy with another request.",
      )
      return false
    }

    val current = engine
    if (current != null && engineDirectory == installedDirectory && engineBackend == backend &&
      current.readiness.value is ModelReadiness.Ready
    ) {
      _readiness.value = readinessState(ready = true)
      return true
    }
    if (current != null && engineBackend == selectedBackend.value) {
      pendingChatHistory = current.snapshotChatHistory()
    }
    current?.release()
    _readiness.value = readinessState(loading = true)
    val created = engineFactory(installedDirectory, cacheDirectory, backend)
    engine = created
    engineDirectory = installedDirectory
    engineBackend = backend
    return try {
      withContext(Dispatchers.IO) { created.load() }
      if (backend == selectedBackend.value) {
        pendingChatHistory?.let { history ->
          created.restoreChatHistory(history)
          pendingChatHistory = null
        }
      }
      when (val state = created.readiness.value) {
        is ModelReadiness.Ready -> {
          _readiness.value = readinessState(ready = true)
          true
        }
        is ModelReadiness.Unavailable -> {
          _readiness.value = readinessState(error = state.reason)
          false
        }
        is ModelReadiness.Failed -> {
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
      _readiness.value = readinessState(error = error.message ?: "The local model could not be loaded.")
      false
    }
  }

  /** Chat stream uses the persistent Chat session, while sharing the same generation lease. */
  fun generateChat(prompt: String): Flow<GenerationEvent> = guardedGeneration(Consumer.CHAT, prompt) { it.generate(prompt) }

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
    val capability = backendCapabilities.value.firstOrNull { it.backend == backend }
    if (capability?.supported != true) {
      return Result.failure(IllegalArgumentException(capability?.reason ?: "This backend is unavailable."))
    }
    if (!generationLease.tryLock()) {
      return Result.failure(IllegalStateException("The local model is busy with another request."))
    }
    activeConsumer = consumer
    return try {
      if (!prepareForBackend(backend)) {
        return Result.failure(IllegalStateException(_readiness.value.errorMessage ?: "The local model is unavailable."))
      }
      _readiness.value = readinessState(ready = true, generating = true)
      val active = engine ?: return Result.failure(IllegalStateException("The local model is unavailable."))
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
      Result.failure(error)
    } finally {
      activeConsumer = null
      generationLease.unlock()
      _readiness.value = readinessState(ready = engine?.readiness?.value is ModelReadiness.Ready)
    }
  }

  fun cancelChatGeneration() {
    if (activeConsumer == Consumer.CHAT) engine?.cancelGeneration()
  }

  /** Cancels the active Chat, Gmail or benchmark request at the native engine. */
  fun cancelActiveGeneration() {
    engine?.cancelGeneration()
  }

  fun cancelBenchmarkGeneration() {
    if (activeConsumer == Consumer.BENCHMARK) engine?.cancelGeneration()
  }

  /** Changes the app-wide backend under the same exclusive lease as inference. */
  suspend fun selectBackend(backend: InferenceBackend): Result<Unit> {
    val capability = backendCapabilities.value.firstOrNull { it.backend == backend }
    if (capability?.supported != true) {
      return Result.failure(IllegalArgumentException(capability?.reason ?: "This backend is unavailable."))
    }
    if (backend == selectedBackend.value) return Result.success(Unit)
    if (!generationLease.tryLock()) {
      return Result.failure(IllegalStateException("The local model is busy with another request."))
    }
    return try {
      engineMutex.withLock {
        val previousBackend = _selectedBackend.value
        if (engine != null && engineBackend == previousBackend) {
          pendingChatHistory = engine?.snapshotChatHistory().orEmpty()
        }
        engine?.release()
        engine = null
        engineDirectory = null
        engineBackend = null
        _selectedBackend.value = backend
        if (!preferences.putString(BACKEND_PREFERENCE_KEY, backend.name)) {
          _selectedBackend.value = previousBackend
          return@withLock Result.failure(IllegalStateException("The backend preference could not be saved."))
        }
        Result.success(Unit)
      }
    } catch (error: Exception) {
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
    if (!prepare()) {
      emit(GenerationEvent.Failure(_readiness.value.errorMessage ?: "The local model is unavailable."))
      return@flow
    }
    if (!generationLease.tryLock()) {
      emit(GenerationEvent.Failure("The local model is busy with another request."))
      return@flow
    }
    activeConsumer = consumer
    _readiness.value = readinessState(ready = true, generating = true)
    try {
      val active = engine
      if (active == null) emit(GenerationEvent.Failure("The local model is unavailable."))
      else generate(active).collect {
        emit(if (it is GenerationEvent.Complete && it.stats != null) {
          it.copy(stats = it.stats.copy(modelId = modelId))
        } else it)
      }
    } finally {
      activeConsumer = null
      generationLease.unlock()
      _readiness.value = readinessState(ready = engine?.readiness?.value is ModelReadiness.Ready)
    }
  }

  private fun readinessState(
    loading: Boolean = false,
    ready: Boolean = false,
    generating: Boolean = false,
    error: String? = null,
  ) = LocalInferenceReadiness(
    modelId = descriptorProvider().id,
    modelName = descriptorProvider().displayName,
    isInstalled = deliveryState.value.isInstalled,
    isLoading = loading,
    isReady = ready,
    isGenerating = generating,
    errorMessage = error,
  )

  private fun readBackend(): InferenceBackend {
    val stored = preferences.getString(BACKEND_PREFERENCE_KEY)
      ?.let { runCatching { InferenceBackend.valueOf(it) }.getOrNull() }
      ?: InferenceBackend.CPU
    val support = capabilityProvider().firstOrNull { it.backend == stored }?.supported == true
    return if (support) stored else InferenceBackend.CPU
  }

  private enum class Consumer { CHAT, ISOLATED, BENCHMARK }

  private companion object {
    const val BACKEND_PREFERENCE_KEY = "local_inference_backend"
  }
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
