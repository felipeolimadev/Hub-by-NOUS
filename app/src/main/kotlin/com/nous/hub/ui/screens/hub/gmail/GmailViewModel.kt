package com.nous.hub.ui.screens.hub.gmail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nous.hub.data.ai.LocalInferenceRepository
import com.nous.hub.data.ai.LocalInferenceReadiness
import com.nous.hub.data.gmail.GmailApiException
import com.nous.hub.data.gmail.GmailClient
import com.nous.hub.data.gmail.GmailSummary
import com.nous.hub.data.gmail.GmailSummaryCacheRecord
import com.nous.hub.data.gmail.GmailSummaryCacheStore
import com.nous.hub.data.gmail.GmailSummaryPrompt
import com.nous.hub.data.gmail.GmailSummaryGenerationException
import com.nous.hub.data.gmail.GmailSummaryOutputException
import com.nous.hub.data.gmail.SummarySourceBasis
import com.nous.hub.data.gmail.accountFingerprint
import com.nous.hub.data.gmail.shouldRegenerateSummary
import com.nous.hub.data.gmail.sourceFingerprint
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GmailPhase {
  NOT_CONNECTED,
  CHECKING_INBOX,
  SUMMARIZING,
  READY,
  EMPTY,
  ERROR,
  PERMISSION_REQUIRED,
  MODEL_UNAVAILABLE,
  MODEL_BUSY,
  PREPARING_MODEL,
  CANCELLED,
}

interface GmailSummaryModel {
  val readiness: LocalInferenceReadiness
  val modelId: String
  val modelName: String
  suspend fun prepare(): Boolean
  suspend fun generateIsolated(prompt: String): Result<String>
}

class SharedGmailSummaryModel(private val inference: LocalInferenceRepository) : GmailSummaryModel {
  override val readiness: LocalInferenceReadiness get() = inference.readiness.value
  override val modelId: String get() = inference.modelId
  override val modelName: String get() = inference.modelName
  override suspend fun prepare(): Boolean = inference.prepare()
  override suspend fun generateIsolated(prompt: String): Result<String> = inference.generateIsolated(prompt)
}

data class GmailSummaryUiState(
  val phase: GmailPhase = GmailPhase.NOT_CONNECTED,
  val summary: GmailSummary? = null,
  /** Metadata for the last successfully generated/cached summary. */
  val generatedAtMillis: Long? = null,
  val analyzedCount: Int = 0,
  val estimatedTotal: Int = 0,
  val isPartial: Boolean = false,
  /** Most recent successful source fetch, even if local summarization later fails. */
  val checkedMessageCount: Int? = null,
  val checkedEstimatedTotal: Int? = null,
  val checkedIsPartial: Boolean? = null,
  val modelName: String = "",
  val errorMessage: String? = null,
  val isRestoredCache: Boolean = false,
) {
  val isWorking: Boolean get() = phase == GmailPhase.CHECKING_INBOX ||
    phase == GmailPhase.PREPARING_MODEL || phase == GmailPhase.SUMMARIZING
}

/** Account-scoped, on-demand inbox scan and local-only summary. */
class GmailViewModel(
  private val inference: GmailSummaryModel,
  private val cache: GmailSummaryCacheStore,
  private val client: GmailClient = GmailClient(),
  private val nowMillis: () -> Long = System::currentTimeMillis,
  private val localeTag: () -> String = { Locale.getDefault().toLanguageTag() },
) : ViewModel() {
  private val _uiState = MutableStateFlow(GmailSummaryUiState())
  val uiState: StateFlow<GmailSummaryUiState> = _uiState.asStateFlow()
  private var activeAccountHash: String? = null
  private var refreshJob: Job? = null

  /** Called only after the user explicitly connects or requests an update. */
  fun authorized(accessToken: String, force: Boolean = false) {
    if (accessToken.isBlank() || refreshJob?.isActive == true) return
    refreshJob = viewModelScope.launch { refreshInternal(accessToken, force) }
  }

  fun permissionNeeded() {
    _uiState.update { it.copy(phase = GmailPhase.PERMISSION_REQUIRED, errorMessage = null) }
  }

  fun authorizationCancelled() {
    _uiState.update { it.copy(phase = GmailPhase.CANCELLED, errorMessage = null) }
  }

  fun authorizationFailed() {
    _uiState.update {
      it.copy(
        phase = GmailPhase.ERROR,
        errorMessage = "Google authorization could not start. Check the Android OAuth client and Gmail API setup, then try again.",
      )
    }
  }

  /** Clear screen and account cache immediately; caller separately asks Google to revoke. */
  fun disconnect() {
    refreshJob?.cancel()
    refreshJob = null
    activeAccountHash = null
    _uiState.value = GmailSummaryUiState(phase = GmailPhase.NOT_CONNECTED)
    viewModelScope.launch { cache.clear() }
  }

  fun cancelCurrentWork() {
    refreshJob?.cancel()
    refreshJob = null
    _uiState.update { it.copy(phase = if (it.summary == null) GmailPhase.CANCELLED else GmailPhase.READY) }
  }

  private suspend fun refreshInternal(accessToken: String, force: Boolean) {
    _uiState.update { it.copy(phase = GmailPhase.CHECKING_INBOX, errorMessage = null) }
    try {
      val email = client.primaryAccountEmail(accessToken)
      val accountHash = accountFingerprint(email)
      if (activeAccountHash != null && activeAccountHash != accountHash) {
        // The authorization flow selected another account: erase the visible summary and old cache now.
        _uiState.value = GmailSummaryUiState(phase = GmailPhase.CHECKING_INBOX)
        cache.clear()
      }
      activeAccountHash = accountHash

      var cached = cache.read(accountHash)
      if (cached == null && _uiState.value.summary == null) {
        // No account-scoped summary is safe to display until users/me/profile confirms identity.
        _uiState.update { it.copy(modelName = inference.modelName) }
      }
      if (cached != null && _uiState.value.summary == null) {
        _uiState.value = cached.toUiState(GmailPhase.CHECKING_INBOX, inference.modelName, restored = true)
      }

      val currentLocale = localeTag()
      val window = client.fetchRecent(accessToken, nowMillis())
      if (window.messages.isEmpty()) {
        cache.clear()
        _uiState.value = GmailSummaryUiState(
          phase = GmailPhase.EMPTY,
          modelName = inference.modelName,
          checkedMessageCount = 0,
          checkedEstimatedTotal = window.estimatedTotal,
          checkedIsPartial = window.isPartial,
        )
        return
      }
      _uiState.update {
        it.copy(
          checkedMessageCount = window.messages.size,
          checkedEstimatedTotal = window.estimatedTotal,
          checkedIsPartial = window.isPartial,
        )
      }
      val fingerprint = sourceFingerprint(window, currentLocale, inference.modelId)
      if (!shouldRegenerateSummary(cached, accountHash, fingerprint, inference.modelId, currentLocale, force)) {
        _uiState.value = requireNotNull(cached).toUiState(GmailPhase.READY, inference.modelName, restored = true)
        return
      }

      _uiState.update { it.copy(phase = GmailPhase.PREPARING_MODEL, modelName = inference.modelName, errorMessage = null) }
      if (!inference.prepare()) {
        val readiness = inference.readiness
        // A generation can finish between prepare() failing fast and this read.
        // Keep the UI in the retryable busy state even if readiness has already reset.
        val isBusy = readiness.isGenerating || readiness.isReady ||
          readiness.errorMessage?.contains("busy", ignoreCase = true) == true
        _uiState.update {
          it.copy(
            phase = if (isBusy) GmailPhase.MODEL_BUSY else GmailPhase.MODEL_UNAVAILABLE,
            modelName = inference.modelName,
            errorMessage = if (isBusy) "The local model is busy with Chat. Try again when it is ready."
              else "Install the local model from Chat to create or update this summary.",
          )
        }
        return
      }
      _uiState.update { it.copy(phase = GmailPhase.SUMMARIZING, modelName = inference.modelName, errorMessage = null) }
      val generated = GmailSummaryPrompt.generate(window, currentLocale, inference::generateIsolated).getOrElse { throw it }
      val record = GmailSummaryCacheRecord(
        accountHash = accountHash,
        sourceFingerprint = fingerprint,
        modelId = inference.modelId,
        localeTag = currentLocale,
        generatedAtMillis = nowMillis(),
        analyzedCount = window.messages.size,
        estimatedTotal = window.estimatedTotal,
        isPartial = window.isPartial,
        summary = generated,
      )
      // Store only validated model output and digests; Gmail data and prompt stay transient.
      try {
        cache.write(record)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        throw GmailSummaryCacheException()
      }
      _uiState.value = record.toUiState(GmailPhase.READY, inference.modelName, restored = false)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: GmailSummaryGenerationException) {
      recoverableFailure("The local model couldn't finish this summary. Try again.")
    } catch (_: GmailSummaryOutputException) {
      recoverableFailure("The local model didn't return a usable plain-text summary. Try again.")
    } catch (_: GmailSummaryCacheException) {
      recoverableFailure("The summary was created but couldn't be saved securely. Try again.")
    } catch (failure: GmailApiException) {
      when (failure.statusCode) {
        401 -> {
          cache.clear()
          activeAccountHash = null
          _uiState.value = GmailSummaryUiState(
            phase = GmailPhase.NOT_CONNECTED,
            errorMessage = "Gmail access expired. Connect again to refresh your summary.",
          )
        }
        403 -> if (failure.reason.equals("insufficientPermissions", ignoreCase = true)) _uiState.update {
          it.copy(
            phase = GmailPhase.PERMISSION_REQUIRED,
            errorMessage = "Gmail needs additional read-only permission to use message previews.",
          )
        } else if (failure.reason.equals("serviceDisabled", ignoreCase = true)) {
          recoverableFailure("Gmail API is disabled for this Google Cloud project. Enable Gmail API, then try again.")
        } else recoverableFailure()
      }
    } catch (_: Exception) {
      recoverableFailure()
    }
  }

  private fun recoverableFailure(message: String? = null) {
    _uiState.update { current ->
      current.copy(
        phase = GmailPhase.ERROR,
        errorMessage = message ?: if (current.summary == null) "Gmail couldn't update. Check your connection or authorization and try again." else "Update failed. Showing the saved summary.",
      )
    }
  }

  private fun GmailSummaryCacheRecord.toUiState(phase: GmailPhase, modelName: String, restored: Boolean) =
    GmailSummaryUiState(
      phase = phase,
      summary = summary,
      generatedAtMillis = generatedAtMillis,
      analyzedCount = analyzedCount,
      estimatedTotal = estimatedTotal,
      isPartial = isPartial,
      checkedMessageCount = analyzedCount,
      checkedEstimatedTotal = estimatedTotal,
      checkedIsPartial = isPartial,
      modelName = modelName,
      isRestoredCache = restored,
    )
}

private class GmailSummaryCacheException : Exception()
