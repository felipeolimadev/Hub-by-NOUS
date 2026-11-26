package com.nous.hub.data.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Evidence reported by the ONNX Runtime JNI bridge (`nativeDiagnostics`).
 *
 * This mirrors the JSON emitted by `app/src/main/cpp/onnx_chat_jni.cpp` exactly. It is the only
 * source of truth for whether the NeuroPilot plugin EP registered, which devices it enumerated
 * and whether a session was created. "NPU accelerated" must never be claimed from the packaged
 * provider alone: only [neuroPilotAttached] plus a session is evidence that ORT accepted the EP.
 */
@Serializable
data class OnnxRuntimeDiagnostics(
  val ortVersion: String = "",
  val providerLoaded: Boolean = false,
  val envCreated: Boolean = false,
  val epDeviceCount: Int = 0,
  val epDeviceNames: List<String> = emptyList(),
  val epDeviceVendors: List<String> = emptyList(),
  val epDeviceTypes: List<String> = emptyList(),
  val sessionCreated: Boolean = false,
  val providerNames: List<String> = emptyList(),
  val epAppended: Boolean = false,
  val sessionEpInputCount: Int = 0,
  val epRegistrationName: String = "",
  val generationSupported: Boolean = false,
  val lastError: String = "",
) {
  /** True only when the plugin EP registered, reported a device and was attached to a session. */
  val neuroPilotAttached: Boolean
    get() = providerLoaded && epDeviceCount > 0 && epAppended && sessionCreated

  /** One-line, non-claiming status for Model Hub / Chat. */
  fun summary(): String {
    val runtime = "ONNX Runtime ${ortVersion.ifBlank { "version not reported" }}"
    return when {
      !envCreated -> "$runtime: environment not created. ${lastError.ifBlank { "No detail was reported." }}"
      !providerLoaded -> "$runtime: NeuroPilot plugin EP not registered. ${lastError.ifBlank { "No detail was reported." }}"
      neuroPilotAttached -> {
        val devices = epDeviceNames.distinct().joinToString().ifBlank { "unnamed EP device" }
        val types = epDeviceTypes.distinct().joinToString().ifBlank { "type not reported" }
        "$runtime: NeuroPilot EP attached ($devices · $types · $epDeviceCount device(s)) and a session " +
          "was created. Token generation is not implemented yet, so no inference has run."
      }
      sessionCreated -> {
        "$runtime: a session was created without a NeuroPilot EP device" +
          (if (epDeviceCount > 0) " ($epDeviceCount device(s) enumerated)." else ".") +
          " ${lastError.ifBlank { "No CPU-is-NPU claim is made." }}"
      }
      else -> "$runtime: no session was created. ${lastError.ifBlank { "No detail was reported." }}"
    }
  }

  companion object {
    private val json = Json { ignoreUnknownKeys = true }

    /** Parses the native JSON, returning null when the bridge reported nothing usable. */
    fun parse(raw: String?): OnnxRuntimeDiagnostics? {
      val value = raw?.takeIf { it.isNotBlank() } ?: return null
      return runCatching { json.decodeFromString<OnnxRuntimeDiagnostics>(value) }.getOrNull()
    }
  }
}
