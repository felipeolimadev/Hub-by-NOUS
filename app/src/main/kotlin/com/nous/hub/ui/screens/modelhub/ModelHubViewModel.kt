package com.nous.hub.ui.screens.modelhub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nous.hub.data.ai.LocalInferenceEngine
import com.nous.hub.data.ai.LocalInferenceRepository
import com.nous.hub.data.log.AppLogs
import com.nous.hub.data.modelhub.CatalogPage
import com.nous.hub.data.modelhub.DownloadFileSpec
import com.nous.hub.data.modelhub.DownloadInfo
import com.nous.hub.data.modelhub.DownloadSpec
import com.nous.hub.data.modelhub.HubModel
import com.nous.hub.data.modelhub.HuggingFaceModelCatalog
import com.nous.hub.data.modelhub.InstalledModel
import com.nous.hub.data.modelhub.LocalModelLibraryRepository
import com.nous.hub.data.modelhub.ModelCatalogIds
import com.nous.hub.data.modelhub.ModelCompatibility
import com.nous.hub.data.modelhub.ModelDownloadManager
import com.nous.hub.data.modelhub.ModelFormat
import com.nous.hub.data.modelhub.ModelValidationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ModelHubUiState(
  val engine: LocalInferenceEngine = LocalInferenceEngine.MNN,
  val query: String = "",
  val page: CatalogPage? = null,
  val suggested: List<HubModel> = emptyList(),
  val loading: Boolean = false,
  val error: String? = null,
  val offset: Int = 0,
  val selectedModel: HubModel? = null,
  val isDetailOpen: Boolean = false,
  val installedModels: List<InstalledModel> = emptyList(),
  val activeModelId: String? = null,
  val readinessError: String? = null,
  val onnxRuntimeStatus: String? = null,
  val downloads: Map<String, DownloadInfo> = emptyMap(),
  val pendingRemoval: InstalledModel? = null,
  val message: String? = null,
) {
  fun downloadFor(repoId: String): DownloadInfo? = downloads[repoId]

  fun installedFor(repoId: String): InstalledModel? = installedModels.firstOrNull { it.repoId == repoId }

  val activeModel: InstalledModel?
    get() = installedModels.firstOrNull { it.repoId == activeModelId }
}

/**
 * Model Hub state.
 *
 * Download → verify → install → select → prepare is the only model path. Nothing is downloaded
 * implicitly, no package is converted between formats, and no engine fallback is ever performed.
 */
class ModelHubViewModel(
  private val inference: LocalInferenceRepository,
  private val library: LocalModelLibraryRepository,
  private val downloadManager: ModelDownloadManager,
  private val catalog: HuggingFaceModelCatalog = HuggingFaceModelCatalog(),
) : ViewModel() {
  private val _uiState = MutableStateFlow(ModelHubUiState())
  val uiState = _uiState.asStateFlow()

  init {
    _uiState.update { it.copy(engine = inference.selectedEngine.value) }
    AppLogs.event(
      "modelhub.open",
      "engine" to inference.selectedEngine.value.name,
      "model" to (inference.selectedModel.value?.repoId ?: "none"),
    )
    observeState()
    restoreSelection()
    loadSuggestions(inference.selectedEngine.value)
    viewModelScope.launch { library.refresh() }
  }

  private fun observeState() {
    viewModelScope.launch {
      inference.selectedEngine.collect { engine ->
        _uiState.update { it.copy(engine = engine, query = "", page = null, offset = 0, error = null) }
      }
    }
    viewModelScope.launch {
      inference.selectedModel.collect { model ->
        _uiState.update { it.copy(activeModelId = model?.repoId) }
      }
    }
    viewModelScope.launch {
      inference.readiness.collect { readiness ->
        _uiState.update { it.copy(readinessError = readiness.errorMessage) }
      }
    }
    viewModelScope.launch {
      inference.onnxDiagnostics.collect { diagnostics ->
        _uiState.update { it.copy(onnxRuntimeStatus = diagnostics?.summary()) }
      }
    }
    viewModelScope.launch {
      library.installedModels.collect { models ->
        _uiState.update { it.copy(installedModels = models) }
      }
    }
    viewModelScope.launch {
      downloadManager.downloads.collect { downloads ->
        _uiState.update { it.copy(downloads = downloads) }
      }
    }
    viewModelScope.launch {
      downloadManager.completions.collect { manifest -> onPackageInstalled(manifest) }
    }
  }

  private fun restoreSelection() {
    viewModelScope.launch {
      library.refresh()
      val selected = library.selectedInstalledModel() ?: return@launch
      if (inference.selectedEngine.value != selected.engine) inference.selectEngine(selected.engine)
      if (inference.selectedModel.value?.repoId != selected.repoId) inference.selectModel(selected)
    }
  }

  private fun loadSuggestions(engine: LocalInferenceEngine) {
    viewModelScope.launch {
      val repoId = when (engine) {
        LocalInferenceEngine.MNN -> ModelCatalogIds.LFM3_MNN_REPO
        LocalInferenceEngine.ONNX_NEUROPILOT -> ModelCatalogIds.LFM3_ONNX_REPO
      }
      try {
        val model = catalog.fetchModel(repoId, engine)
        _uiState.update { it.copy(suggested = listOfNotNull(model).filter { it.engine == engine }) }
        AppLogs.event(
          "modelhub.suggestions",
          "engine" to engine.name,
          "repo" to repoId,
          "count" to (if (model != null) 1 else 0),
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.w(TAG, "suggested model $repoId could not be read: ${error.message}")
        _uiState.update { it.copy(suggested = emptyList()) }
      }
    }
  }

  /** Selects an engine family. Never deletes or hides the other engine's installed models. */
  fun selectEngine(engine: LocalInferenceEngine) {
    if (_uiState.value.engine == engine) return
    viewModelScope.launch {
      val result = inference.selectEngine(engine)
      if (result.isFailure) {
        AppLogs.e(TAG, "engine ${engine.name} could not be selected", result.exceptionOrNull())
        _uiState.update { it.copy(error = result.exceptionOrNull()?.message ?: "Engine selection failed.") }
        return@launch
      }
      // Select the library's model for this engine when one is already chosen; otherwise the
      // selection stays empty and inference reports it explicitly.
      val selected = library.selectedInstalledModel()?.takeIf { it.engine == engine }
      inference.selectModel(selected)
      AppLogs.event(
        "modelhub.engine.select",
        "engine" to engine.name,
        "model" to (selected?.repoId ?: "none"),
      )
      _uiState.update {
        it.copy(
          engine = engine,
          query = "",
          page = null,
          offset = 0,
          error = null,
          selectedModel = null,
          isDetailOpen = false,
          message = if (selected == null) "No model selected for ${engine.displayName}." else null,
        )
      }
      loadSuggestions(engine)
    }
  }

  fun onQueryChanged(query: String) {
    _uiState.update { it.copy(query = query.take(MAX_QUERY_CHARS), page = null, offset = 0, error = null) }
  }

  fun search() {
    val current = _uiState.value
    if (current.query.isBlank()) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = true, error = null) }
      AppLogs.event(
        "modelhub.search",
        "engine" to current.engine.name,
        "queryChars" to current.query.length,
        "query" to current.query.take(MAX_LOGGED_QUERY_CHARS),
      )
      try {
        val page = catalog.search(current.query, current.engine, 0)
        _uiState.update { it.copy(page = page, offset = 0, loading = false) }
        AppLogs.event(
          "modelhub.search.result",
          "count" to page.models.size,
          "hasMore" to page.hasMore,
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.e(TAG, "Hugging Face search failed", error)
        _uiState.update {
          it.copy(loading = false, error = error.message ?: "Hugging Face search is unavailable.")
        }
      }
    }
  }

  fun loadMore() {
    val current = _uiState.value
    val existingPage = current.page ?: return
    if (current.loading || !existingPage.hasMore) return
    viewModelScope.launch {
      _uiState.update { it.copy(loading = true) }
      try {
        val nextOffset = current.offset + PAGE_SIZE
        val next = catalog.search(current.query, current.engine, nextOffset)
        _uiState.update {
          it.copy(page = CatalogPage(existingPage.models + next.models, next.hasMore), offset = nextOffset, loading = false)
        }
        AppLogs.event("modelhub.search.more", "offset" to nextOffset, "count" to next.models.size)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.w(TAG, "next search page failed: ${error.message}")
        _uiState.update { it.copy(error = "Could not load the next page.", loading = false) }
      }
    }
  }

  fun selectModel(model: HubModel) {
    AppLogs.event(
      "modelhub.model.select",
      "repo" to model.id,
      "engine" to model.engine.name,
      "compatibility" to model.compatibility.name,
    )
    _uiState.update { it.copy(selectedModel = model, isDetailOpen = true, message = null, error = null) }
    if (model.installFiles.all { it.bytes != null }) return
    // The search endpoint may omit per-file sizes; re-read the exact repository manifest so the
    // detail screen can list every file with its size before the user starts a download.
    viewModelScope.launch {
      try {
        val refreshed = catalog.fetchModel(model.id, model.engine) ?: return@launch
        if (_uiState.value.selectedModel?.id == refreshed.id) {
          _uiState.update { it.copy(selectedModel = refreshed) }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        // Keep the search metadata; the worker verifies sizes/hashes it actually receives.
      }
    }
  }

  fun clearSelection() {
    _uiState.update { it.copy(selectedModel = null, isDetailOpen = false) }
  }

  fun clearMessage() {
    _uiState.update { it.copy(message = null, error = null) }
  }

  /** Starts the complete, pinned manifest download for one catalog model. */
  fun startDownload(model: HubModel) {
    if (!model.canDownload) {
      AppLogs.w(TAG, "download refused for ${model.id}: ${model.explanation}")
      _uiState.update { it.copy(error = model.explanation) }
      return
    }
    val spec = model.toDownloadSpec()
    downloadManager.enqueue(spec)
    AppLogs.event(
      "download.enqueue",
      "repo" to model.id,
      "engine" to model.engine.name,
      "files" to spec.files.size,
      "totalBytes" to spec.totalBytes,
      "revision" to (model.revision ?: "main"),
    )
    _uiState.update {
      it.copy(message = "Downloading ${model.id}. Files are stored inside this app.", error = null)
    }
  }

  fun cancelDownload(repoId: String) {
    AppLogs.event("download.cancel", "repo" to repoId)
    downloadManager.cancel(repoId)
    _uiState.update { it.copy(message = "Download paused. Partial files are kept for resume.") }
  }

  fun retryDownload(repoId: String) {
    val known = downloadManager.spec(repoId)
    if (known != null) {
      AppLogs.event("download.retry", "repo" to repoId, "fromManifest" to false)
      downloadManager.retry(known)
      _uiState.update { it.copy(message = "Retrying $repoId.", error = null) }
      return
    }
    // After process death the in-memory spec is gone: re-read the public manifest first.
    viewModelScope.launch {
      try {
        val engine = _uiState.value.downloads[repoId]?.engine
          ?.let { runCatching { LocalInferenceEngine.valueOf(it) }.getOrNull() }
          ?: _uiState.value.engine
        val model = catalog.fetchModel(repoId, engine)
        if (model == null || !model.canDownload) {
          AppLogs.w(TAG, "retry refused for $repoId: the manifest is no longer downloadable")
          _uiState.update { it.copy(error = "The Hugging Face manifest for $repoId is no longer downloadable.") }
          return@launch
        }
        AppLogs.event("download.retry", "repo" to repoId, "fromManifest" to true)
        downloadManager.retry(model.toDownloadSpec())
        _uiState.update { it.copy(message = "Retrying $repoId.", error = null) }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.e(TAG, "download retry failed for $repoId", error)
        _uiState.update { it.copy(error = error.message ?: "Could not restart the download.") }
      }
    }
  }

  /** Makes an installed model the active inference model and prepares it. */
  fun selectInstalledModel(repoId: String) {
    viewModelScope.launch {
      val model = library.installedModel(repoId) ?: return@launch
      library.selectInstalledModel(repoId)
      if (inference.selectedEngine.value != model.engine) {
        val engineResult = inference.selectEngine(model.engine)
        if (engineResult.isFailure) {
          _uiState.update { it.copy(error = engineResult.exceptionOrNull()?.message ?: "Engine selection failed.") }
          return@launch
        }
      }
      inference.selectModel(library.installedModel(repoId) ?: model)
      val prepared = inference.prepare()
      AppLogs.event(
        "modelhub.model.activate",
        "repo" to model.repoId,
        "engine" to model.engine.name,
        "prepared" to prepared,
        "reason" to inference.readiness.value.errorMessage,
      )
      _uiState.update {
        it.copy(
          message = if (prepared) "Selected ${model.repoId}." else null,
          error = if (prepared) null else inference.readiness.value.errorMessage,
        )
      }
    }
  }

  fun requestRemoval(model: InstalledModel) {
    _uiState.update { it.copy(pendingRemoval = model) }
  }

  fun cancelRemoval() {
    _uiState.update { it.copy(pendingRemoval = null) }
  }

  /** Removes the downloaded files and the library record after explicit confirmation. */
  fun confirmRemoval() {
    val model = _uiState.value.pendingRemoval ?: return
    viewModelScope.launch {
      try {
        if (inference.selectedModel.value?.repoId == model.repoId) {
          inference.selectModel(null)
        }
        library.removeInstalledModel(model.repoId)
        downloadManager.removeInstalled(model.repoId)
        AppLogs.event("model.remove", "repo" to model.repoId, "engine" to model.engine.name, "bytes" to model.totalBytes)
        _uiState.update { it.copy(pendingRemoval = null, message = "Removed ${model.repoId}.") }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        AppLogs.e(TAG, "could not remove ${model.repoId}", error)
        _uiState.update {
          it.copy(pendingRemoval = null, error = error.message ?: "Could not remove ${model.repoId}.")
        }
      }
    }
  }

  fun dismissError() {
    _uiState.update { it.copy(error = null) }
  }

  private suspend fun onPackageInstalled(manifest: com.nous.hub.data.modelhub.InstalledPackageManifest) {
    AppLogs.event(
      "package.install",
      "repo" to manifest.repoId,
      "engine" to manifest.engine,
      "format" to manifest.format,
      "bytes" to manifest.totalBytes,
      "revision" to manifest.revision,
    )
    val engine = runCatching { LocalInferenceEngine.valueOf(manifest.engine) }.getOrNull()
    if (engine == null) {
      AppLogs.e(TAG, "installed package reported unknown engine ${manifest.engine}")
      _uiState.update { it.copy(error = "The installed package reported an unknown engine: ${manifest.engine}.") }
      return
    }
    val format = runCatching { ModelFormat.valueOf(manifest.format) }.getOrDefault(ModelFormat.UNKNOWN)
    val installed = InstalledModel(
      repoId = manifest.repoId,
      engine = engine,
      format = format.name,
      totalBytes = manifest.totalBytes,
      revision = manifest.revision,
      directory = downloadManager.installedDirectory(manifest.repoId)?.absolutePath,
      installedAtMs = manifest.installedAtMs,
      validationState = ModelValidationState.NOT_VALIDATED,
      compatibility = if (format == ModelFormat.MNN && manifest.repoId == ModelCatalogIds.LFM3_MNN_REPO) {
        ModelCompatibility.COMPATIBLE
      } else {
        ModelCompatibility.REQUIRES_VALIDATION
      },
      isSelected = true,
    )
    library.saveInstalledModel(installed)
    library.selectInstalledModel(manifest.repoId)
    if (inference.selectedEngine.value != engine) {
      val engineResult = inference.selectEngine(engine)
      if (engineResult.isFailure) {
        _uiState.update {
          it.copy(error = engineResult.exceptionOrNull()?.message ?: "Engine selection failed after install.")
        }
        return
      }
    }
    inference.selectModel(library.installedModel(manifest.repoId) ?: installed)
    val prepared = inference.prepare()
    AppLogs.event(
      "package.activate",
      "repo" to manifest.repoId,
      "prepared" to prepared,
      "reason" to inference.readiness.value.errorMessage,
    )
    _uiState.update {
      it.copy(
        isDetailOpen = false,
        selectedModel = null,
        message = if (prepared) {
          "${manifest.repoId} installed and selected."
        } else {
          "${manifest.repoId} installed. It cannot run yet; see the reason below."
        },
        error = if (prepared) null else inference.readiness.value.errorMessage,
      )
    }
  }

  private fun HubModel.toDownloadSpec(): DownloadSpec = DownloadSpec(
    repoId = id,
    engine = engine.name,
    format = format.name,
    revision = revision,
    files = installFiles.map { file ->
      DownloadFileSpec(
        path = file.path,
        url = HuggingFaceModelCatalog.downloadUrl(id, revision, file.path),
        bytes = file.bytes ?: -1L,
        sha256 = file.sha256,
      )
    },
  )

  private companion object {
    const val TAG = "ModelHub"
    const val PAGE_SIZE = 20
    const val MAX_QUERY_CHARS = 160
    const val MAX_LOGGED_QUERY_CHARS = 80
  }
}

private val LocalInferenceEngine.displayName: String
  get() = when (this) {
    LocalInferenceEngine.MNN -> "MNN"
    LocalInferenceEngine.ONNX_NEUROPILOT -> "ONNX Runtime · NeuroPilot"
  }
