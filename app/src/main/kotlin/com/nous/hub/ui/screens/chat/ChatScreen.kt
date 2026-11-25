package com.nous.hub.ui.screens.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nous.hub.R
import com.nous.hub.data.ai.BackendCapability
import com.nous.hub.data.ai.GenerationStats
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.ObservedBackend
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousBackground
import com.nous.hub.ui.theme.NousCardBorder
import com.nous.hub.ui.theme.NousDangerText
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.accentColor
import androidx.compose.material3.Icon
import androidx.compose.ui.text.input.ImeAction
import com.nous.hub.data.ai.a2ui.A2uiAction
import com.nous.hub.data.ai.a2ui.A2uiSurfaceState
import kotlinx.serialization.json.JsonElement

/**
 * Local chat surface. It only receives model and conversation state; it has no
 * access to the Gmail client or hub message data. Conversation remains in
 * memory and generation is delegated to the on-device engine.
 */
@Composable
fun ChatScreen(
  state: ChatUiState,
  onPromptChange: (String) -> Unit,
  onSend: () -> Unit,
  onCancelGeneration: () -> Unit,
  onDownload: () -> Unit,
  onCancelDownload: () -> Unit,
  onConfirmDownload: () -> Unit,
  onRetryLoad: () -> Unit,
  onSelectBackend: (InferenceBackend) -> Unit,
  onRunBenchmark: () -> Unit,
  onCancelBenchmark: () -> Unit,
  onA2uiAction: (A2uiAction) -> Unit,
  onA2uiDataChange: (String, String, JsonElement) -> Unit,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val keyboard = LocalSoftwareKeyboardController.current
  val isEmpty = state.messages.isEmpty() && state.a2uiSurface == null
  LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.text, state.a2uiSurface) {
    if (state.messages.isNotEmpty() || state.a2uiSurface != null) {
      val contentCount = 2 + state.messages.size + if (state.a2uiSurface != null) 1 else 0
      listState.scrollToItem(contentCount - 1)
    }
  }

  Column(modifier = modifier.fillMaxSize().background(NousBackground)) {
    ModelStatusCard(
      state = state,
      onDownload = onDownload,
      onCancelDownload = onCancelDownload,
      onConfirmDownload = onConfirmDownload,
      onRetryLoad = onRetryLoad,
    )

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "inference-backends") {
        BackendPickerCard(
          state = state,
          onSelectBackend = onSelectBackend,
          onRunBenchmark = onRunBenchmark,
          onCancelBenchmark = onCancelBenchmark,
        )
      }
      item(key = "generation-info") { GenerationInfoCard(state = state) }
      if (isEmpty) {
        item(key = "empty-chat") {
          EmptyChatState(
            modelReady = state.modelReady,
            modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
          )
        }
      }
      items(state.messages, key = { it.id }) { message -> ChatMessageBubble(message) }
      state.a2uiSurface?.let { surface ->
        item(key = "a2ui-${surface.surfaceId}") {
          A2uiChatRenderer(
            surface = surface,
            onAction = onA2uiAction,
            onDataChange = onA2uiDataChange,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }

    Composer(
      prompt = state.prompt,
      enabled = state.modelReady && !state.isGenerating && !state.benchmark.isRunning && !state.isExternalInferenceBusy,
      isGenerating = state.isGenerating,
      onPromptChange = onPromptChange,
      onSend = {
        keyboard?.hide()
        onSend()
      },
      onCancel = onCancelGeneration,
      modifier = Modifier.fillMaxWidth().imePadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
    )
  }
}

@Composable
private fun ModelStatusCard(
  state: ChatUiState,
  onDownload: () -> Unit,
  onCancelDownload: () -> Unit,
  onConfirmDownload: () -> Unit,
  onRetryLoad: () -> Unit,
) {
  val accent = LocalAccent.current
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)
      .clip(RoundedCornerShape(18.dp)).background(NousSurface)
      .border(1.dp, NousCardBorder, RoundedCornerShape(18.dp)).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      Box(
        modifier = Modifier.size(34.dp).clip(CircleShape).background(accent.swatch.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(NousIcons.Spark, contentDescription = null, tint = accent.swatch, modifier = Modifier.size(17.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(state.modelName, color = NousTextPrimary, style = MaterialTheme.typography.titleSmall)
        Text(
          text = when {
            state.modelReady -> "Ready on this device"
            state.isDownloading -> state.downloadMessage.ifBlank { "Downloading model" }
            state.showDownloadProgress -> state.downloadMessage.ifBlank { "Download paused" }
            state.isSelectingBackend -> "Switching the inference backend"
            state.isLoadingModel -> "Preparing the model"
            state.modelError != null -> "Model needs attention"
            else -> "On-device model · ${formatModelSize(state.modelSizeBytes)} download"
          },
          color = if (state.modelError != null) NousDangerText else NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      if (state.isLoadingModel || state.isSelectingBackend) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accent.swatch)
    }

    if (state.showDownloadProgress) {
      LinearProgressIndicator(
        progress = { state.downloadProgress.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(4.dp)
          .semantics { stateDescription = "${(state.downloadProgress.coerceIn(0f, 1f) * 100).toInt()} percent downloaded" },
        color = accent.swatch,
        trackColor = NousCardBorder,
      )
    }
    if (state.isDownloading) {
      if (LocalDensity.current.fontScale >= 1.3f) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(formatProgress(state.downloadedBytes, state.downloadTotalBytes.takeIf { it > 0 } ?: state.modelSizeBytes), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
          OutlinedButton(onClick = onCancelDownload, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Cancel download") }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(formatProgress(state.downloadedBytes, state.downloadTotalBytes.takeIf { it > 0 } ?: state.modelSizeBytes), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
          OutlinedButton(onClick = onCancelDownload, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel download") }
        }
      }
    } else if (state.modelError != null) {
      Text(state.modelError, color = NousDangerText, style = MaterialTheme.typography.bodyMedium)
      OutlinedButton(onClick = if (state.modelReady) onRetryLoad else onDownload, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (state.modelReady) "Try again" else "Retry download")
      }
    } else if (state.engineError != null) {
      Text(state.engineError, color = NousDangerText, style = MaterialTheme.typography.bodyMedium)
      OutlinedButton(onClick = onRetryLoad, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
    } else if (!state.modelReady && !state.isLoadingModel && !state.isSelectingBackend) {
      Text(
        if (state.requiresConfirmation) "This download is waiting for Wi-Fi. You can ask Android to allow mobile data."
        else state.deliveryMessage.ifBlank { "Download once to chat. Prompts and replies stay on this device." },
        color = NousTextMuted,
        style = MaterialTheme.typography.bodyMedium,
      )
      Button(
        onClick = if (state.requiresConfirmation) onConfirmDownload else onDownload,
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = accent.swatch, contentColor = accent.onAccent),
      ) {
        Text(
          "${if (state.requiresConfirmation) "Download over mobile" else state.downloadActionLabel} · ${formatModelSize(state.modelSizeBytes)}",
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}

@Composable
private fun BackendPickerCard(
  state: ChatUiState,
  onSelectBackend: (InferenceBackend) -> Unit,
  onRunBenchmark: () -> Unit,
  onCancelBenchmark: () -> Unit,
) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  val selectedName = backendLabel(state.selectedBackend)
  val toggleDescription = stringResource(if (expanded) R.string.chat_backend_collapse else R.string.chat_backend_expand)
  val toggleStateDescription = stringResource(if (expanded) R.string.chat_panel_expanded else R.string.chat_panel_collapsed)
  val busy = state.isGenerating || state.benchmark.isRunning || state.isExternalInferenceBusy || state.isSelectingBackend
  val capabilities = state.backendCapabilities.sortedBy { it.backend.ordinal }
  Column(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(NousSurface)
      .border(1.dp, NousCardBorder, RoundedCornerShape(18.dp)).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    OutlinedButton(
      onClick = { expanded = !expanded },
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics {
          contentDescription = toggleDescription
          stateDescription = toggleStateDescription
        },
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.chat_inference_backend), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.chat_backend_selected, selectedName), style = MaterialTheme.typography.bodySmall)
      }
    }

    if (expanded) {
      if (capabilities.isEmpty()) {
        Text(stringResource(R.string.chat_backend_empty), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
      } else {
        Column(modifier = Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          capabilities.forEach { capability ->
            BackendOption(
              capability = capability,
              selected = state.selectedBackend == capability.backend,
              enabled = !busy && state.modelReady,
              onSelect = { onSelectBackend(capability.backend) },
            )
          }
        }
      }

      state.backendSelectionError?.let { error ->
        Text(error, color = NousDangerText, style = MaterialTheme.typography.bodySmall)
      }
      if (state.isExternalInferenceBusy) {
        Text(stringResource(R.string.chat_benchmark_busy), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
      }

      Text(stringResource(R.string.chat_benchmark_synthetic_note), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
      if (state.benchmark.isRunning) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accentColor())
          Text(
            text = stringResource(
              R.string.chat_benchmark_running,
              state.benchmark.currentBackend?.let { backendLabel(it) } ?: stringResource(R.string.chat_benchmark_waiting),
            ),
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color = NousTextMuted,
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedButton(onClick = onCancelBenchmark, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.chat_benchmark_cancel))
          }
        }
      } else {
        Button(
          onClick = onRunBenchmark,
          enabled = state.modelReady && !busy && capabilities.any(BackendCapability::supported),
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
          colors = ButtonDefaults.buttonColors(containerColor = accentColor(), contentColor = LocalAccent.current.onAccent),
        ) {
          Text(stringResource(R.string.chat_benchmark_start))
        }
      }

      if (state.benchmark.results.isNotEmpty()) {
        Text(stringResource(R.string.chat_benchmark_results), color = NousTextPrimary, style = MaterialTheme.typography.labelLarge)
        state.benchmark.results.forEach { result ->
          BenchmarkBackendResult(result)
        }
      }
    }
  }
}

@Composable
private fun BackendOption(
  capability: BackendCapability,
  selected: Boolean,
  enabled: Boolean,
  onSelect: () -> Unit,
) {
  val selectable = capability.supported && enabled
  val backendName = backendLabel(capability.backend)
  val unavailableReason = capability.reason ?: stringResource(R.string.chat_backend_unavailable)
  val unavailableDescription = "$backendName, $unavailableReason"
  Row(
    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
      .selectable(selected = selected, enabled = selectable, role = Role.RadioButton, onClick = onSelect)
      .semantics {
        if (!capability.supported) {
          contentDescription = unavailableDescription
          stateDescription = unavailableReason
        }
      }
      .padding(horizontal = 6.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    RadioButton(
      selected = selected,
      onClick = null,
      enabled = selectable,
      colors = RadioButtonDefaults.colors(
        selectedColor = accentColor(),
        unselectedColor = NousTextMuted,
        disabledSelectedColor = NousTextMuted,
        disabledUnselectedColor = NousTextMuted,
      ),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(backendName, color = NousTextPrimary, style = MaterialTheme.typography.bodyMedium)
      if (!capability.supported) {
        Text(
          capability.reason ?: stringResource(R.string.chat_backend_unavailable),
          color = NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    if (selected) Text(stringResource(R.string.chat_backend_selected, backendName), color = accentColor(), style = MaterialTheme.typography.labelSmall)
  }
}

@Composable
private fun GenerationInfoCard(state: ChatUiState) {
  var expanded by rememberSaveable { mutableStateOf(false) }
  val phase = generationPhaseLabel(state.generationPhase)
  val toggleDescription = stringResource(if (expanded) R.string.chat_generation_info_collapse else R.string.chat_generation_info_expand)
  val toggleStateDescription = stringResource(if (expanded) R.string.chat_panel_expanded else R.string.chat_panel_collapsed)
  Column(
    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(NousSurface)
      .border(1.dp, NousCardBorder, RoundedCornerShape(18.dp)).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedButton(
      onClick = { expanded = !expanded },
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics {
          contentDescription = toggleDescription
          stateDescription = toggleStateDescription
        },
      contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.chat_generation_info), style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.chat_generation_phase, phase), style = MaterialTheme.typography.bodySmall)
      }
    }
    if (expanded) {
      val stats = state.generationStats
      if (stats != null) {
        Text(stringResource(R.string.chat_generation_model, "${state.modelName} · ${stats.modelId}"), color = NousTextPrimary, style = MaterialTheme.typography.bodySmall)
        GenerationStatsDetails(stats)
      } else {
        Text(stringResource(R.string.chat_generation_model, "${state.modelName} · ${state.modelId.ifBlank { "—" }}"), color = NousTextPrimary, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.chat_generation_no_stats), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}

@Composable
private fun GenerationStatsDetails(stats: GenerationStats) {
  val observed = stats.observedBackend
  val requested = backendLabel(stats.requestedBackend)
  val requestedText = stringResource(R.string.chat_backend_requested, requested)
  Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
    Text(requestedText, color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
    if (observed != ObservedBackend.UNKNOWN) {
      Text(
        stringResource(R.string.chat_backend_effective, observedBackendLabel(observed)),
        color = NousTextPrimary,
        style = MaterialTheme.typography.bodySmall,
      )
    } else {
      Text(
        stringResource(R.string.chat_backend_effective_unknown),
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    val promptTokens = stats.promptTokens?.toString() ?: stringResource(R.string.chat_generation_value_unavailable)
    val generatedTokens = stats.generatedTokens?.toString() ?: stringResource(R.string.chat_generation_value_unavailable)
    Text(stringResource(R.string.chat_generation_tokens, promptTokens, generatedTokens), color = NousTextPrimary, style = MaterialTheme.typography.bodySmall)
    Text(
      stringResource(
        R.string.chat_generation_timings,
        formatMillis(stats.timeToFirstTokenMs),
        formatMillis(stats.prefillMs),
        formatMillis(stats.decodeMs),
        formatMillis(stats.totalMs),
      ),
      color = NousTextMuted,
      style = MaterialTheme.typography.bodySmall,
    )
    stats.tokensPerSecond?.let { Text(stringResource(R.string.chat_generation_rate, formatRate(it)), color = NousTextMuted, style = MaterialTheme.typography.bodySmall) }
    stats.stopReason?.let { Text(stringResource(R.string.chat_generation_stop, it), color = NousTextMuted, style = MaterialTheme.typography.bodySmall) }
    if (stats.gpuActivityObserved) {
      val gpuOperation = stats.lastGpuOperationMs
      Text(
        text = gpuOperation?.let { stringResource(R.string.chat_generation_gpu_activity, formatDecimal(it)) }
          ?: stringResource(R.string.chat_generation_gpu_activity_only),
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    if (stats.threadCount != null || stats.precision != null) {
      Text(
        stringResource(
          R.string.chat_generation_runtime,
          stats.threadCount?.toString() ?: stringResource(R.string.chat_generation_value_unavailable),
          stats.precision ?: stringResource(R.string.chat_generation_value_unavailable),
        ),
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
  }
}

@Composable
private fun BenchmarkBackendResult(result: BackendBenchmarkRow) {
  val name = backendLabel(result.backend)
  val status = when (result.status) {
    BackendBenchmarkStatus.WAITING -> stringResource(R.string.chat_benchmark_waiting)
    BackendBenchmarkStatus.RUNNING -> stringResource(R.string.chat_benchmark_running, name)
    BackendBenchmarkStatus.COMPLETE -> stringResource(R.string.chat_benchmark_completed)
    BackendBenchmarkStatus.UNAVAILABLE -> stringResource(R.string.chat_benchmark_unavailable, result.reason ?: stringResource(R.string.chat_backend_unavailable))
    BackendBenchmarkStatus.FAILED -> stringResource(R.string.chat_benchmark_failed) + (result.reason?.let { " · $it" } ?: "")
    BackendBenchmarkStatus.CANCELLED -> stringResource(R.string.chat_benchmark_cancelled)
  }
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Text("$name · $status", color = NousTextPrimary, style = MaterialTheme.typography.bodySmall)
    result.stats?.let { stats ->
      val observed = stats.observedBackend
      Text(stringResource(R.string.chat_benchmark_requested_backend, backendLabel(stats.requestedBackend)), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      if (observed != ObservedBackend.UNKNOWN) {
        Text(stringResource(R.string.chat_benchmark_actual_backend, observedBackendLabel(observed)), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      }
      val generated = stats.generatedTokens?.let { stringResource(R.string.chat_benchmark_generated_tokens, it) }
      val rate = stats.tokensPerSecond?.let { stringResource(R.string.chat_benchmark_rate_only, formatRate(it)) }
      val duration = stats.totalMs.takeIf { it > 0L }?.let { stringResource(R.string.chat_benchmark_total_only, formatMillis(it)) }
      val hasMeasurements = generated != null || rate != null || duration != null ||
        stats.timeToFirstTokenMs != null || stats.prefillMs != null || stats.decodeMs != null
      if (hasMeasurements) {
        Text(listOfNotNull(generated, rate, duration).joinToString(" · "), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      } else if (result.status == BackendBenchmarkStatus.COMPLETE) {
        Text(stringResource(R.string.chat_benchmark_no_stats), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      }
      if (observed == ObservedBackend.UNKNOWN) {
        Text(stringResource(R.string.chat_benchmark_effective_unreported), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      }
      if (stats.requestedBackend == InferenceBackend.GPU && !stats.gpuActivityObserved) {
        Text(stringResource(R.string.chat_benchmark_gpu_unverified), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      } else if (stats.requestedBackend == InferenceBackend.GPU) {
        stats.lastGpuOperationMs?.let { operationMs ->
          Text(stringResource(R.string.chat_generation_gpu_activity, formatDecimal(operationMs)), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
        } ?: Text(stringResource(R.string.chat_generation_gpu_activity_only), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
      }
    } ?: if (result.status == BackendBenchmarkStatus.COMPLETE) {
      Text(stringResource(R.string.chat_benchmark_no_stats), color = NousTextMuted, style = MaterialTheme.typography.labelSmall)
    } else Unit
  }
}

@Composable
private fun backendLabel(backend: InferenceBackend): String = stringResource(
  when (backend) {
    InferenceBackend.CPU -> R.string.chat_backend_cpu
    InferenceBackend.GPU -> R.string.chat_backend_gpu
    InferenceBackend.NPU -> R.string.chat_backend_npu
  },
)

/** Labels for a measured placement. UNKNOWN never reaches here; callers branch on it first. */
@Composable
private fun observedBackendLabel(observed: ObservedBackend): String = stringResource(
  when (observed) {
    ObservedBackend.CPU -> R.string.chat_backend_cpu
    ObservedBackend.GPU -> R.string.chat_backend_gpu
    ObservedBackend.NPU -> R.string.chat_backend_npu
    ObservedBackend.UNKNOWN -> R.string.chat_backend_unknown
  },
)

@Composable
private fun generationPhaseLabel(phase: ChatGenerationPhase): String = stringResource(
  when (phase) {
    ChatGenerationPhase.READY -> R.string.chat_generation_phase_ready
    ChatGenerationPhase.STARTING -> R.string.chat_generation_phase_starting
    ChatGenerationPhase.STREAMING -> R.string.chat_generation_phase_streaming
    ChatGenerationPhase.COMPLETE -> R.string.chat_generation_phase_complete
    ChatGenerationPhase.CANCELLED -> R.string.chat_generation_phase_cancelled
    ChatGenerationPhase.FAILED -> R.string.chat_generation_phase_failed
  },
)

private fun formatMillis(value: Long?): String = when {
  value == null -> "—"
  value < 1_000L -> "$value ms"
  else -> String.format(java.util.Locale.ROOT, "%.2f s", value / 1_000.0)
}

private fun formatRate(value: Double): String = String.format(java.util.Locale.ROOT, "%.2f", value)

private fun formatDecimal(value: Double): String = String.format(java.util.Locale.ROOT, "%.2f", value)

@Composable
private fun EmptyChatState(modelReady: Boolean, modifier: Modifier = Modifier) {
  Column(
    modifier = modifier.padding(horizontal = 32.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text("What’s on your mind?", color = NousTextPrimary, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(8.dp))
    Text(
      if (modelReady) "Ask normally, or use /ui to build an interface. For example: /ui make a packing checklist."
      else "Install the local model to chat. When it’s ready, use /ui to build an interface.",
      color = NousTextMuted,
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
private fun ChatMessageBubble(message: ChatMessage) {
  val isUser = message.role == ChatMessageRole.USER
  val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = if (isUser) 5.dp else 18.dp, bottomStart = if (isUser) 18.dp else 5.dp)
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
    Column(
      modifier = Modifier.fillMaxWidth(if (isUser) 0.88f else 1f).clip(shape)
        .background(if (isUser) accentColor().copy(alpha = 0.10f) else NousSurface)
        .border(1.dp, if (isUser) accentColor().copy(alpha = 0.18f) else NousCardBorder, shape)
        .padding(horizontal = 15.dp, vertical = 12.dp)
        .semantics { if (message.isStreaming) liveRegion = LiveRegionMode.Polite },
    ) {
      Text(
        text = if (isUser) "YOU" else "NOUS",
        style = MaterialTheme.typography.labelSmall,
        color = if (isUser) accentColor() else NousTextMuted,
      )
      Spacer(Modifier.height(5.dp))
      Text(
        text = message.text.ifBlank { "Thinking…" },
        color = NousTextPrimary,
        style = MaterialTheme.typography.bodyLarge,
      )
    }
  }
}

@Composable
private fun Composer(
  prompt: String,
  enabled: Boolean,
  isGenerating: Boolean,
  onPromptChange: (String) -> Unit,
  onSend: () -> Unit,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = LocalAccent.current
  val focusRequester = androidx.compose.runtime.remember { FocusRequester() }
  Row(
    modifier = modifier.clip(RoundedCornerShape(21.dp)).background(NousSurface)
      .border(1.dp, NousCardBorder, RoundedCornerShape(21.dp)).padding(start = 15.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
    verticalAlignment = Alignment.Bottom,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    BasicTextField(
      value = prompt,
      onValueChange = onPromptChange,
      modifier = Modifier.weight(1f).focusRequester(focusRequester).padding(vertical = 11.dp)
        .semantics { contentDescription = "Message to local assistant" },
      enabled = enabled,
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = NousTextPrimary),
      cursorBrush = SolidColor(accent.swatch),
      minLines = 1,
      maxLines = 5,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
      keyboardActions = KeyboardActions(onSend = { if (enabled && prompt.isNotBlank()) onSend() }),
      decorationBox = { inner ->
        Box {
          if (prompt.isEmpty()) Text("Message NOUS…", color = NousTextMuted, style = MaterialTheme.typography.bodyLarge)
          inner()
        }
      },
    )
    if (isGenerating) {
      OutlinedButton(
        onClick = onCancel,
        modifier = Modifier.height(48.dp).semantics { role = Role.Button; contentDescription = "Stop response generation" },
      ) { Text("Stop") }
    } else {
      Button(
        onClick = onSend,
        enabled = enabled && prompt.isNotBlank(),
        modifier = Modifier.size(width = 48.dp, height = 48.dp),
        shape = CircleShape,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = accent.swatch, contentColor = accent.onAccent),
      ) {
        Icon(NousIcons.Arrow, contentDescription = "Send message", modifier = Modifier.size(19.dp))
      }
    }
  }
}

private fun formatModelSize(bytes: Long): String =
  when {
    bytes <= 0L -> "size provided at download"
    bytes < 1_000_000_000L -> String.format(java.util.Locale.ROOT, "%.2f MB", bytes / 1_000_000.0)
    else -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1_000_000_000.0)
  }

private fun formatProgress(downloaded: Long, total: Long): String =
  "${formatModelSize(downloaded)} of ${formatModelSize(total)}"

data class ChatUiState(
  val modelName: String = "On-device assistant",
  val modelId: String = "",
  val modelSizeBytes: Long = 0L,
  val downloadTotalBytes: Long = 0L,
  val deliveryMessage: String = "",
  val downloadActionLabel: String = "Download model",
  val requiresConfirmation: Boolean = false,
  val modelReady: Boolean = false,
  val selectedBackend: InferenceBackend = InferenceBackend.CPU,
  val backendCapabilities: List<BackendCapability> = emptyList(),
  val backendSelectionError: String? = null,
  val isSelectingBackend: Boolean = false,
  val isExternalInferenceBusy: Boolean = false,
  val isDownloading: Boolean = false,
  val showDownloadProgress: Boolean = false,
  val downloadProgress: Float = 0f,
  val downloadedBytes: Long = 0L,
  val downloadMessage: String = "",
  val modelError: String? = null,
  val isLoadingModel: Boolean = false,
  val engineError: String? = null,
  val prompt: String = "",
  val messages: List<ChatMessage> = emptyList(),
  val isGenerating: Boolean = false,
  val generationPhase: ChatGenerationPhase = ChatGenerationPhase.READY,
  val generationStats: GenerationStats? = null,
  val benchmark: ChatBenchmarkUiState = ChatBenchmarkUiState(),
  val a2uiSurface: A2uiSurfaceState? = null,
)

data class ChatMessage(val id: Long, val role: ChatMessageRole, val text: String, val isStreaming: Boolean = false)

enum class ChatMessageRole { USER, ASSISTANT }
