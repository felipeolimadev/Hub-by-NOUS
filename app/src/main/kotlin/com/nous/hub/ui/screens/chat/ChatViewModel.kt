package com.nous.hub.ui.screens.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nous.hub.data.ai.GenerationEvent
import com.nous.hub.data.ai.GenerationStats
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.LocalInferenceRepository
import com.nous.hub.data.ai.LocalInferenceReadiness
import com.nous.hub.data.ai.a2ui.A2uiAction
import com.nous.hub.data.ai.a2ui.A2uiPrompt
import com.nous.hub.data.ai.a2ui.A2uiStreamDecoder
import com.nous.hub.data.ai.a2ui.A2uiStreamEvent
import com.nous.hub.data.ai.a2ui.A2uiIntentCompiler
import com.nous.hub.data.ai.a2ui.toProtocolMessage
import com.nous.hub.data.ai.a2ui.updateJsonPointer
import com.nous.hub.data.log.AppLogs
import com.nous.hub.data.modelhub.LocalModelLibraryRepository
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ChatGenerationPhase { READY, STARTING, STREAMING, COMPLETE, CANCELLED, FAILED }

enum class BackendBenchmarkStatus { WAITING, RUNNING, COMPLETE, UNAVAILABLE, FAILED, CANCELLED }

data class BackendBenchmarkRow(
  val backend: InferenceBackend,
  val status: BackendBenchmarkStatus,
  val stats: GenerationStats? = null,
  val reason: String? = null,
)

data class ChatBenchmarkUiState(
  val isRunning: Boolean = false,
  val currentBackend: InferenceBackend? = null,
  val results: List<BackendBenchmarkRow> = emptyList(),
)

/** Owns the in-memory conversation and bridges the selected local model to the engine. */
class ChatViewModel(
  private val localInference: LocalInferenceRepository,
  private val modelLibrary: LocalModelLibraryRepository,
) : ViewModel() {
  private val _uiState = MutableStateFlow(ChatUiState())
  val uiState = _uiState.asStateFlow()

  private var generationJob: Job? = null
  private var benchmarkJob: Job? = null
  private var nextMessageId = 0L
  private var isChatActive = false

  init {
    _uiState.update { it.copy(modelId = localInference.modelId) }
    viewModelScope.launch {
      // Restore the model selection persisted by Model Hub. Nothing is downloaded here.
      modelLibrary.refresh()
      val selected = modelLibrary.selectedInstalledModel()
      if (selected != null) localInference.selectModel(selected)
      AppLogs.event("chat.model.restore", "selected" to (selected?.repoId ?: "none"))
      if (isChatActive) prepareModel()
    }
    viewModelScope.launch {
      localInference.selectedModel.collect { model ->
        _uiState.update { current ->
          current.copy(
            modelName = model?.repoId ?: "No model selected",
            modelId = model?.repoId.orEmpty(),
            modelError = if (model == null) {
              "No on-device model is selected. Open Model Hub, download a compatible model, and select it."
            } else {
              current.modelError
            },
          )
        }
        if (model != null && isChatActive) prepareModel()
      }
    }
    viewModelScope.launch {
      localInference.readiness.collect { readiness ->
        _uiState.update { current -> current.withInferenceReadiness(readiness) }
      }
    }
    viewModelScope.launch {
      localInference.selectedBackend.collect { backend ->
        _uiState.update { it.copy(selectedBackend = backend) }
      }
    }
    viewModelScope.launch {
      localInference.backendCapabilities.collect { capabilities ->
        _uiState.update { it.copy(backendCapabilities = capabilities) }
      }
    }
  }

  /** Load the native runtime only when the user opens Chat, not at app launch. */
  fun activate() {
    isChatActive = true
    if (localInference.selectedModel.value != null) prepareModel()
  }

  fun deactivate() {
    isChatActive = false
  }

  fun updatePrompt(prompt: String) {
    _uiState.update { it.copy(prompt = prompt) }
  }

  fun selectBackend(backend: InferenceBackend) {
    val current = _uiState.value
    if (!current.modelReady || current.isGenerating || current.benchmark.isRunning || current.isExternalInferenceBusy || current.isSelectingBackend) return
    if (current.selectedBackend == backend) return
    if (current.backendCapabilities.none { it.backend == backend && it.supported }) return
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isSelectingBackend = true,
          isLoadingModel = true,
          modelReady = false,
          backendSelectionError = null,
          engineError = null,
        )
      }
      val selection = localInference.selectBackend(backend)
      if (selection.isFailure) {
        AppLogs.w(
          TAG,
          "backend ${backend.name} could not be selected: ${selection.exceptionOrNull()?.message}",
        )
        _uiState.update {
          it.copy(
            isSelectingBackend = false,
            isLoadingModel = false,
            modelReady = true,
            backendSelectionError = "That backend couldn’t be selected. Try another available option.",
          )
        }
        return@launch
      }
      _uiState.update {
        it.copy(
          isSelectingBackend = isChatActive,
          isLoadingModel = isChatActive,
          modelReady = !isChatActive && it.modelReady,
          generationStats = null,
          generationPhase = ChatGenerationPhase.READY,
        )
      }
      if (isChatActive) {
        try {
          localInference.prepare()
          AppLogs.event("chat.backend.select", "backend" to backend.name, "prepared" to true)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (error: Exception) {
          AppLogs.e(TAG, "backend ${backend.name} failed to prepare", error)
          _uiState.update { it.copy(engineError = "The selected backend couldn’t prepare the local model.") }
        } finally {
          _uiState.update { it.copy(isSelectingBackend = false) }
        }
      } else {
        AppLogs.event("chat.backend.select", "backend" to backend.name, "prepared" to false)
        _uiState.update { it.copy(isLoadingModel = false) }
      }
    }
  }

  /**
   * Runs one fixed synthetic prompt for each runtime-supported backend, outside Chat history.
   *
   * The operation profile is deliberately not collected here: keeping it off means the numbers
   * shown in the app stay free of host-dispatch instrumentation, and it is also why
   * [com.nous.hub.data.ai.GenerationStats.observedBackend] stays
   * [com.nous.hub.data.ai.ObservedBackend.UNKNOWN] for these rows. The UI states that plainly
   * instead of inferring a placement from the requested backend.
   */
  fun runBackendBenchmark() {
    val current = _uiState.value
    if (!current.modelReady || current.isGenerating || current.benchmark.isRunning || current.isExternalInferenceBusy || current.isSelectingBackend) return

    val capabilityMap = current.backendCapabilities.associateBy { it.backend }
    val initialRows = InferenceBackend.entries.map { backend ->
      val capability = capabilityMap[backend]
      when {
        capability == null -> BackendBenchmarkRow(
          backend = backend,
          status = BackendBenchmarkStatus.UNAVAILABLE,
          reason = "Backend support is not available from this runtime.",
        )
        !capability.supported -> BackendBenchmarkRow(
          backend = backend,
          status = BackendBenchmarkStatus.UNAVAILABLE,
          reason = capability.reason ?: "This backend is unavailable.",
        )
        else -> BackendBenchmarkRow(backend = backend, status = BackendBenchmarkStatus.WAITING)
      }
    }
    _uiState.update { it.copy(benchmark = ChatBenchmarkUiState(isRunning = true, results = initialRows)) }
    AppLogs.event(
      "benchmark.start",
      "available" to initialRows.count { it.status == BackendBenchmarkStatus.WAITING },
      "model" to current.modelName,
    )
    benchmarkJob = viewModelScope.launch {
      try {
        for (backend in InferenceBackend.entries) {
          val capability = capabilityMap[backend]
          if (capability?.supported != true) continue
          _uiState.update { state ->
            state.copy(
              benchmark = state.benchmark.copy(
                currentBackend = backend,
                results = state.benchmark.results.map { row ->
                  if (row.backend == backend) row.copy(status = BackendBenchmarkStatus.RUNNING, reason = null) else row
                },
              ),
            )
          }

          val attempt = localInference.generateBenchmarkResult(BENCHMARK_PROMPT, backend)
          val failure = attempt.exceptionOrNull()
          if (failure is CancellationException) throw failure
          val completed = attempt.getOrNull()
          val row = if (completed != null) {
            BackendBenchmarkRow(backend, BackendBenchmarkStatus.COMPLETE, stats = completed.stats)
          } else {
            BackendBenchmarkRow(
              backend = backend,
              status = BackendBenchmarkStatus.FAILED,
              reason = if (failure?.message?.contains("busy", ignoreCase = true) == true) {
                "The local model is busy. Try again when it is ready."
              } else {
                "Couldn’t benchmark this backend."
              },
            )
          }
          _uiState.update { state ->
            state.copy(benchmark = state.benchmark.copy(results = state.benchmark.results.replaceBackendRow(row)))
          }
          AppLogs.event(
            "benchmark.row",
            "backend" to backend.name,
            "status" to row.status.name,
            "tokens" to (row.stats?.generatedTokens ?: -1),
            "totalMs" to (row.stats?.totalMs ?: -1L),
            "tokensPerSecond" to (row.stats?.tokensPerSecond ?: -1.0),
            "reason" to row.reason,
          )
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } finally {
        _uiState.update { state ->
          val rows = state.benchmark.results.map { row ->
            if (row.status == BackendBenchmarkStatus.RUNNING || row.status == BackendBenchmarkStatus.WAITING) {
              row.copy(status = BackendBenchmarkStatus.CANCELLED)
            } else row
          }
          state.copy(benchmark = state.benchmark.copy(isRunning = false, currentBackend = null, results = rows))
        }
      }
    }
  }

  fun cancelBackendBenchmark() {
    if (!_uiState.value.benchmark.isRunning) return
    AppLogs.event("benchmark.cancel", "running" to true)
    localInference.cancelBenchmarkGeneration()
    benchmarkJob?.cancel()
    _uiState.update { state ->
      val rows = state.benchmark.results.map { row ->
        if (row.status == BackendBenchmarkStatus.RUNNING || row.status == BackendBenchmarkStatus.WAITING) {
          row.copy(status = BackendBenchmarkStatus.CANCELLED)
        } else row
      }
      state.copy(benchmark = state.benchmark.copy(isRunning = false, currentBackend = null, results = rows))
    }
  }

  fun retryModelLoad() {
    if (!isChatActive) return
    prepareModel()
  }

  fun send() {
    val current = _uiState.value
    val prompt = current.prompt.trim()
    if (!current.modelReady || current.isGenerating || current.benchmark.isRunning || current.isExternalInferenceBusy || prompt.isEmpty()) return

    val uiRequest = A2uiPrompt.isUiRequest(prompt)
    val visiblePrompt = if (uiRequest) A2uiPrompt.visibleRequest(prompt) else prompt
    val surfaceId = if (uiRequest) "nous_ui_${UUID.randomUUID().toString().replace('-', '_')}" else null
    val modelPrompt = if (surfaceId != null) A2uiPrompt.forUiRequest(prompt, surfaceId) else prompt
    startGeneration(
      visiblePrompt,
      modelPrompt,
      parseA2ui = uiRequest,
      buildUiFromRequest = visiblePrompt.takeIf { uiRequest },
      expectedSurfaceId = surfaceId,
    )
  }

  /** Applies a local renderer-side input change using an absolute JSON Pointer. */
  fun onA2uiDataChange(surfaceId: String, path: String, value: JsonElement) {
    val surface = _uiState.value.a2uiSurface ?: return
    if (surface.surfaceId != surfaceId || value.toString().length > MAX_A2UI_VALUE_CHARS) return
    try {
      val updated = updateJsonPointer(surface.dataModel, path, value)
      if (updated.toString().length > MAX_A2UI_DATA_CHARS) return
      _uiState.update { state ->
        if (state.a2uiSurface?.surfaceId == surfaceId) {
          state.copy(a2uiSurface = state.a2uiSurface.copy(dataModel = updated))
        } else state
      }
    } catch (_: IllegalArgumentException) {
      _uiState.update { it.copy(engineError = "This interface input could not be updated.") }
    }
  }

  /** Round-trips an A2UI agent event through the local model as protocol JSON. */
  fun onA2uiAction(action: A2uiAction) {
    val current = _uiState.value
    val surface = current.a2uiSurface ?: return
    if (current.isGenerating || current.benchmark.isRunning || current.isExternalInferenceBusy || !current.modelReady || action.surfaceId != surface.surfaceId) return
    val component = surface.components[action.componentId] ?: return
    val event = (((component.properties["action"] as? JsonObject)?.get("event") as? JsonObject)) ?: return
    val expectedName = (event["name"] as? JsonPrimitive)?.contentOrNull ?: return
    if (expectedName != action.name) return
    if (action.name.length > MAX_A2UI_IDENTIFIER_CHARS || action.context.size > MAX_A2UI_CONTEXT_FIELDS) return
    if (action.context.values.any { it is JsonObject || it is kotlinx.serialization.json.JsonArray || it.toString().length > MAX_A2UI_VALUE_CHARS }) return

    val protocolEvent = action.toProtocolMessage(Instant.now().toString()).toString()
    val displayText = action.userMessage?.take(MAX_A2UI_USER_MESSAGE_CHARS)
      ?.takeIf(String::isNotBlank) ?: "Interface action: ${action.name}"
    val continuation = A2uiPrompt.forAction(protocolEvent, action.surfaceId)
    startGeneration(displayText, continuation, parseA2ui = true)
  }

  private fun startGeneration(
    visiblePrompt: String,
    modelPrompt: String,
    parseA2ui: Boolean,
    buildUiFromRequest: String? = null,
    expectedSurfaceId: String? = null,
  ) {
    val current = _uiState.value
    if (!current.modelReady || current.isGenerating || current.benchmark.isRunning || current.isExternalInferenceBusy || visiblePrompt.isBlank()) return

    val userId = nextMessageId++
    val assistantId = nextMessageId++
    _uiState.update {
      it.copy(
        prompt = "",
        engineError = null,
        isGenerating = true,
        generationPhase = ChatGenerationPhase.STARTING,
        generationStats = null,
        messages = it.messages +
          ChatMessage(userId, ChatMessageRole.USER, visiblePrompt) +
          ChatMessage(assistantId, ChatMessageRole.ASSISTANT, "", isStreaming = true),
      )
    }

    val decoder = if (parseA2ui) A2uiStreamDecoder(initialSurface = _uiState.value.a2uiSurface) else null
    val generationOutput = StringBuilder()
    val decodedEvents = mutableListOf<A2uiStreamEvent>()
    var tokenCount = 0
    val startedAtMs = System.currentTimeMillis()
    AppLogs.event(
      "chat.send",
      "promptChars" to visiblePrompt.length,
      "a2ui" to parseA2ui,
      "model" to current.modelName,
      "backend" to current.selectedBackend.name,
    )
    generationJob = viewModelScope.launch {
      try {
        localInference.generateChat(modelPrompt).collect { event ->
          when (event) {
            is GenerationEvent.Token -> {
              if (tokenCount == 0) {
                AppLogs.event(
                  "chat.stream.start",
                  "model" to current.modelName,
                  "backend" to current.selectedBackend.name,
                  "msToFirstToken" to (System.currentTimeMillis() - startedAtMs),
                )
              }
              tokenCount++
              _uiState.update { it.copy(generationPhase = ChatGenerationPhase.STREAMING) }
              generationOutput.append(event.text)
              if (decoder == null) {
                updateAssistant(assistantId) { message ->
                  message.copy(text = message.text + event.text, isStreaming = true)
                }
              } else {
                val events = decoder.append(event.text)
                if (buildUiFromRequest != null) decodedEvents += events
                consumeA2uiEvents(events, assistantId, ignorePlainText = buildUiFromRequest != null)
              }
            }
            is GenerationEvent.Complete -> {
              decoder?.let { streamDecoder ->
                val events = streamDecoder.finish()
                if (buildUiFromRequest != null) decodedEvents += events
                consumeA2uiEvents(events, assistantId, ignorePlainText = buildUiFromRequest != null)
              }
              val compiledSurface = if (buildUiFromRequest != null) {
                val directSurface = decodedEvents
                  .filterIsInstance<A2uiStreamEvent.SurfaceUpdated>()
                  .map(A2uiStreamEvent.SurfaceUpdated::surface)
                  .lastOrNull { surface ->
                    surface.surfaceId == expectedSurfaceId && surface.components.containsKey("root")
                  }
                  ?.takeIf { decodedEvents.none { it is A2uiStreamEvent.Rejected } }
                directSurface ?: A2uiIntentCompiler.compile(
                  userRequest = buildUiFromRequest,
                  modelOutput = generationOutput.toString().ifBlank { event.text },
                  surfaceId = requireNotNull(expectedSurfaceId),
                )
              } else null
              if (compiledSurface != null) {
                _uiState.update { it.copy(a2uiSurface = compiledSurface, engineError = null) }
              }
              updateAssistant(assistantId) { message ->
                val isStructured = decoder?.isProtocolDetected == true
                message.copy(
                  text = if (buildUiFromRequest != null) ""
                    else if (!isStructured && event.text.isNotBlank()) event.text
                    else message.text,
                  isStreaming = false,
                )
              }
              _uiState.update { state ->
                state.copy(isGenerating = false, generationPhase = ChatGenerationPhase.COMPLETE, generationStats = event.stats)
              }
              AppLogs.event(
                "chat.complete",
                "streamedTokens" to tokenCount,
                "generatedTokens" to (event.stats?.generatedTokens ?: -1),
                "promptTokens" to (event.stats?.promptTokens ?: -1),
                "totalMs" to (event.stats?.totalMs ?: (System.currentTimeMillis() - startedAtMs)),
                "tokensPerSecond" to (event.stats?.tokensPerSecond ?: -1.0),
                "timeToFirstTokenMs" to (event.stats?.timeToFirstTokenMs ?: -1L),
                "requestedBackend" to (event.stats?.requestedBackend?.name ?: "unknown"),
                "observedBackend" to (event.stats?.observedBackend?.name ?: "unknown"),
                "stopReason" to event.stats?.stopReason,
              )
            }
            is GenerationEvent.Failure -> {
              AppLogs.w(TAG, "generation failed: ${event.message}")
              val failureCopy = if (event.message.contains("busy", ignoreCase = true)) {
                "The local model is busy. Try again shortly."
              } else {
                "The response stopped before it finished. Try again."
              }
              _uiState.update { state ->
                state.copy(engineError = failureCopy, isGenerating = false, generationPhase = ChatGenerationPhase.FAILED, generationStats = null)
                  .updateMessage(assistantId) { message -> message.copy(isStreaming = false) }
              }
            }
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.e(TAG, "generation pipeline threw", error)
        _uiState.update { state ->
          state.copy(
            engineError = "The response stopped before it finished. Try again.",
            isGenerating = false,
            generationPhase = ChatGenerationPhase.FAILED,
            generationStats = null,
          )
            .updateMessage(assistantId) { message -> message.copy(isStreaming = false) }
        }
      } finally {
        _uiState.update { state ->
          if (state.messages.any { it.id == assistantId && it.isStreaming }) {
            state.copy(isGenerating = false).updateMessage(assistantId) { it.copy(isStreaming = false) }
          } else state.copy(isGenerating = false)
        }
      }
    }
  }

  private fun consumeA2uiEvents(
    events: List<A2uiStreamEvent>,
    assistantId: Long,
    ignorePlainText: Boolean = false,
  ) {
    events.forEach { event ->
      when (event) {
        is A2uiStreamEvent.PlainText -> if (!ignorePlainText) updateAssistant(assistantId) { message ->
          message.copy(text = message.text + event.text, isStreaming = true)
        }
        is A2uiStreamEvent.SurfaceUpdated -> _uiState.update { state ->
          state.copy(a2uiSurface = event.surface, engineError = null)
        }
        is A2uiStreamEvent.SurfaceDeleted -> _uiState.update { state ->
          if (state.a2uiSurface?.surfaceId == event.surfaceId) state.copy(a2uiSurface = null) else state
        }
        is A2uiStreamEvent.Rejected -> _uiState.update { state ->
          state.copy(engineError = "NOUS couldn’t render this interface: ${event.reason}")
        }
      }
    }
  }

  fun cancelGeneration() {
    AppLogs.event("chat.cancel", "wasGenerating" to _uiState.value.isGenerating)
    localInference.cancelChatGeneration()
    generationJob?.cancel()
    generationJob = null
    _uiState.update { state ->
      state.copy(isGenerating = false, generationPhase = ChatGenerationPhase.CANCELLED, generationStats = null).copy(
        messages = state.messages.filterNot { it.role == ChatMessageRole.ASSISTANT && it.isStreaming && it.text.isBlank() },
      ).mapStreamingToStopped()
    }
  }

  private fun prepareModel() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingModel = true, modelReady = false, engineError = null) }
      val model = localInference.selectedModel.value?.repoId ?: "none"
      val engine = localInference.selectedEngine.value.name
      val backend = localInference.selectedBackend.value.name
      AppLogs.event("chat.prepare.start", "engine" to engine, "model" to model, "backend" to backend)
      try {
        val prepared = localInference.prepare()
        AppLogs.event(
          "chat.prepare.result",
          "ready" to prepared,
          "engine" to engine,
          "model" to model,
          "backend" to backend,
          "reason" to localInference.readiness.value.errorMessage,
        )
        if (!prepared) {
          AppLogs.w(TAG, "local model not ready: ${localInference.readiness.value.errorMessage}")
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.e(TAG, "local model prepare threw", error)
        _uiState.update {
          it.copy(isLoadingModel = false, modelReady = false, engineError = "The local model couldn’t be prepared. Try again.")
        }
      }
    }
  }

  private fun updateAssistant(id: Long, transform: (ChatMessage) -> ChatMessage) {
    _uiState.update { it.updateMessage(id, transform) }
  }

  override fun onCleared() {
    generationJob?.cancel()
    if (benchmarkJob?.isActive == true) localInference.cancelBenchmarkGeneration()
    if (generationJob?.isActive == true) localInference.cancelChatGeneration()
    benchmarkJob?.cancel()
    super.onCleared()
  }

  private fun ChatUiState.withInferenceReadiness(readiness: LocalInferenceReadiness): ChatUiState = copy(
    modelReady = readiness.isReady,
    isLoadingModel = readiness.isLoading,
    isExternalInferenceBusy = readiness.isGenerating && !isGenerating && !benchmark.isRunning,
    engineError = readiness.errorMessage,
  )

  private companion object {
    const val TAG = "Chat"
    const val BENCHMARK_PROMPT = "Write two short sentences about a fictional garden in spring."
    const val MAX_A2UI_VALUE_CHARS = 8_192
    const val MAX_A2UI_DATA_CHARS = 32_768
    const val MAX_A2UI_USER_MESSAGE_CHARS = 500
    const val MAX_A2UI_IDENTIFIER_CHARS = 64
    const val MAX_A2UI_CONTEXT_FIELDS = 32
  }
}

private fun ChatUiState.updateMessage(id: Long, transform: (ChatMessage) -> ChatMessage): ChatUiState =
  copy(messages = messages.map { if (it.id == id) transform(it) else it })

private fun ChatUiState.mapStreamingToStopped(): ChatUiState =
  copy(messages = messages.map { if (it.isStreaming) it.copy(isStreaming = false) else it })

private fun List<BackendBenchmarkRow>.replaceBackendRow(updated: BackendBenchmarkRow): List<BackendBenchmarkRow> =
  map { if (it.backend == updated.backend) updated else it }

