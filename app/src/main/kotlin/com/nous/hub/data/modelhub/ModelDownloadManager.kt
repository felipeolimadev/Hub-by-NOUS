package com.nous.hub.data.modelhub

import android.content.Context
import androidx.work.BackoffPolicy
import com.nous.hub.data.log.AppLogs
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

enum class DownloadStatus {
  QUEUED,
  DOWNLOADING,
  VERIFYING,
  COMPLETED,
  FAILED,
  CANCELLED,
}

/** One repository download as reported by WorkManager. */
data class DownloadInfo(
  val repoId: String,
  val engine: String,
  val revision: String?,
  val status: DownloadStatus,
  val progress: Float,
  val downloadedBytes: Long,
  val totalBytes: Long,
  val error: String?,
  val filePath: String,
  val currentFileIndex: Int,
  val totalFiles: Int,
  val state: WorkInfo.State,
) {
  val isActive: Boolean get() = state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.RUNNING

  val isTerminal: Boolean
    get() = state == WorkInfo.State.SUCCEEDED || state == WorkInfo.State.FAILED || state == WorkInfo.State.CANCELLED
}

/**
 * Owns persistent Hugging Face package downloads.
 *
 * Every repository has at most one unique work request. Completion is emitted only after
 * [ModelDownloadWorker] verified and committed the package; consumers then persist the
 * installed model and make it the active inference model. No engine fallback is performed here.
 */
class ModelDownloadManager(
  context: Context,
  private val store: ModelPackageStore = ModelPackageStore(File(context.filesDir, ModelDownloadWorker.MODELS_DIRECTORY)),
) {
  private val workManager = WorkManager.getInstance(context.applicationContext)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  private val _downloads = MutableStateFlow<Map<String, DownloadInfo>>(emptyMap())
  val downloads: StateFlow<Map<String, DownloadInfo>> = _downloads.asStateFlow()

  private val _completions = MutableSharedFlow<InstalledPackageManifest>(extraBufferCapacity = 8)
  val completions: SharedFlow<InstalledPackageManifest> = _completions.asSharedFlow()

  /** In-memory specs, used to retry without re-querying Hugging Face in this process. */
  private val specs = ConcurrentHashMap<String, DownloadSpec>()
  private val reportedCompletions = ConcurrentHashMap.newKeySet<String>()
  private val lastLoggedStatus = ConcurrentHashMap<String, String>()
  private val lastProgressLogAt = ConcurrentHashMap<String, Long>()
  private var pollJob: kotlinx.coroutines.Job? = null

  init {
    startPolling()
  }

  /**
   * WorkManager 2.9 has no Kotlin Flow query API. This polls while a download is queued/running;
   * the first query also restores downloads started in a previous process.
   */
  private fun startPolling() {
    if (pollJob?.isActive == true) return
    pollJob = scope.launch {
      while (isActive) {
        // Blocking get() on the IO dispatcher: WorkManager 2.9 exposes this query only as a
        // ListenableFuture, and its `await` helper is a library-internal (RestrictedApi) API.
        val infos = withContext(Dispatchers.IO) {
          runCatching { workManager.getWorkInfosByTag(ModelDownloadWorker.TAG_ALL).get() }.getOrNull()
        }
        if (infos != null) publish(infos)
        val active = infos?.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } == true
        if (!active) break
        delay(POLL_ACTIVE_MS)
      }
    }
  }

  /** Enqueues a complete package download. An in-flight request for the same repo is kept. */
  fun enqueue(spec: DownloadSpec): String {
    specs[spec.repoId] = spec
    val request = buildRequest(spec)
    workManager.enqueueUniqueWork(uniqueName(spec.repoId), ExistingWorkPolicy.KEEP, request)
    AppLogs.event(
      "download.work.enqueue",
      "repo" to spec.repoId,
      "engine" to spec.engine,
      "files" to spec.files.size,
      "totalBytes" to spec.totalBytes,
      "revision" to (spec.revision ?: "main"),
    )
    startPolling()
    return request.id.toString()
  }

  /** Replaces a failed/cancelled request with a fresh attempt of the same manifest. */
  fun retry(spec: DownloadSpec): String {
    specs[spec.repoId] = spec
    val request = buildRequest(spec)
    workManager.enqueueUniqueWork(uniqueName(spec.repoId), ExistingWorkPolicy.REPLACE, request)
    AppLogs.event("download.work.retry", "repo" to spec.repoId, "files" to spec.files.size)
    startPolling()
    return request.id.toString()
  }

  /** Pauses (cancels) a download. Completed files and `.part` data stay for resume. */
  fun cancel(repoId: String) {
    AppLogs.event("download.work.cancel", "repo" to repoId)
    workManager.cancelUniqueWork(uniqueName(repoId))
  }

  /** The last spec enqueued in this process, if any. */
  fun spec(repoId: String): DownloadSpec? = specs[repoId]

  /** True when [repoId] already has a verified package on disk. */
  fun isInstalled(repoId: String): Boolean = store.installedDirectory(repoId) != null

  /** The verified app-private directory for [repoId], or null when incomplete/absent. */
  fun installedDirectory(repoId: String): File? = store.installedDirectory(repoId)

  /** Cancels any pending work and deletes both the installed package and its staging tree. */
  fun removeInstalled(repoId: String) {
    workManager.cancelUniqueWork(uniqueName(repoId))
    specs.remove(repoId)
    store.remove(repoId)
    lastLoggedStatus.remove(repoId)
    lastProgressLogAt.remove(repoId)
    AppLogs.event("download.remove", "repo" to repoId)
  }

  private fun buildRequest(spec: DownloadSpec) =
    OneTimeWorkRequestBuilder<ModelDownloadWorker>()
      .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
      .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
      .setInputData(workDataOf(ModelDownloadWorker.KEY_SPEC to json.encodeToString(DownloadSpec.serializer(), spec)))
      .addTag(ModelDownloadWorker.TAG_ALL)
      .addTag(ModelDownloadWorker.TAG_REPO_PREFIX + spec.repoId)
      .addTag(ModelDownloadWorker.TAG_ENGINE_PREFIX + spec.engine)
      .build()

  private suspend fun publish(infos: List<WorkInfo>) {
    val grouped = infos
      .mapNotNull { info ->
        val repoId = info.tags.firstOrNull { it.startsWith(ModelDownloadWorker.TAG_REPO_PREFIX) }
          ?.removePrefix(ModelDownloadWorker.TAG_REPO_PREFIX)
          ?.takeIf(String::isNotBlank)
        repoId?.let { it to info }
      }
      .groupBy({ it.first }, { it.second })

    val latest = grouped.mapValues { (_, candidates) ->
      candidates.maxWithOrNull(
        compareBy<WorkInfo> { statePriority(it.state) }.thenBy { it.runAttemptCount },
      )!!
    }

    // Emit install events for newly succeeded work only, on a single pass.
    for ((repoId, info) in latest) {
      if (info.state == WorkInfo.State.SUCCEEDED && reportedCompletions.add(info.id.toString())) {
        val manifest = withContext(Dispatchers.IO) { store.readManifest(repoId) }
        if (manifest != null) _completions.emit(manifest)
      }
    }

    _downloads.value = latest.mapValues { (repoId, info) ->
      val data = when (info.state) {
        WorkInfo.State.RUNNING -> info.progress
        else -> info.outputData
      }.takeIf { it.keyValueMap.isNotEmpty() } ?: info.progress
      val engineTag = info.tags.firstOrNull { it.startsWith(ModelDownloadWorker.TAG_ENGINE_PREFIX) }
        ?.removePrefix(ModelDownloadWorker.TAG_ENGINE_PREFIX)
        .orEmpty()
      DownloadInfo(
        repoId = repoId,
        engine = data.getString(ModelDownloadWorker.KEY_ENGINE) ?: engineTag,
        revision = data.getString(ModelDownloadWorker.KEY_REVISION)?.takeIf(String::isNotBlank)
          ?: specs[repoId]?.revision,
        status = statusOf(info, data.getString(ModelDownloadWorker.KEY_STATUS)),
        progress = data.getFloat(ModelDownloadWorker.KEY_PROGRESS, 0f).coerceIn(0f, 1f),
        downloadedBytes = data.getLong(ModelDownloadWorker.KEY_DOWNLOADED_BYTES, 0L),
        totalBytes = data.getLong(ModelDownloadWorker.KEY_TOTAL_BYTES, -1L),
        error = data.getString(ModelDownloadWorker.KEY_ERROR),
        filePath = data.getString(ModelDownloadWorker.KEY_FILE_PATH).orEmpty(),
        currentFileIndex = data.getInt(ModelDownloadWorker.KEY_CURRENT_FILE_INDEX, 0),
        totalFiles = data.getInt(ModelDownloadWorker.KEY_TOTAL_FILES, 1),
        state = info.state,
      )
    }
    logDownloadStates(_downloads.value)
  }

  /**
   * Status transitions always produce one line; progress is sampled at most once per second
   * per repository so the log stays readable during multi-gigabyte downloads.
   */
  private fun logDownloadStates(downloads: Map<String, DownloadInfo>) {
    val now = System.currentTimeMillis()
    for ((repoId, info) in downloads) {
      val previous = lastLoggedStatus.put(repoId, info.status.name)
      if (previous != info.status.name) {
        AppLogs.event(
          "download.state",
          "repo" to repoId,
          "status" to info.status.name,
          "progress" to percent(info.progress),
          "downloadedBytes" to info.downloadedBytes,
          "totalBytes" to info.totalBytes,
          "fileIndex" to info.currentFileIndex,
          "totalFiles" to info.totalFiles,
          "error" to info.error,
        )
      } else if (info.status == DownloadStatus.DOWNLOADING) {
        val last = lastProgressLogAt[repoId] ?: 0L
        if (now - last >= PROGRESS_LOG_INTERVAL_MS) {
          lastProgressLogAt[repoId] = now
          AppLogs.event(
            "download.progress",
            "repo" to repoId,
            "progress" to percent(info.progress),
            "downloadedBytes" to info.downloadedBytes,
            "totalBytes" to info.totalBytes,
          )
        }
      }
    }
  }

  private fun percent(value: Float): String = String.format(Locale.ROOT, "%.2f", value)

  private fun statusOf(info: WorkInfo, reported: String?): DownloadStatus = when (info.state) {
    WorkInfo.State.ENQUEUED -> DownloadStatus.QUEUED
    WorkInfo.State.RUNNING -> when (reported) {
      ModelDownloadWorker.STATUS_VERIFYING -> DownloadStatus.VERIFYING
      else -> DownloadStatus.DOWNLOADING
    }
    WorkInfo.State.SUCCEEDED -> DownloadStatus.COMPLETED
    WorkInfo.State.CANCELLED -> DownloadStatus.CANCELLED
    WorkInfo.State.FAILED -> DownloadStatus.FAILED
    WorkInfo.State.BLOCKED -> DownloadStatus.QUEUED
  }

  private fun statePriority(state: WorkInfo.State): Int = when (state) {
    WorkInfo.State.RUNNING -> 6
    WorkInfo.State.ENQUEUED -> 5
    WorkInfo.State.BLOCKED -> 4
    WorkInfo.State.SUCCEEDED -> 3
    WorkInfo.State.FAILED -> 2
    WorkInfo.State.CANCELLED -> 1
  }

  private fun uniqueName(repoId: String) = ModelDownloadWorker.WORK_PREFIX + repoId.replace('/', '_')

  private companion object {
    const val POLL_ACTIVE_MS = 1_000L
    const val PROGRESS_LOG_INTERVAL_MS = 1_000L
  }
}
