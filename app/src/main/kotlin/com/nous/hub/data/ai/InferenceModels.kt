package com.nous.hub.data.ai

/** User-selectable MNN runtime family. NPU is only enabled when the packaged runtime supports it. */
enum class InferenceBackend { CPU, GPU, NPU }

/** Inference runtime family. Backends remain runtime-specific (currently MNN only). */
enum class LocalInferenceEngine { MNN, ONNX_NEUROPILOT }

/**
 * Where a request actually executed, as measured — never as requested.
 *
 * [UNKNOWN] is a distinct state, not a missing value: it means no trustworthy measurement
 * exists for this request (for example, operation instrumentation was off). Renderers must
 * say "unknown" instead of inferring placement from [GenerationStats.requestedBackend].
 */
enum class ObservedBackend { CPU, GPU, NPU, UNKNOWN }

data class BackendCapability(
  val backend: InferenceBackend,
  val supported: Boolean,
  val reason: String? = null,
)

/** Metrics reported by MNN context or measured around the request; nullable when unavailable. */
data class GenerationStats(
  val requestedBackend: InferenceBackend,
  /**
   * Measured execution placement; [ObservedBackend.UNKNOWN] whenever nothing was verified.
   * A requested accelerator is never assumed actual.
   */
  val observedBackend: ObservedBackend = ObservedBackend.UNKNOWN,
  val modelId: String,
  val promptTokens: Int?,
  val generatedTokens: Int?,
  /** Null when the runtime reports no positive value; `0` is treated as unmeasured. */
  val timeToFirstTokenMs: Long?,
  val prefillMs: Long?,
  val decodeMs: Long?,
  val tokensPerSecond: Double?,
  val totalMs: Long,
  val stopReason: String?,
  val threadCount: Int?,
  val precision: String?,
  /** Last measured GPU operation time, not total GPU time for the whole request. */
  val lastGpuOperationMs: Double? = null,
  val gpuActivityObserved: Boolean = false,
  /** Optional synthetic-benchmark-only MNN attribution; host dispatch time, not kernel time. */
  val executionProfileJson: String? = null,
)

data class InferenceResult(val text: String, val stats: GenerationStats?)

data class ChatTurn(val role: String, val content: String)
