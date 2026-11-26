package com.nous.hub.data.modelhub

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.nous.hub.data.log.AppLogs
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Resumable, verified Hugging Face package downloader.
 *
 * One work request downloads the complete manifest of one repository revision into
 * `filesDir/models/.staging/<repo>`; only after every file verifies does [ModelPackageStore]
 * move it into `filesDir/models/<repo>`. HTTP Range resumes from partial `.part` files across
 * app restarts and WorkManager retries. Model weights are never bundled in the APK.
 */
class ModelDownloadWorker(
  context: Context,
  params: WorkerParameters,
) : CoroutineWorker(context, params) {

  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  override suspend fun doWork(): ListenableWorker.Result {
    // WorkManager can run before (or without) MainActivity; make sure the durable logger and
    // its previous-session rotation exist in this process too.
    AppLogs.install(applicationContext)
    val specJson = inputData.getString(KEY_SPEC)
      ?: return permanentFailure("The download request is missing its file manifest.")
    val spec = runCatching { json.decodeFromString(DownloadSpec.serializer(), specJson) }.getOrNull()
      ?: return permanentFailure("The download request manifest could not be read.")
    if (spec.files.isEmpty()) return permanentFailure("The download request contains no files.")

    AppLogs.event(
      "worker.start",
      "repo" to spec.repoId,
      "engine" to spec.engine,
      "format" to spec.format,
      "files" to spec.files.size,
      "totalBytes" to spec.totalBytes,
      "attempt" to runAttemptCount,
    )

    val store = ModelPackageStore(File(applicationContext.filesDir, MODELS_DIRECTORY))
    val staging = store.stagingDirectory(spec.repoId)
    for (file in spec.files) {
      if (ModelPackageStore.safeChild(staging, file.path) == null) {
        return permanentFailure("The repository returned an unsafe file path: ${file.path}")
      }
    }

    return try {
      store.root.mkdirs()
      val alreadyStaged = store.stagedBytes(spec.repoId, spec)
      val missingBytes = (spec.totalBytes - alreadyStaged).coerceAtLeast(0L)
      val usable = store.usableSpaceBytes()
      if (usable in 1 until missingBytes + FREE_SPACE_MARGIN_BYTES) {
        AppLogs.e(
          "Download",
          "not enough free space for ${spec.repoId}: need ${formatBytes(missingBytes)}, have ${formatBytes(usable)}",
        )
        return permanentFailure(
          "Not enough free space: ${formatBytes(missingBytes)} still needed, ${formatBytes(usable)} available.",
        )
      }

      val alreadyComplete = spec.files.filter { file ->
        val staged = ModelPackageStore.safeChild(staging, file.path)
        staged != null && staged.isFile && file.bytes >= 0L && staged.length() == file.bytes
      }.sumOf { it.bytes.coerceAtLeast(0L) }
      var completedBytes = alreadyComplete

      for ((index, file) in spec.files.withIndex()) {
        val staged = ModelPackageStore.safeChild(staging, file.path)
          ?: return permanentFailure("The repository returned an unsafe file path: ${file.path}")
        if (staged.isFile && file.bytes >= 0L && staged.length() == file.bytes) {
          reportProgress(spec, completedBytes, index, "downloading", 0L)
          continue
        }
        reportProgress(spec, completedBytes, index, "downloading", 0L)
        val size = withContext(Dispatchers.IO) {
          downloadFile(file, staging) { fileBytes ->
            reportProgress(spec, completedBytes, index, "downloading", fileBytes)
          }
        }
        completedBytes += size
        AppLogs.event("worker.file.done", "path" to file.path, "bytes" to size, "index" to index)
        reportProgress(spec, completedBytes, index, "downloading", 0L)
      }

      reportProgress(spec, completedBytes, spec.files.lastIndex, "verifying", 0L)
      AppLogs.event("worker.verify", "repo" to spec.repoId, "bytes" to completedBytes)
      val manifest = withContext(Dispatchers.IO) { store.commit(spec.repoId, spec) }
      AppLogs.event(
        "worker.complete",
        "repo" to manifest.repoId,
        "engine" to manifest.engine,
        "bytes" to manifest.totalBytes,
        "files" to manifest.files.size,
      )
      ListenableWorker.Result.success(
        workDataOf(
          KEY_REPO_ID to manifest.repoId,
          KEY_ENGINE to manifest.engine,
          KEY_FORMAT to manifest.format,
          KEY_REVISION to (manifest.revision ?: ""),
          KEY_TOTAL_BYTES to manifest.totalBytes,
          KEY_INSTALLED_AT_MS to manifest.installedAtMs,
          KEY_STATUS to STATUS_COMPLETED,
        ),
      )
    } catch (cancelled: CancellationException) {
      // WorkManager owns cancellation (pause/cancel). Partial `.part` files are kept for resume.
      AppLogs.event("worker.cancel", "repo" to spec.repoId)
      throw cancelled
    } catch (error: IOException) {
      if (error.isTransientNetworkFailure() && runAttemptCount < MAX_NETWORK_ATTEMPTS) {
        AppLogs.w("Download", "transient network failure for ${spec.repoId}; retrying", error)
        ListenableWorker.Result.retry()
      } else {
        AppLogs.e("Download", "download failed for ${spec.repoId}: ${error.message}", error)
        permanentFailure(error.message ?: "The download failed.")
      }
    } catch (error: Exception) {
      AppLogs.e("Download", "download threw for ${spec.repoId}", error)
      permanentFailure(error.message ?: error.javaClass.simpleName)
    }
  }

  /**
   * Downloads one file into `<staging>/<path>.part`, resuming with an HTTP Range request when a
   * partial file exists. The file is verified for exact size and SHA-256 (when published) before
   * it is renamed into the staging tree. Returns the number of verified bytes.
   */
  private suspend fun downloadFile(
    file: DownloadFileSpec,
    stagingRoot: File,
    onProgress: suspend (Long) -> Unit,
  ): Long {
    val target = ModelPackageStore.safeChild(stagingRoot, file.path)
      ?: throw IOException("Unsafe file path: ${file.path}")
    target.parentFile?.mkdirs()
    val part = File(target.absolutePath + ModelPackageStore.PART_SUFFIX)

    if (target.isFile) {
      if (file.bytes >= 0L && target.length() == file.bytes &&
        (file.sha256 == null || ModelPackageStore.sha256(target).equals(file.sha256, ignoreCase = true))
      ) {
        return target.length()
      }
      target.delete()
    }
    if (part.isFile && file.bytes >= 0L && part.length() > file.bytes) {
      part.delete()
    }
    if (part.isFile && file.bytes >= 0L && part.length() == file.bytes) {
      val digest = ModelPackageStore.sha256(part)
      if (file.sha256 == null || digest.equals(file.sha256, ignoreCase = true)) {
        if (!part.renameTo(target)) throw IOException("Could not finalize ${file.path}.")
        return target.length()
      }
      part.delete()
    }

    var existing = if (part.isFile) part.length() else 0L
    val connection = openWithRedirects(file.url, rangeStart = existing)
    try {
      val code = connection.responseCode
      AppLogs.event(
        "http.hf.file",
        "status" to code,
        "path" to file.path,
        "expectedBytes" to file.bytes,
        "resumeFrom" to existing,
      )
      if (code == HttpURLConnection.HTTP_OK && existing > 0L) {
        // The origin ignored the Range request: restart this file from zero.
        existing = 0L
      } else if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
        val hint = when (code) {
          HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN ->
            " The repository may be gated or require accepting its license on Hugging Face."
          HttpURLConnection.HTTP_NOT_FOUND ->
            " The file or revision no longer exists on Hugging Face."
          else -> ""
        }
        throw IOException("HTTP $code while downloading ${file.path}.$hint")
      }

      var downloaded = existing
      var lastReport = System.currentTimeMillis()
      connection.inputStream.use { input: InputStream ->
        FileOutputStream(part, existing > 0L).use { output ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            downloaded += read
            val now = System.currentTimeMillis()
            if (now - lastReport >= PROGRESS_INTERVAL_MS) {
              onProgress(downloaded)
              lastReport = now
            }
          }
          output.flush()
        }
      }
    } finally {
      runCatching { connection.disconnect() }
    }

    val actual = part.length()
    if (file.bytes >= 0L && actual != file.bytes) {
      part.delete()
      throw IOException("Size mismatch for ${file.path}: expected ${file.bytes}, got $actual.")
    }
    val digest = ModelPackageStore.sha256(part)
    if (file.sha256 != null && !digest.equals(file.sha256, ignoreCase = true)) {
      part.delete()
      throw IOException("SHA-256 mismatch for ${file.path}; the partial file was discarded.")
    }
    if (!part.renameTo(target)) throw IOException("Could not finalize ${file.path}.")
    return target.length()
  }

  /** Follows Hugging Face's redirect to its CDN while preserving Range and identifying headers. */
  private fun openWithRedirects(url: String, rangeStart: Long): HttpURLConnection {
    var current = url
    repeat(MAX_REDIRECTS) {
      val connection = (URL(current).openConnection() as? HttpURLConnection)
        ?: throw IOException("Unsupported download URL.")
      connection.instanceFollowRedirects = false
      connection.connectTimeout = 20_000
      connection.readTimeout = 60_000
      connection.requestMethod = "GET"
      connection.setRequestProperty("Accept", "*/*")
      connection.setRequestProperty("User-Agent", HuggingFaceModelCatalog.USER_AGENT)
      if (rangeStart > 0L) connection.setRequestProperty("Range", "bytes=$rangeStart-")
      val code = connection.responseCode
      if (code in 300..399) {
        val location = connection.getHeaderField("Location")
        connection.disconnect()
        if (location.isNullOrBlank()) throw IOException("Redirect without a target location.")
        current = URL(URL(current), location).toString()
        return@repeat
      }
      return connection
    }
    throw IOException("Too many redirects while contacting Hugging Face.")
  }

  private suspend fun reportProgress(
    spec: DownloadSpec,
    completedBytes: Long,
    fileIndex: Int,
    status: String,
    currentFileBytes: Long,
  ) {
    val total = spec.totalBytes.coerceAtLeast(0L)
    val downloaded = (completedBytes + currentFileBytes).coerceIn(0L, total.takeIf { it > 0 } ?: Long.MAX_VALUE)
    val progress = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0f
    setProgress(
      workDataOf(
        KEY_REPO_ID to spec.repoId,
        KEY_ENGINE to spec.engine,
        KEY_REVISION to (spec.revision ?: ""),
        KEY_FILE_PATH to (spec.files.getOrNull(fileIndex)?.path ?: ""),
        KEY_CURRENT_FILE_INDEX to fileIndex,
        KEY_TOTAL_FILES to spec.files.size,
        KEY_DOWNLOADED_BYTES to downloaded,
        KEY_TOTAL_BYTES to total,
        KEY_PROGRESS to progress.coerceIn(0f, 1f),
        KEY_STATUS to status,
      ),
    )
  }

  private fun permanentFailure(message: String): ListenableWorker.Result =
    ListenableWorker.Result.failure(workDataOf(KEY_STATUS to STATUS_FAILED, KEY_ERROR to message))

  private fun IOException.isTransientNetworkFailure(): Boolean =
    this is SocketTimeoutException || this is UnknownHostException || message?.contains("timed out") == true

  private fun workDataOf(vararg pairs: Pair<String, Any?>): Data = Data.Builder().apply {
    for ((key, value) in pairs) {
      when (value) {
        null -> Unit
        is String -> putString(key, value)
        is Int -> putInt(key, value)
        is Long -> putLong(key, value)
        is Float -> putFloat(key, value)
        is Boolean -> putBoolean(key, value)
        else -> putString(key, value.toString())
      }
    }
  }.build()

  private fun formatBytes(bytes: Long): String = when {
    bytes < 1_000_000_000L -> String.format(java.util.Locale.ROOT, "%.0f MB", bytes / 1_000_000.0)
    else -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1_000_000_000.0)
  }

  companion object {
    const val MODELS_DIRECTORY = "models"

    const val KEY_SPEC = "spec_json"
    const val KEY_REPO_ID = "repo_id"
    const val KEY_ENGINE = "engine"
    const val KEY_FORMAT = "format"
    const val KEY_REVISION = "revision"
    const val KEY_FILE_PATH = "file_path"
    const val KEY_CURRENT_FILE_INDEX = "current_file_index"
    const val KEY_TOTAL_FILES = "total_files"
    const val KEY_DOWNLOADED_BYTES = "downloaded_bytes"
    const val KEY_TOTAL_BYTES = "total_bytes"
    const val KEY_PROGRESS = "progress"
    const val KEY_STATUS = "status"
    const val KEY_ERROR = "error"
    const val KEY_INSTALLED_AT_MS = "installed_at_ms"

    const val STATUS_DOWNLOADING = "downloading"
    const val STATUS_VERIFYING = "verifying"
    const val STATUS_COMPLETED = "completed"
    const val STATUS_FAILED = "failed"

    const val WORK_PREFIX = "nous_model_download_"
    const val TAG_ALL = "nous_model_download"
    const val TAG_REPO_PREFIX = "nous_repo="
    const val TAG_ENGINE_PREFIX = "nous_engine="

    private const val MAX_REDIRECTS = 6
    private const val MAX_NETWORK_ATTEMPTS = 3
    private const val PROGRESS_INTERVAL_MS = 500L
    private const val FREE_SPACE_MARGIN_BYTES = 100L * 1024 * 1024
  }
}
