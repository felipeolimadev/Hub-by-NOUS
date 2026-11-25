package com.nous.hub.data.modelhub

import android.content.Context
import com.nous.hub.data.ai.LocalInferenceEngine
import com.nous.hub.data.persistence.KeyValueStore
import com.nous.hub.data.persistence.SharedPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Metadata persisted for each locally installed model, independent of the catalog engine. */
data class InstalledModel(
  val repoId: String,
  val engine: LocalInferenceEngine,
  val format: String,
  val quantization: String? = null,
  val architecture: String? = null,
  val totalBytes: Long = 0,
  val revision: String? = null,
  /** Absolute app-private directory holding the verified package. */
  val directory: String? = null,
  val files: List<HubFile> = emptyList(),
  val hashes: Map<String, String> = emptyMap(),
  val installedAtMs: Long = System.currentTimeMillis(),
  val validationState: ModelValidationState = ModelValidationState.NOT_VALIDATED,
  val compatibility: ModelCompatibility = ModelCompatibility.REQUIRES_VALIDATION,
  val isSelected: Boolean = false,
)

enum class ModelValidationState {
  NOT_VALIDATED,
  VALIDATED_OK,
  VALIDATION_FAILED,
}

/**
 * Persisted installed-model library.
 *
 * Engine switches never delete models: every engine's installations stay listed and selectable.
 * Removal is only ever performed through [removeInstalledModel], after an explicit user
 * confirmation in the UI.
 */
class LocalModelLibraryRepository(
  context: Context,
  private val store: KeyValueStore = SharedPreferencesStore(context.applicationContext, LIBRARY_FILE),
) {
  private val mutex = Mutex()

  private val _installedModels = MutableStateFlow<List<InstalledModel>>(emptyList())
  val installedModels: StateFlow<List<InstalledModel>> = _installedModels.asStateFlow()

  /** Re-reads persisted records into [installedModels]. */
  suspend fun refresh(): List<InstalledModel> = mutex.withLock {
    val models = withContext(Dispatchers.IO) { loadAll() }
    _installedModels.value = models
    models
  }

  /** Adds or updates an installed model. Never deletes existing models on engine switch. */
  suspend fun saveInstalledModel(model: InstalledModel) {
    mutex.withLock {
      withContext(Dispatchers.IO) {
        val ids = readIds() + model.repoId
        store.putStringSet(IDS_KEY, ids)
        store.putString(engineKey(model.repoId), model.engine.name)
        store.putString(formatKey(model.repoId), model.format)
        store.putString(revisionKey(model.repoId), model.revision ?: "")
        store.putString(totalBytesKey(model.repoId), model.totalBytes.toString())
        store.putString(installedAtKey(model.repoId), model.installedAtMs.toString())
        store.putString(validationStateKey(model.repoId), model.validationState.name)
        store.putString(compatibilityKey(model.repoId), model.compatibility.name)
        store.putBoolean(isSelectedKey(model.repoId), model.isSelected)
        store.putString(quantizationKey(model.repoId), model.quantization ?: "")
        store.putString(architectureKey(model.repoId), model.architecture ?: "")
        store.putString(directoryKey(model.repoId), model.directory ?: "")
        _installedModels.value = loadAll()
      }
    }
  }

  /** Removes an installed model after explicit confirmation. Engine switch never removes models. */
  suspend fun removeInstalledModel(repoId: String) {
    mutex.withLock {
      withContext(Dispatchers.IO) {
        store.putStringSet(IDS_KEY, readIds() - repoId)
        store.remove(engineKey(repoId))
        store.remove(formatKey(repoId))
        store.remove(revisionKey(repoId))
        store.remove(totalBytesKey(repoId))
        store.remove(installedAtKey(repoId))
        store.remove(validationStateKey(repoId))
        store.remove(compatibilityKey(repoId))
        store.remove(isSelectedKey(repoId))
        store.remove(quantizationKey(repoId))
        store.remove(architectureKey(repoId))
        store.remove(directoryKey(repoId))
        _installedModels.value = loadAll()
      }
    }
  }

  /** Selects a model as the active inference model; deselects all others. */
  suspend fun selectInstalledModel(repoId: String) {
    mutex.withLock {
      withContext(Dispatchers.IO) {
        for (id in readIds()) store.putBoolean(isSelectedKey(id), id == repoId)
        _installedModels.value = loadAll()
      }
    }
  }

  /** Returns the currently selected installed model, if any. */
  suspend fun selectedInstalledModel(): InstalledModel? = withContext(Dispatchers.IO) {
    loadAll().firstOrNull(InstalledModel::isSelected)
  }

  /** Returns installed models for a given engine (the library shows all engines regardless). */
  suspend fun installedModelsForEngine(engine: LocalInferenceEngine): List<InstalledModel> =
    withContext(Dispatchers.IO) { loadAll().filter { it.engine == engine } }

  suspend fun installedModel(repoId: String): InstalledModel? = withContext(Dispatchers.IO) {
    loadAll().firstOrNull { it.repoId == repoId }
  }

  private fun loadAll(): List<InstalledModel> = readIds()
    .mapNotNull(::readInstalledModel)
    .sortedByDescending(InstalledModel::installedAtMs)

  private fun readIds(): Set<String> = store.getStringSet(IDS_KEY) ?: emptySet()

  private fun readInstalledModel(id: String): InstalledModel? {
    val engine = store.getString(engineKey(id))
      ?.let { runCatching { LocalInferenceEngine.valueOf(it) }.getOrNull() }
      ?: return null
    return InstalledModel(
      repoId = id,
      engine = engine,
      format = store.getString(formatKey(id)) ?: "Not reported",
      quantization = store.getString(quantizationKey(id))?.takeIf(String::isNotBlank),
      architecture = store.getString(architectureKey(id))?.takeIf(String::isNotBlank),
      totalBytes = store.getString(totalBytesKey(id))?.toLongOrNull() ?: 0L,
      revision = store.getString(revisionKey(id))?.takeIf(String::isNotBlank),
      directory = store.getString(directoryKey(id))?.takeIf(String::isNotBlank),
      installedAtMs = store.getString(installedAtKey(id))?.toLongOrNull() ?: System.currentTimeMillis(),
      validationState = runCatching {
        ModelValidationState.valueOf(store.getString(validationStateKey(id)) ?: ModelValidationState.NOT_VALIDATED.name)
      }.getOrDefault(ModelValidationState.NOT_VALIDATED),
      compatibility = runCatching {
        ModelCompatibility.valueOf(store.getString(compatibilityKey(id)) ?: ModelCompatibility.REQUIRES_VALIDATION.name)
      }.getOrDefault(ModelCompatibility.REQUIRES_VALIDATION),
      isSelected = store.getBoolean(isSelectedKey(id), false),
    )
  }

  companion object {
    const val LIBRARY_FILE = "nous_model_library"
    const val IDS_KEY = "installed_model_ids"

    private fun engineKey(id: String) = "engine_$id"
    private fun formatKey(id: String) = "format_$id"
    private fun revisionKey(id: String) = "revision_$id"
    private fun totalBytesKey(id: String) = "totalBytes_$id"
    private fun installedAtKey(id: String) = "installedAt_$id"
    private fun validationStateKey(id: String) = "validationState_$id"
    private fun compatibilityKey(id: String) = "compatibility_$id"
    private fun isSelectedKey(id: String) = "isSelected_$id"
    private fun quantizationKey(id: String) = "quantization_$id"
    private fun architectureKey(id: String) = "architecture_$id"
    private fun directoryKey(id: String) = "directory_$id"
  }
}
