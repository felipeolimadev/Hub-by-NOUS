package com.nous.hub.data.modelhub

import com.nous.hub.data.ai.LocalInferenceEngine

/** One file reported by the public Hugging Face tree metadata. */
data class HubFile(
  val path: String,
  val bytes: Long?,
  /** SHA-256 published by Hugging Face LFS (`lfs.sha256`, legacy `lfs.oid`), when stored through LFS. */
  val sha256: String? = null,
)

data class HubModel(
  val id: String,
  val revision: String?,
  val engine: LocalInferenceEngine,
  val format: ModelFormat,
  val files: List<HubFile>,
  val reportedBytes: Long?,
  val compatibility: ModelCompatibility,
  val explanation: String,
  /** Exactly the files that must land on disk for [engine], including external tensor data. */
  val installFiles: List<HubFile>,
  /** Subset of [installFiles] that the loader cannot work without. */
  val requiredPaths: Set<String>,
) {
  /** True only when the engine's complete required set is present in this repository. */
  val canDownload: Boolean
    get() = requiredPaths.isNotEmpty() && requiredPaths.all { required ->
      installFiles.any { it.path == required }
    }

  /** Total install size, when every file reported a size. */
  val installBytes: Long?
    get() = installFiles.mapNotNull(HubFile::bytes).takeIf { it.size == installFiles.size }?.sum()
}

enum class ModelCompatibility { COMPATIBLE, LIMITED, REQUIRES_VALIDATION, INCOMPATIBLE, INSUFFICIENT_METADATA }

/** Package family detected from the repository file list. Never conflated between engines. */
enum class ModelFormat { MNN, ONNX, GGUF, LITERT, UNKNOWN }

/** Outcome of assessing one repository for one engine. */
data class ModelPlan(
  val format: ModelFormat,
  val compatibility: ModelCompatibility,
  val explanation: String,
  val installFiles: List<HubFile>,
  val requiredPaths: Set<String>,
)

/**
 * Pure, engine-aware manifest planning for public Hugging Face repositories.
 *
 * Rules kept deliberately strict:
 *  - MNN requires the exact files the packaged MNN-LLM loader reads. An ONNX, GGUF or
 *    LiteRT repository is never treated as a loadable MNN package.
 *  - ONNX requires the graph plus **all** external tensor-data shards referenced by that
 *    graph name, plus a tokenizer and model config. Only one declared quantization variant
 *    is downloaded, never every variant in the repository.
 *  - Nothing is marked compatible from a file extension alone; unknown model families are
 *    [ModelCompatibility.REQUIRES_VALIDATION].
 */
object ModelPackagePlan {

  /** Files consumed by `MnnChatEngine` / the native MNN-LLM loader. */
  val MNN_REQUIRED_FILES = setOf(
    "config.json",
    "llm.mnn",
    "llm.mnn.weight",
    "llm_config.json",
    "tokenizer.mtok",
  )

  /** Repositories whose chat-template/precision adapter is exercised by this build. */
  val KNOWN_MNN_MODELS = setOf(ModelCatalogIds.LFM3_MNN_REPO)

  private val REPO_METADATA_FILES = setOf(".gitattributes")

  private val ONNX_ROOT_METADATA = setOf(
    "config.json",
    "generation_config.json",
    "chat_template.jinja",
    "chat_template.json",
    "special_tokens_map.json",
    "tokenizer.json",
    "tokenizer.model",
    "tokenizer_config.json",
    "tokenizer.mtok",
    "vocab.json",
    "vocab.txt",
    "merges.txt",
  )

  private val ONNX_VARIANT_PREFERENCE = listOf("q4f32", "q4f16", "q4", "int4", "q8f16", "q8", "int8")

  /** Plans the download for [engine]. Empty/absent manifests are reported as insufficient metadata. */
  fun plan(engine: LocalInferenceEngine, repoId: String, files: List<HubFile>): ModelPlan {
    if (files.isEmpty()) {
      return ModelPlan(
        format = ModelFormat.UNKNOWN,
        compatibility = ModelCompatibility.INSUFFICIENT_METADATA,
        explanation = "The Hub response did not include a file manifest.",
        installFiles = emptyList(),
        requiredPaths = emptySet(),
      )
    }
    return when (engine) {
      LocalInferenceEngine.MNN -> mnnPlan(repoId, files)
      LocalInferenceEngine.ONNX_NEUROPILOT -> onnxPlan(files)
    }
  }

  private fun mnnPlan(repoId: String, files: List<HubFile>): ModelPlan {
    val present = files.mapTo(mutableSetOf(), HubFile::path)
    val missing = MNN_REQUIRED_FILES.filterNot(present::contains)
    val format = detectFormat(files)

    if (missing.isNotEmpty()) {
      val reason = when (format) {
        ModelFormat.ONNX ->
          "This repository contains ONNX files. It is not an MNN package and cannot run on the MNN engine."
        ModelFormat.GGUF ->
          "This repository contains GGUF files. It is not an MNN package and cannot run on the MNN engine."
        ModelFormat.LITERT ->
          "This repository contains LiteRT files. It is not an MNN package and cannot run on the MNN engine."
        else ->
          "Missing MNN loader files: ${missing.joinToString(", ")}."
      }
      return ModelPlan(
        format = format,
        compatibility = ModelCompatibility.INCOMPATIBLE,
        explanation = reason,
        installFiles = emptyList(),
        requiredPaths = emptySet(),
      )
    }

    // Keep every file the repository declares (small metadata included, `.gitattributes` excluded)
    // so the installed directory is an exact, self-describing copy of the pinned revision.
    val installFiles = files.filterNot { it.path in REPO_METADATA_FILES }
    val compatibility = if (repoId in KNOWN_MNN_MODELS) {
      ModelCompatibility.COMPATIBLE
    } else {
      ModelCompatibility.REQUIRES_VALIDATION
    }
    val explanation = if (compatibility == ModelCompatibility.COMPATIBLE) {
      "All files required by the packaged MNN-LLM loader are present. The LFM3 chat template applies when the model config matches."
    } else {
      "All files required by the packaged MNN-LLM loader are present. This model family has no verified chat-template adapter yet, so prompts are passed through unchanged and behaviour must be validated on device."
    }
    return ModelPlan(
      format = ModelFormat.MNN,
      compatibility = compatibility,
      explanation = explanation,
      installFiles = installFiles,
      requiredPaths = MNN_REQUIRED_FILES,
    )
  }

  private fun onnxPlan(files: List<HubFile>): ModelPlan {
    val graphs = files.filter { it.path.endsWith(".onnx", ignoreCase = true) }
    if (graphs.isEmpty()) {
      val format = detectFormat(files)
      val reason = when (format) {
        ModelFormat.MNN -> "This repository contains an MNN package. It is not ONNX and cannot run on the ONNX engine."
        ModelFormat.GGUF -> "This repository contains GGUF files. It is not ONNX and cannot run on the ONNX engine."
        ModelFormat.LITERT -> "This repository contains LiteRT files. It is not ONNX and cannot run on the ONNX engine."
        else -> "No ONNX graph file is present in the repository manifest."
      }
      return ModelPlan(
        format = format,
        compatibility = ModelCompatibility.INCOMPATIBLE,
        explanation = reason,
        installFiles = emptyList(),
        requiredPaths = emptySet(),
      )
    }

    val graph = graphs.sortedWith(compareBy({ variantRank(it.path) }, { it.bytes ?: Long.MAX_VALUE }, { it.path }))
      .first()
    val graphBase = graph.path.substringBeforeLast('.')
    val graphDirectory = graph.path.substringBeforeLast('/', missingDelimiterValue = "")

    // ONNX external data is stored beside the graph under either `<graph>.data` or `<graph>_data[_N]`.
    val externalData = files.filter { file ->
      file.path != graph.path && file.path.startsWith("$graphBase.") && (
        file.path.contains(".onnx_data") || file.path.endsWith(".data") ||
          file.path.substringAfter("$graphBase.").startsWith("data")
        )
    }
    val tokenizer = files.filter { it.path in ONNX_ROOT_METADATA && it.path.contains("tokenizer") }
    val configFiles = files.filter { file ->
      (file.path == "config.json" || file.path == "$graphDirectory/config.json".trimStart('/'))
    }
    val rootMetadata = files.filter { it.path in ONNX_ROOT_METADATA }

    val installFiles = (listOf(graph) + externalData + tokenizer + configFiles + rootMetadata)
      .distinctBy(HubFile::path)
      .filterNot { it.path in REPO_METADATA_FILES }

    val required = linkedSetOf<String>()
    required += graph.path
    externalData.forEach { required += it.path }
    tokenizer.firstOrNull()?.let { required += it.path }
    configFiles.firstOrNull()?.let { required += it.path }

    val missing = buildList {
      if (tokenizer.isEmpty()) add("a tokenizer")
      if (configFiles.isEmpty()) add("config.json")
    }
    if (missing.isNotEmpty()) {
      return ModelPlan(
        format = ModelFormat.ONNX,
        compatibility = ModelCompatibility.INSUFFICIENT_METADATA,
        explanation = "The manifest is missing ${missing.joinToString(" and ")} for ${graph.path}.",
        installFiles = installFiles,
        requiredPaths = emptySet(),
      )
    }

    return ModelPlan(
      format = ModelFormat.ONNX,
      compatibility = ModelCompatibility.REQUIRES_VALIDATION,
      explanation = "Graph ${graph.path}" +
        (externalData.size.takeIf { it > 0 }?.let { " plus $it external data file(s)" } ?: "") +
        " and tokenizer/config are present. ONNX Runtime with the NeuroPilot provider is not packaged in this build, so the files can be installed but inference stays unavailable until the native runtime is provided.",
      installFiles = installFiles,
      requiredPaths = required,
    )
  }

  private fun variantRank(path: String): Int {
    val name = path.substringAfterLast('/').lowercase()
    val index = ONNX_VARIANT_PREFERENCE.indexOfFirst { name.contains(it) }
    return if (index >= 0) index else ONNX_VARIANT_PREFERENCE.size
  }

  /** Detects the dominant package family, independent of the engine being evaluated. */
  fun detectFormat(files: List<HubFile>): ModelFormat {
    val paths = files.map(HubFile::path)
    return when {
      paths.any { it.endsWith(".gguf", ignoreCase = true) } -> ModelFormat.GGUF
      paths.any { it == "llm.mnn" || it.endsWith(".mnn", ignoreCase = true) } -> ModelFormat.MNN
      paths.any { it.endsWith(".onnx", ignoreCase = true) } -> ModelFormat.ONNX
      paths.any { it.endsWith(".tflite", ignoreCase = true) || it.endsWith(".litertlm", ignoreCase = true) } ->
        ModelFormat.LITERT
      else -> ModelFormat.UNKNOWN
    }
  }
}

/** Public identifiers used by the Model Hub suggestions and the README/docs. */
object ModelCatalogIds {
  const val LFM3_MNN_REPO = "darkmaniac7/LFM3-1.7B-MNN"
  const val LFM3_MNN_REVISION = "fa89134e36b69aa288d375bc2851482e11043aab"
  const val LFM3_ONNX_REPO = "LiquidAI/LFM3-1.7B-ONNX"
}
