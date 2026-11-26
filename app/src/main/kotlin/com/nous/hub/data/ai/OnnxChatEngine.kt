package com.nous.hub.data.ai

import android.content.Context
import android.util.Log
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * ONNX Runtime engine implementation for NOUS local inference.
 *
 * The ONNX Runtime native library (`libonnxruntime.so`, from the `onnxruntime-android` AAR) and
 * the MediaTek NeuroPilot plugin execution provider (`libonnxruntime_providers_neuropilot.so` +
 * `libneuron_op_capability.so` in `jniLibs/arm64-v8a`) are packaged in the APK. `load()` opens
 * the runtime with dlopen, registers the plugin EP, enumerates its devices and creates an
 * `OrtSession` for the selected graph. [diagnostics] carries the evidence.
 *
 * Token generation (tokenizer + KV cache + sampling) is a later milestone: [generate] reports an
 * explicit failure instead of fabricating tokens, and no NPU execution is claimed without a
 * session that actually accepted the EP.
 */
class OnnxChatEngine(
  private val modelDirectory: File,
  private val cacheDirectory: File,
  private val context: Context,
  private val maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS,
  private val maxAllTokens: Int = DEFAULT_MAX_ALL_TOKENS,
) : LocalGenerationEngine {
  private val _readiness = MutableStateFlow<ModelReadiness>(ModelReadiness.Unchecked)
  override val readiness: StateFlow<ModelReadiness> = _readiness.asStateFlow()

  /** Native evidence for the last create attempt (also available when create failed). */
  private val _diagnostics = MutableStateFlow<OnnxRuntimeDiagnostics?>(null)
  val diagnostics: StateFlow<OnnxRuntimeDiagnostics?> = _diagnostics.asStateFlow()

  private val lifecycleMutex = Mutex()
  private val generationMutex = Mutex()
  private val cancelRequested = java.util.concurrent.atomic.AtomicBoolean(false)
  private val closing = java.util.concurrent.atomic.AtomicBoolean(false)
  @Volatile private var nativeHandle = 0L

  private val loadFailure: String? by lazy {
    checkNativeLibraries()
  }

  init {
    require(maxNewTokens > 0) { "maxNewTokens must be positive" }
    require(maxAllTokens > 0) { "maxAllTokens must be positive" }
  }

  /** Returns true when the ONNX Runtime native library and NeuroPilot plugin EP are loadable. */
  val isNativeAvailable: Boolean
    get() = loadFailure == null && NativeOnnxBridge.isAvailable

  override suspend fun load() = lifecycleMutex.withLock {
    if (closing.get()) {
      _readiness.value = ModelReadiness.Unavailable("The ONNX engine has been closed.")
      return@withLock
    }
    if (nativeHandle != 0L) {
      _readiness.value = ModelReadiness.Ready(modelDirectory)
      return@withLock
    }

    if (loadFailure != null) {
      _readiness.value = ModelReadiness.Unavailable("ONNX Runtime native libraries could not be loaded: $loadFailure")
      return@withLock
    }

    val modelFile = findOnnxGraph(modelDirectory)
    if (modelFile == null) {
      _readiness.value = ModelReadiness.Unavailable(
        "No ONNX graph file (.onnx) found in ${modelDirectory.absolutePath}.",
      )
      return@withLock
    }

    _readiness.value = ModelReadiness.Loading
    try {
      cacheDirectory.mkdirs()
      val handle = withContext(Dispatchers.IO) {
        NativeOnnxBridge.nativeCreate(
          modelPath = modelFile.absolutePath,
          cachePath = cacheDirectory.absolutePath,
          maxNewTokens = maxNewTokens,
          maxAllTokens = maxAllTokens,
          enableNeuroPilot = true,
        )
      }
      check(handle != 0L) { "ONNX Runtime returned an empty session handle." }
      nativeHandle = handle
      recordDiagnostics(handle)
      if (closing.get()) return@withLock
      _readiness.value = ModelReadiness.Ready(modelDirectory)
    } catch (cancelled: CancellationException) {
      _readiness.value = ModelReadiness.Unchecked
      throw cancelled
    } catch (error: Exception) {
      recordDiagnostics(0L)
      val detail = _diagnostics.value?.lastError.orEmpty()
      val message = error.message ?: "ONNX Runtime could not load this model."
      _readiness.value = ModelReadiness.Failed(
        if (detail.isNotBlank() && !message.contains(detail)) "$message ($detail)" else message,
      )
    }
  }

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

  override fun snapshotChatHistory(): List<ChatTurn> = emptyList()

  override suspend fun restoreChatHistory(history: List<ChatTurn>) = Unit

  override suspend fun release() {
    cancelGeneration()
    lifecycleMutex.withLock {
      generationMutex.withLock {
        val handle = synchronized(NativeOnnxBridge.handleLock) {
          val h = nativeHandle
          nativeHandle = 0L
          h
        }
        if (handle != 0L && NativeOnnxBridge.isAvailable) {
          withContext(Dispatchers.IO) { NativeOnnxBridge.nativeRelease(handle) }
        }
        _readiness.value = ModelReadiness.Unchecked
      }
    }
  }

  override fun close() {
    if (!closing.compareAndSet(false, true)) return
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO).launch {
      try { release() } finally { }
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

    val handle = synchronized(NativeOnnxBridge.handleLock) { nativeHandle }
    if (handle == 0L) {
      trySend(GenerationEvent.Failure("The ONNX model is not ready yet."))
      close()
      return@callbackFlow
    }

    val output = StringBuilder()
    val collectionJob = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
    var generationStarted = false
    try {
      val result = generationMutex.withLock {
        generationStarted = true
        cancelRequested.set(false)
        withContext(Dispatchers.IO) {
          NativeOnnxBridge.nativeGenerate(
            handle = handle,
            prompt = prompt,
            isolated = isolated,
            collectExecutionProfile = collectExecutionProfile,
            maxNewTokensOverride = maxNewTokensOverride ?: 0,
            callback = object : NativeOnnxBridge.TokenCallback {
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
      }
      if (result == 0 && !cancelRequested.get()) {
        trySend(GenerationEvent.Complete(output.toString()))
      } else if (!cancelRequested.get()) {
        // Honest failure: the runtime/session are real, token generation is not implemented.
        val nativeMessage = withContext(Dispatchers.IO) {
          runCatching { NativeOnnxBridge.nativeLastError(handle) }.getOrNull()
        }
        recordDiagnostics(handle)
        trySend(
          GenerationEvent.Failure(
            nativeMessage?.takeIf { it.isNotBlank() }
              ?: "ONNX token generation is not available (native result code $result).",
          ),
        )
      }
      close()
    } catch (cancelled: CancellationException) {
      if (generationStarted) cancelGeneration()
      throw cancelled
    } catch (error: Exception) {
      trySend(GenerationEvent.Failure(error.message ?: "ONNX generation failed."))
      close()
    }
  }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)

  /** Requests that the active decode stops after its current token step. */
  override fun cancelGeneration() {
    cancelRequested.set(true)
    synchronized(NativeOnnxBridge.handleLock) {
      nativeHandle.takeIf { it != 0L }?.let(NativeOnnxBridge::nativeCancel)
    }
  }

  /** Pulls the native JSON evidence and publishes it for Model Hub / Chat. */
  private suspend fun recordDiagnostics(handle: Long) {
    if (!NativeOnnxBridge.isAvailable) return
    val raw = withContext(Dispatchers.IO) {
      runCatching { NativeOnnxBridge.nativeDiagnostics(handle) }.getOrNull()
    }
    val parsed = OnnxRuntimeDiagnostics.parse(raw)
    if (parsed != null) _diagnostics.value = parsed
  }

  private companion object {
    const val DEFAULT_MAX_NEW_TOKENS = 512
    const val DEFAULT_MAX_ALL_TOKENS = 4096
  }
}

/** Finds the primary ONNX graph file in a model directory (relative paths are preserved). */
internal fun findOnnxGraph(directory: File): File? {
  if (!directory.isDirectory) return null
  return directory.walkTopDown()
    .maxDepth(MAX_GRAPH_DEPTH)
    .filter { it.isFile && it.name.endsWith(".onnx", ignoreCase = true) }
    .maxByOrNull { it.length() }
}

private const val MAX_GRAPH_DEPTH = 4

/** Checks whether the required ONNX native libraries are present in the app. */
internal fun checkNativeLibraries(): String? {
  val libNames = listOf("libonnxruntime.so", "libonnxruntime_providers_neuropilot.so")
  for (lib in libNames) {
    try {
      System.loadLibrary(lib.removePrefix("lib").removeSuffix(".so"))
    } catch (e: UnsatisfiedLinkError) {
      return "Missing $lib in the APK (arm64-v8a native libraries)"
    }
  }
  return null
}

/** Isolates optional ONNX native runtime loading. */
private object NativeOnnxBridge {
  val handleLock = Any()
  val loadFailure: String? = try {
    System.loadLibrary("nous_onnx")
    null
  } catch (error: UnsatisfiedLinkError) {
    error.message ?: "Unable to load nous_onnx"
  }
  val isAvailable: Boolean = loadFailure == null

  interface TokenCallback {
    fun onToken(text: String): Boolean
  }

  external fun nativeCreate(
    modelPath: String,
    cachePath: String,
    maxNewTokens: Int,
    maxAllTokens: Int,
    enableNeuroPilot: Boolean,
  ): Long

  /** JSON evidence for [handle]; pass 0 to read the last create attempt (including failures). */
  external fun nativeDiagnostics(handle: Long): String

  /** Exact native error for [handle]; pass 0 to read the last create attempt. */
  external fun nativeLastError(handle: Long): String

  external fun nativeGenerate(
    handle: Long,
    prompt: String,
    isolated: Boolean,
    collectExecutionProfile: Boolean,
    maxNewTokensOverride: Int,
    callback: TokenCallback,
  ): Int

  external fun nativeCancel(handle: Long)
  external fun nativeRelease(handle: Long)
}
