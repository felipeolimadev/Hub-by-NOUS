package com.nous.hub.data.ai

import com.nous.hub.BuildConfig
import java.io.File
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Runtime readiness is separate from model delivery; this class never downloads model files. */
sealed interface ModelReadiness {
  data object Unchecked : ModelReadiness
  data class Unavailable(val reason: String) : ModelReadiness
  data object Loading : ModelReadiness
  data class Ready(val modelDirectory: File) : ModelReadiness
  data class Failed(val reason: String) : ModelReadiness
}

sealed interface GenerationEvent {
  data class Token(val text: String) : GenerationEvent
  data class Complete(val text: String, val stats: GenerationStats? = null) : GenerationEvent
  data class Failure(val message: String) : GenerationEvent
}

/**
 * Thin lifecycle-safe Kotlin boundary around Alibaba MNN-LLM.
 *
 * [modelDirectory] must be a complete MNN model package with `config.json` at its root.
 * Construction performs no I/O. Model installation is owned by the delivery layer.
 */
class MnnChatEngine(
  private val modelDirectory: File,
  private val cacheDirectory: File,
  private val maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS,
  private val maxAllTokens: Int = DEFAULT_MAX_ALL_TOKENS,
  private val enableThinking: Boolean = false,
  private val backend: InferenceBackend = InferenceBackend.CPU,
  /**
   * Compiles accelerator kernels during [load] with one disposable isolated turn so the
   * first real message does not pay the one-time OpenCL JIT cost.
   *
   * Defaults to OFF ([BuildConfig.MNN_WARM_UP_ENABLED], opt in per build with
   * `-PmnnWarmUpEnabled=true`) because the turn runs inside [load], which holds
   * `lifecycleMutex` and `generationMutex` — and, above them,
   * `LocalInferenceRepository.engineMutex` — for up to [WARM_UP_TIMEOUT_MS]. Opening Chat must
   * not block on that until the warm-up is moved off the load path. CPU is never warmed up.
   */
  private val warmUpEnabled: Boolean = BuildConfig.MNN_WARM_UP_ENABLED,
) : LocalGenerationEngine {
  private val _readiness = MutableStateFlow<ModelReadiness>(ModelReadiness.Unchecked)
  override val readiness: StateFlow<ModelReadiness> = _readiness.asStateFlow()

  private val lifecycleMutex = Mutex()
  private val generationMutex = Mutex()
  private val cancelRequested = AtomicBoolean(false)
  private val closing = AtomicBoolean(false)
  private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  @Volatile private var nativeHandle = 0L
  @Volatile private var isLfm3Model = false
  private var lfm3SystemPrompt = ""
  private val lfm3History = mutableListOf<Lfm3ChatTemplate.Message>()
  private val chatHistory = mutableListOf<ChatTurn>()
  @Volatile private var lastNativeStats: LongArray? = null
  @Volatile private var lastExecutionProfile: String? = null

  init {
    require(maxNewTokens > 0) { "maxNewTokens must be positive" }
    require(maxAllTokens > 0) { "maxAllTokens must be positive" }
  }

  /** Loads the already-installed model on an IO dispatcher. Safe to call more than once. */
  override suspend fun load() = lifecycleMutex.withLock {
    if (closing.get()) {
      _readiness.value = ModelReadiness.Unavailable("The local model engine has been closed.")
      return@withLock
    }
    if (nativeHandle != 0L) {
      _readiness.value = ModelReadiness.Ready(modelDirectory)
      return@withLock
    }

    val configFile = File(modelDirectory, CONFIG_FILE)
    if (!modelDirectory.isDirectory || !configFile.isFile || configFile.length() == 0L) {
      _readiness.value = ModelReadiness.Unavailable(
        "The installed model package is incomplete. Expected config.json in ${modelDirectory.absolutePath}.",
      )
      return@withLock
    }
    if (!NativeMnnBridge.isAvailable) {
      _readiness.value = ModelReadiness.Unavailable(
        "The MNN-LLM runtime could not be loaded: ${NativeMnnBridge.loadFailure ?: "unknown native loader error"}",
      )
      return@withLock
    }

    _readiness.value = ModelReadiness.Loading
    try {
      cacheDirectory.mkdirs()
      val modelConfigText = withContext(Dispatchers.IO) {
        readModelJson(File(modelDirectory, LLM_CONFIG_FILE))
      }
      val runtimeConfigText = withContext(Dispatchers.IO) {
        readModelJson(configFile)
      }
      val configuredThreads = Regex("\"thread_num\"\\s*:\\s*(\\d+)")
        .find(modelConfigText)
        ?.groupValues
        ?.getOrNull(1)
        ?.toIntOrNull()
        ?: -1
      isLfm3Model = Lfm3ChatTemplate.isModelConfig(modelConfigText)
      lfm3SystemPrompt = if (isLfm3Model) {
        Lfm3ChatTemplate.systemPrompt(runtimeConfigText, modelConfigText)
      } else {
        ""
      }
      lfm3History.clear()
      // ARM Precision_Low produced a repeated-token loop on this model. Keep
      // its normal-precision mmap cache separate from any earlier low-precision cache.
      val runtimeCacheDirectory = if (isLfm3Model) {
        File(cacheDirectory, if (backend == InferenceBackend.CPU) {
          LFM3_NORMAL_PRECISION_CACHE_NAMESPACE
        } else {
          "$LFM3_NORMAL_PRECISION_CACHE_NAMESPACE-${backend.name.lowercase()}"
        })
      } else {
        File(cacheDirectory, "${modelDirectory.name}-${backend.name.lowercase()}")
      }
      runtimeCacheDirectory.mkdirs()
      val handle = withContext(Dispatchers.IO) {
        NativeMnnBridge.nativeCreate(
          configPath = configFile.absolutePath,
          cachePath = runtimeCacheDirectory.absolutePath,
          maxNewTokens = maxNewTokens,
          maxAllTokens = maxAllTokens,
          enableThinking = enableThinking && !isLfm3Model,
          isLfm3 = isLfm3Model,
          backend = backend.nativeName,
          threadCount = configuredThreads,
        )
      }
      check(handle != 0L) { "MNN returned an empty model handle." }
      nativeHandle = handle
      // One-time accelerator kernel compilation is paid here, before readiness flips to
      // Ready, so the user's first real message runs at the warm prefill speed.
      runWarmUpIfNeeded(handle)
      if (closing.get()) return@withLock
      _readiness.value = ModelReadiness.Ready(modelDirectory)
    } catch (cancelled: CancellationException) {
      _readiness.value = ModelReadiness.Unchecked
      throw cancelled
    } catch (error: Exception) {
      _readiness.value = ModelReadiness.Failed(error.message ?: "MNN could not load this model.")
    }
  }

  /**
   * Runs one disposable isolated turn so OpenCL compiles its kernels during [load].
   *
   * Measured on device: the first prefill of a long prompt costs ~24 s more than an
   * identical second prefill in the same process, and ~1.1 s more for a short prompt;
   * every op reports OpenCL, so this is kernel compilation, not a CPU fallback. The
   * cost is per prompt length, so this fixed ~328-token turn only covers short shapes.
   *
   * Guarantees: the turn is isolated (never appended to [chatHistory]/[lfm3History]),
   * emits no [GenerationEvent], records no stats/profile, runs under [generationMutex],
   * and cannot outlive a concurrent close. Any failure is logged and ignored because
   * this is an optimisation, not a load requirement. Cancellation still propagates.
   */
  private suspend fun runWarmUpIfNeeded(handle: Long) {
    if (!warmUpEnabled || backend == InferenceBackend.CPU) return
    if (closing.get()) return

    val prompt = if (isLfm3Model) {
      Lfm3ChatTemplate.render(
        listOf(Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, WARM_UP_PROMPT)),
        lfm3SystemPrompt,
      )
    } else {
      WARM_UP_PROMPT
    }
    val cancelFlag = AtomicBoolean(false)
    val callback = object : NativeMnnBridge.TokenCallback {
      override fun onToken(text: String): Boolean = !cancelFlag.get() && !closing.get()
    }
    val startedNs = SystemClock.elapsedRealtimeNanos()

    generationMutex.withLock {
      // close()/release() may have won the race while this coroutine waited for the lock.
      if (closing.get() || synchronized(handleLock) { nativeHandle } != handle) return@withLock
      val outcome = try {
        coroutineScope {
          val work = async(Dispatchers.IO) {
            NativeMnnBridge.nativeGenerate(
              handle = handle,
              prompt = prompt,
              isolated = true,
              collectExecutionProfile = false,
              maxNewTokensOverride = WARM_UP_MAX_NEW_TOKENS,
              callback = callback,
            )
          }
          val completed = withTimeoutOrNull(WARM_UP_TIMEOUT_MS) { work.await() }
          if (completed == null) {
            // A blocking native call does not observe coroutine cancellation; ask the
            // runtime to stop decoding so the worker exits as soon as it can.
            cancelFlag.set(true)
            runCatching { NativeMnnBridge.nativeCancel(handle) }
            withTimeoutOrNull(WARM_UP_CANCEL_GRACE_MS) { work.join() }
            "timeout"
          } else {
            "ok"
          }
        }
      } catch (cancelled: CancellationException) {
        // Let the blocking native turn exit instead of running on after the caller left.
        cancelFlag.set(true)
        runCatching { NativeMnnBridge.nativeCancel(handle) }
        throw cancelled
      } catch (error: Exception) {
        "error:${error.javaClass.simpleName}"
      }
      val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startedNs) / 1_000_000L
      // Prompt text and model output are never logged; the token count proves the block size.
      val promptTokens = runCatching {
        NativeMnnBridge.nativeGetLastStats(handle)?.getOrNull(0)?.toInt()?.takeIf { it >= 0 }
      }.getOrNull()
      Log.i(
        WARM_UP_LOG_TAG,
        "backend=${backend.name.lowercase()} promptChars=${prompt.length} " +
          "promptTokens=$promptTokens elapsedMs=$elapsedMs outcome=$outcome",
      )
    }
  }

  /** Generates one assistant turn while forwarding UTF-8-safe native chunks as they arrive. */
  override fun generate(prompt: String): Flow<GenerationEvent> = generate(prompt, isolated = false)

  override fun generateIsolated(prompt: String): Flow<GenerationEvent> = generate(prompt, isolated = true)

  override fun generateIsolated(prompt: String, collectExecutionProfile: Boolean): Flow<GenerationEvent> =
    generate(prompt, isolated = true, collectExecutionProfile = collectExecutionProfile)

  override fun generateIsolated(
    prompt: String,
    collectExecutionProfile: Boolean,
    maxNewTokens: Int?,
  ): Flow<GenerationEvent> = generate(
    prompt = prompt,
    isolated = true,
    collectExecutionProfile = collectExecutionProfile,
    maxNewTokensOverride = maxNewTokens,
  )

  override fun snapshotChatHistory(): List<ChatTurn> = chatHistory.toList()

  override suspend fun restoreChatHistory(history: List<ChatTurn>) = generationMutex.withLock {
    val handle = synchronized(handleLock) { nativeHandle }
    if (handle == 0L) return@withLock
    chatHistory.clear()
    chatHistory.addAll(history.filter { it.role == "user" || it.role == "assistant" })
    if (isLfm3Model) {
      lfm3History.clear()
      lfm3History.addAll(chatHistory.map { turn ->
        Lfm3ChatTemplate.Message(
          if (turn.role == "user") Lfm3ChatTemplate.Role.USER else Lfm3ChatTemplate.Role.ASSISTANT,
          turn.content,
        )
      })
    } else {
      val turns = chatHistory.toTypedArray()
      withContext(Dispatchers.IO) {
        NativeMnnBridge.nativeRestoreHistory(
          handle,
          turns.map(ChatTurn::role).toTypedArray(),
          turns.map(ChatTurn::content).toTypedArray(),
        )
      }
    }
  }

  private fun generate(
    prompt: String,
    isolated: Boolean,
    collectExecutionProfile: Boolean = false,
    maxNewTokensOverride: Int? = null,
  ): Flow<GenerationEvent> = callbackFlow {
    if (prompt.isBlank()) {
      trySend(GenerationEvent.Failure("Write a message before sending it."))
      close()
      return@callbackFlow
    }

    val handle = synchronized(handleLock) { nativeHandle }
    if (handle == 0L) {
      trySend(GenerationEvent.Failure("The local model is not ready yet."))
      close()
      return@callbackFlow
    }

    val output = StringBuilder()
    val collectionJob = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
    var generationStarted = false
    try {
      val result = generationMutex.withLock {
        generationStarted = true
        val requestStartedNs = SystemClock.elapsedRealtimeNanos()
        cancelRequested.set(false)
        val manualLfm3Prompt = if (isLfm3Model) {
          val turn = if (isolated) {
            listOf(Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, prompt))
          } else {
            lfm3History + Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, prompt)
          }
          Lfm3ChatTemplate.render(turn, lfm3SystemPrompt)
        } else {
          prompt
        }
        // MNN prefill and decode are blocking native calls. Keep them off the
        // collector context: callers commonly collect from viewModelScope on Main.
        val nativeResult = withContext(Dispatchers.IO) {
          NativeMnnBridge.nativeGenerate(
            handle = handle,
            prompt = manualLfm3Prompt,
            isolated = isolated,
            collectExecutionProfile = collectExecutionProfile,
            maxNewTokensOverride = maxNewTokensOverride ?: 0,
            callback = object : NativeMnnBridge.TokenCallback {
              override fun onToken(text: String): Boolean {
                if (cancelRequested.get() || collectionJob?.isActive == false) return false
                if (text.isNotEmpty()) {
                  output.append(text)
                  if (!trySend(GenerationEvent.Token(text)).isSuccess) return false
                }
                return true
              }
            },
          )
        }
        if (isLfm3Model && !isolated && nativeResult == GENERATION_COMPLETED && !cancelRequested.get()) {
          lfm3History += Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, prompt)
          lfm3History += Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.ASSISTANT, output.toString())
        }
        if (!isolated && nativeResult == GENERATION_COMPLETED && !cancelRequested.get()) {
          chatHistory += ChatTurn("user", prompt)
          chatHistory += ChatTurn("assistant", output.toString())
        }
        if (nativeResult == GENERATION_COMPLETED && !cancelRequested.get()) {
          lastNativeStats = runCatching { NativeMnnBridge.nativeGetLastStats(handle) }.getOrNull()
          lastExecutionProfile = if (collectExecutionProfile) {
            runCatching { NativeMnnBridge.nativeGetLastExecutionProfile(handle) }.getOrNull()
          } else null
          val elapsedMs = (SystemClock.elapsedRealtimeNanos() - requestStartedNs) / 1_000_000L
          pendingGenerationStats = createStats(lastNativeStats, elapsedMs, lastExecutionProfile)?.copy(
            executionProfileJson = lastExecutionProfile,
          )
        }
        nativeResult
      }
      if (result == GENERATION_COMPLETED && !cancelRequested.get()) {
        trySend(GenerationEvent.Complete(output.toString(), pendingGenerationStats))
      }
      close()
    } catch (cancelled: CancellationException) {
      if (generationStarted) cancelGeneration()
      throw cancelled
    } catch (error: Exception) {
      trySend(GenerationEvent.Failure(error.message ?: "Local generation failed."))
      close()
    }

    awaitClose { }
  }.buffer(Channel.UNLIMITED)

  /** Requests that the active native decode stops after its current token step. */
  override fun cancelGeneration() {
    cancelRequested.set(true)
    synchronized(handleLock) {
      nativeHandle.takeIf { it != 0L }?.let(NativeMnnBridge::nativeCancel)
    }
  }

  /** Cancels active decoding and releases the native model exactly once. */
  override suspend fun release() {
    cancelGeneration()
    // Take lifecycleMutex first to match load(), which now acquires generationMutex for
    // warm-up while holding lifecycleMutex; the old order could deadlock a close() that
    // started during load().
    lifecycleMutex.withLock {
      generationMutex.withLock {
        val handle = synchronized(handleLock) {
          val handle = nativeHandle
          nativeHandle = 0L
          handle
        }
        lfm3History.clear()
        chatHistory.clear()
        lfm3SystemPrompt = ""
        isLfm3Model = false
        if (handle != 0L && NativeMnnBridge.isAvailable) {
          withContext(Dispatchers.IO) { NativeMnnBridge.nativeRelease(handle) }
        }
        _readiness.value = ModelReadiness.Unchecked
      }
    }
  }

  /** Non-blocking cleanup entry point for `ViewModel.onCleared()`. */
  override fun close() {
    if (!closing.compareAndSet(false, true)) return
    cleanupScope.launch {
      try {
        release()
      } finally {
        cleanupScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
      }
    }
  }

  private companion object {
    const val CONFIG_FILE = "config.json"
    const val LLM_CONFIG_FILE = "llm_config.json"
    const val DEFAULT_MAX_NEW_TOKENS = 512
    const val DEFAULT_MAX_ALL_TOKENS = 4096
    const val GENERATION_COMPLETED = 0
    const val LFM3_NORMAL_PRECISION_CACHE_NAMESPACE = "lfm3-1.7b-precision-normal-v1"
    const val NATIVE_STATS_SIZE = 10
    const val PRECISION_LOW = 1
    const val PRECISION_NORMAL = 2
    /** `MNN_FORWARD_OPENCL` from MNNForwardType.h; the only value that proves an OpenCL dispatch. */
    const val OPENCL_FORWARD_TYPE = 3
    const val STOP_MNN = 1
    const val STOP_MARKER = 2
    const val STOP_CAP = 3
    const val STOP_CANCELLED = 4
    const val STOP_RUNTIME_ERROR = 5

    /** Upper bound for the disposable warm-up turn; a timeout still ends in Ready. */
    const val WARM_UP_TIMEOUT_MS = 45_000L
    /** Grace period for the native decode loop to observe the cancel request. */
    const val WARM_UP_CANCEL_GRACE_MS = 5_000L
    /** Decode kernels are compiled too, but two tokens are enough and keep the turn cheap. */
    const val WARM_UP_MAX_NEW_TOKENS = 2
    const val WARM_UP_LOG_TAG = "MNN_WARMUP"

    /**
     * Neutral synthetic text (1,272 chars, ~290 LFM3 tokens) that is one full 256-token
     * OpenCL prefill block plus a small remainder, so a single warm-up compiles the
     * recurrent shapes 256 and 128; decode compiles shape 1.
     */
    val WARM_UP_PROMPT = """
      Este texto é sintético e neutro, sem nomes próprios, contas ou dados pessoais. Ele serve apenas para aquecer rotinas internas e ocupa aproximadamente um bloco fixo de entrada, com frases completas e variadas.

      A rotina começa com uma revisão de inventário. Um responsável fictício confere se cada item listado possui nome, categoria, quantidade e data de atualização. Quando um campo está vazio, o item é marcado para conferência e segue para uma segunda etapa, onde duas pessoas comparam a lista com um registro anterior. Divergências pequenas são corrigidas na hora; divergências grandes geram uma nota de acompanhamento.

      Em seguida, a rotina descreve a organização de uma agenda semanal. Cada bloco de trabalho recebe um título curto, um objetivo explícito e uma duração aproximada. Reuniões longas são divididas em partes menores, com pausas entre elas, para que o foco se mantenha estável. Ao final do dia, um resumo de cinco linhas registra o que foi concluído, o que ficou pendente e qual é o próximo passo combinado.

      Por fim, a rotina encerra com uma checagem de qualidade. A checagem pergunta se todas as seções estão presentes, se os títulos são consistentes e se nenhuma instrução contradiz outra. O conteúdo continua fictício e não pede nenhuma ação externa.
    """.trimIndent()

    val handleLock = Any()

    fun readModelJson(file: File): String =
      runCatching { if (file.isFile) file.readText(Charsets.UTF_8) else "" }.getOrDefault("")
  }

  @Volatile private var pendingGenerationStats: GenerationStats? = null

  private fun createStats(raw: LongArray?, totalMs: Long, executionProfile: String?): GenerationStats? {
    if (raw == null || raw.size < NATIVE_STATS_SIZE) return null
    val generatedTokens = raw[1].toInt().takeIf { it >= 0 }
    val decodeMs = raw[3].toMillisOrNull()
    val precision = when (raw[7].toInt()) {
      PRECISION_NORMAL -> "normal"
      PRECISION_LOW -> "low"
      else -> "model default"
    }
    val lastGpuOperationMs = raw[9].takeIf { it > 0L }?.div(1_000.0)
    return GenerationStats(
      requestedBackend = backend,
      observedBackend = deriveObservedBackend(executionProfile),
      modelId = modelDirectory.name,
      promptTokens = raw[0].toInt().takeIf { it >= 0 },
      generatedTokens = generatedTokens,
      // MNN currently reports 0 for ttfa_us on every measured request; 0 is "unmeasured",
      // not "instant", so it must not reach any renderer as a number.
      timeToFirstTokenMs = raw[4].toMeasuredMillisOrNull(),
      prefillMs = raw[2].toMillisOrNull(),
      decodeMs = decodeMs,
      tokensPerSecond = generatedTokens?.let { count ->
        decodeMs?.takeIf { it > 0 }?.let { count * 1000.0 / it }
      },
      totalMs = totalMs.coerceAtLeast(0L),
      stopReason = stopReason(raw[5].toInt()),
      threadCount = raw[6].toInt().takeIf { it > 0 },
      precision = precision,
      lastGpuOperationMs = lastGpuOperationMs,
      gpuActivityObserved = lastGpuOperationMs != null,
    )
  }

  /**
   * Placement is only claimed from the opt-in per-operation execution profile.
   *
   * The native stats array never reports measured placement — it can only echo the requested
   * backend — so `raw[8]` is deliberately ignored. A GPU claim requires every aggregated
   * operation to have run on OpenCL ([OPENCL_FORWARD_TYPE], `MNN_FORWARD_OPENCL`) with zero
   * CPU-fallback entries; anything else, including an empty or absent profile, is [ObservedBackend.UNKNOWN].
   */
  private fun deriveObservedBackend(executionProfile: String?): ObservedBackend {
    if (executionProfile.isNullOrBlank()) return ObservedBackend.UNKNOWN
    val entries = runCatching { JSONObject(executionProfile).optJSONArray("entries") }.getOrNull()
      ?: return ObservedBackend.UNKNOWN
    if (entries.length() == 0) return ObservedBackend.UNKNOWN
    for (index in 0 until entries.length()) {
      val entry = entries.optJSONObject(index) ?: return ObservedBackend.UNKNOWN
      if (entry.optBoolean("fallback", false)) return ObservedBackend.UNKNOWN
      if (entry.optInt("actual_backend", -1) != OPENCL_FORWARD_TYPE) return ObservedBackend.UNKNOWN
    }
    return ObservedBackend.GPU
  }

  private fun Long.toMillisOrNull(): Long? = takeIf { it >= 0L }?.div(1_000L)

  /** Microseconds to milliseconds, treating non-positive values as "not measured". */
  private fun Long.toMeasuredMillisOrNull(): Long? = takeIf { it > 0L }?.div(1_000L)

  private fun stopReason(code: Int): String? = when (code) {
    STOP_MNN -> "model stop token"
    STOP_MARKER -> "end marker"
    STOP_CAP -> "token limit"
    STOP_CANCELLED -> "cancelled"
    STOP_RUNTIME_ERROR -> "runtime error"
    else -> null
  }

  private val InferenceBackend.nativeName: String
    get() = when (this) {
      InferenceBackend.CPU -> "cpu"
      InferenceBackend.GPU -> "opencl"
      InferenceBackend.NPU -> "npu"
    }

}

/** Isolates optional native runtime loading so builds without MNN remain launchable. */
private object NativeMnnBridge {
  val loadFailure: String? = try {
    System.loadLibrary("nous_mnn")
    null
  } catch (error: UnsatisfiedLinkError) {
    error.message ?: "Unable to load nous_mnn"
  }
  val isAvailable: Boolean = loadFailure == null

  interface TokenCallback {
    fun onToken(text: String): Boolean
  }

  external fun nativeCreate(
    configPath: String,
    cachePath: String,
    maxNewTokens: Int,
    maxAllTokens: Int,
    enableThinking: Boolean,
    isLfm3: Boolean,
    backend: String,
    threadCount: Int,
  ): Long

  external fun nativeGenerate(handle: Long, prompt: String, isolated: Boolean, collectExecutionProfile: Boolean, maxNewTokensOverride: Int, callback: TokenCallback): Int
  external fun nativeGetLastStats(handle: Long): LongArray
  external fun nativeGetLastExecutionProfile(handle: Long): String
  external fun nativeRestoreHistory(handle: Long, roles: Array<String>, contents: Array<String>)
  external fun nativeCancel(handle: Long)
  external fun nativeRelease(handle: Long)
}
