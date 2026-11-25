package com.nous.hub.data.ai

/** User-selectable MNN runtime family. NPU is only enabled when the packaged runtime supports it. */
enum class InferenceBackend { CPU, GPU, NPU }

data class BackendCapability(
  val backend: InferenceBackend,
  val supported: Boolean,
  val reason: String? = null,
)

/** Metrics reported by MNN context or measured around the request; nullable when unavailable. */
data class GenerationStats(
  val requestedBackend: InferenceBackend,
  /** Null unless runtime placement is verified; a requested accelerator is never assumed actual. */
  val actualBackend: InferenceBackend?,
  val modelId: String,
  val promptTokens: Int?,
  val generatedTokens: Int?,
  val timeToFirstTokenMs: Long?,
  val prefillMs: Long?,
  val decodeMs: Long?,
  val tokensPerSecond: Double?,
  val totalMs: Long,
  val stopReason: String?,
  val threadCount: Int?,
  val precision: String?,
  val placementVerified: Boolean = false,
  val placementNote: String? = null,
  /** Last measured GPU operation time, not total GPU time for the whole request. */
  val lastGpuOperationMs: Double? = null,
  val gpuActivityObserved: Boolean = false,
  /** Optional synthetic-benchmark-only MNN attribution; host dispatch time, not kernel time. */
  val executionProfileJson: String? = null,
)

data class InferenceResult(val text: String, val stats: GenerationStats?)

data class ChatTurn(val role: String, val content: String)
