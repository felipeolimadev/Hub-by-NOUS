package com.nous.hub.data.modeldelivery

import android.app.Activity
import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.android.play.core.assetpacks.AssetPackManager
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.android.play.core.assetpacks.AssetPackState
import com.google.android.play.core.assetpacks.AssetPackStateUpdateListener
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import com.google.android.play.core.ktx.packStates
import com.google.android.play.core.ktx.requestFetch
import com.google.android.play.core.ktx.requestPackStates
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ModelDescriptor(
  val id: String,
  val displayName: String,
  val totalBytes: Long,
  val sourceUrl: String?,
  val licenseName: String?,
  val licenseUrl: String?,
)

enum class DeliveryStatus {
  NOT_DOWNLOADED,
  PENDING,
  DOWNLOADING,
  TRANSFERRING,
  WAITING_FOR_WIFI,
  REQUIRES_USER_CONFIRMATION,
  INSTALLED,
  CANCELLED,
  FAILED,
}

data class DeliveryState(
  val status: DeliveryStatus = DeliveryStatus.NOT_DOWNLOADED,
  val progress: Float = 0f,
  val downloadedBytes: Long = 0L,
  val totalBytes: Long = 1_307_151_774L,
  val message: String = "Download the on-device model to start chatting.",
  val errorMessage: String? = null,
) {
  val isDownloading: Boolean
    get() = status == DeliveryStatus.PENDING ||
      status == DeliveryStatus.DOWNLOADING ||
      status == DeliveryStatus.TRANSFERRING

  val isInstalled: Boolean
    get() = status == DeliveryStatus.INSTALLED
}

/**
 * Owns Play Asset Delivery for the LFM3 1.7B package. The downloaded pack is
 * read in-place because PAD locations are managed by Play and must be treated
 * as read-only. Locations are resolved again on every access and app launch.
 */
class ModelDeliveryRepository(context: Context) {
  val descriptor = ModelDescriptor(
    id = MODEL_ID,
    displayName = "LFM3 1.7B",
    totalBytes = MODEL_PACKAGE_BYTES,
    sourceUrl = MODEL_SOURCE_URL,
    licenseName = "LFM Open License v1.0",
    licenseUrl = MODEL_LICENSE_URL,
  )

  private val manager: AssetPackManager = AssetPackManagerFactory.getInstance(context.applicationContext)
  private val _state = MutableStateFlow(DeliveryState(totalBytes = descriptor.totalBytes))
  val state: StateFlow<DeliveryState> = _state.asStateFlow()

  private val listener = AssetPackStateUpdateListener(::onPackState)

  init {
    manager.registerListener(listener)
    refreshInstalledState()
    manager.getPackStates(listOf(PACK_NAME)).addOnSuccessListener { states ->
      states.packStates()[PACK_NAME]?.let(::onPackState)
    }
  }

  suspend fun requestDownload() {
    try {
      val current = manager.requestPackStates(listOf(PACK_NAME)).packStates()[PACK_NAME]
      if (current != null) onPackState(current)

      if (getModelDirectory() != null) {
        _state.value = _state.value.copy(
          status = DeliveryStatus.INSTALLED,
          progress = 1f,
          downloadedBytes = descriptor.totalBytes,
          totalBytes = descriptor.totalBytes,
          message = "Model is ready on this device.",
          errorMessage = null,
        )
        return
      }

      _state.value = _state.value.copy(
        status = DeliveryStatus.PENDING,
        message = "Preparing the model download.",
        errorMessage = null,
      )
      val initialStates = manager.requestFetch(listOf(PACK_NAME))
      initialStates.packStates()[PACK_NAME]?.let(::onPackState)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (failure: Exception) {
      _state.value = _state.value.copy(
        status = DeliveryStatus.FAILED,
        message = "The model download could not start.",
        errorMessage = failure.message ?: failure.javaClass.simpleName,
      )
      throw failure
    }
  }

  suspend fun cancelDownload() {
    val cancelled = manager.cancel(listOf(PACK_NAME))
    cancelled.packStates()[PACK_NAME]?.let(::onPackState)
  }

  /** Play presents this consent dialog for both mobile-data and account confirmation states. */
  fun showConfirmationDialog(activity: Activity): Task<Int> = manager.showConfirmationDialog(activity)

  /** Returns the model root only after PAD has installed a complete package. */
  fun getModelDirectory(): File? {
    val assetsPath = manager.getPackLocation(PACK_NAME)?.assetsPath() ?: return null
    val modelRoot = File(assetsPath, MODEL_ASSET_DIRECTORY)
    val requiredFiles = listOf("config.json", "llm.mnn", "llm.mnn.weight", "llm_config.json", "tokenizer.mtok")
    return modelRoot.takeIf { root -> requiredFiles.all { File(root, it).isFile } }
  }

  private fun refreshInstalledState() {
    if (getModelDirectory() != null) {
      _state.value = _state.value.copy(
        status = DeliveryStatus.INSTALLED,
        progress = 1f,
        downloadedBytes = descriptor.totalBytes,
        totalBytes = descriptor.totalBytes,
        message = "Model is ready on this device.",
        errorMessage = null,
      )
    }
  }

  private fun onPackState(packState: AssetPackState) {
    val downloaded = packState.bytesDownloaded().coerceAtLeast(0L)
    val reportedTotal = packState.totalBytesToDownload().coerceAtLeast(0L)
    val total = reportedTotal.takeIf { it > 0L } ?: descriptor.totalBytes
    val progress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)

    _state.value = when (packState.status()) {
      AssetPackStatus.NOT_INSTALLED -> DeliveryState(
        status = DeliveryStatus.NOT_DOWNLOADED,
        totalBytes = total,
      )
      AssetPackStatus.PENDING -> DeliveryState(
        status = DeliveryStatus.PENDING,
        downloadedBytes = downloaded,
        totalBytes = total,
        message = "Preparing the model download.",
      )
      AssetPackStatus.DOWNLOADING -> DeliveryState(
        status = DeliveryStatus.DOWNLOADING,
        progress = progress,
        downloadedBytes = downloaded,
        totalBytes = total,
        message = "Downloading model · ${formatBytes(downloaded)} of ${formatBytes(total)}.",
      )
      AssetPackStatus.TRANSFERRING -> DeliveryState(
        status = DeliveryStatus.TRANSFERRING,
        progress = 1f,
        downloadedBytes = total,
        totalBytes = total,
        message = "Finalizing the model files.",
      )
      AssetPackStatus.COMPLETED -> {
        if (getModelDirectory() != null) {
          DeliveryState(
            status = DeliveryStatus.INSTALLED,
            progress = 1f,
            downloadedBytes = total,
            totalBytes = total,
            message = "Model is ready on this device.",
          )
        } else {
          DeliveryState(
            status = DeliveryStatus.FAILED,
            progress = 1f,
            downloadedBytes = total,
            totalBytes = total,
            message = "The delivered pack does not contain a complete model.",
            errorMessage = "Build the bundle with -PnousModelDirectory=<path to the downloaded model package>.",
          )
        }
      }
      AssetPackStatus.WAITING_FOR_WIFI -> DeliveryState(
        status = DeliveryStatus.WAITING_FOR_WIFI,
        progress = progress,
        downloadedBytes = downloaded,
        totalBytes = total,
        message = "Waiting for Wi-Fi or your approval to use mobile data.",
      )
      AssetPackStatus.REQUIRES_USER_CONFIRMATION -> DeliveryState(
        status = DeliveryStatus.REQUIRES_USER_CONFIRMATION,
        progress = progress,
        downloadedBytes = downloaded,
        totalBytes = total,
        message = "Play needs your confirmation before downloading this model.",
      )
      AssetPackStatus.CANCELED -> DeliveryState(
        status = DeliveryStatus.CANCELLED,
        progress = progress,
        downloadedBytes = downloaded,
        totalBytes = total,
        message = "Download paused. Continue when you’re ready.",
      )
      AssetPackStatus.FAILED -> DeliveryState(
        status = DeliveryStatus.FAILED,
        progress = progress,
        downloadedBytes = downloaded,
        totalBytes = total,
        message = "The model download failed.",
        errorMessage = "Play Asset Delivery error ${packState.errorCode()}.",
      )
      else -> _state.value.copy(
        downloadedBytes = downloaded,
        totalBytes = total,
        progress = progress,
      )
    }
  }

  private fun formatBytes(bytes: Long): String = "%.0f MB".format(bytes / 1_000_000.0)

  companion object {
    const val PACK_NAME = "nous_lfm3_17b"
    const val MODEL_ID = "darkmaniac7/LFM3-1.7B-MNN"
    const val MODEL_PACKAGE_BYTES = 1_307_151_774L
    const val MODEL_ASSET_DIRECTORY = "model"
    const val MODEL_SOURCE_URL = "https://huggingface.co/darkmaniac7/LFM3-1.7B-MNN/tree/fa89134e36b69aa288d375bc2851482e11043aab"
    const val MODEL_LICENSE_URL = "https://huggingface.co/darkmaniac7/LFM3-1.7B-MNN/blob/fa89134e36b69aa288d375bc2851482e11043aab/LICENSE"
  }
}
