package com.nous.hub.ui.screens.modelhub

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nous.hub.data.ai.LocalInferenceEngine
import com.nous.hub.data.modelhub.DownloadInfo
import com.nous.hub.data.modelhub.DownloadStatus
import com.nous.hub.data.modelhub.HubFile
import com.nous.hub.data.modelhub.HubModel
import com.nous.hub.data.modelhub.InstalledModel
import com.nous.hub.data.modelhub.ModelCompatibility
import com.nous.hub.data.modelhub.ModelValidationState
import com.nous.hub.ui.components.NousIcons
import com.nous.hub.ui.components.PageHeader
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousBackground
import com.nous.hub.ui.theme.NousCardBorder
import com.nous.hub.ui.theme.NousDangerText
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.NousTextPrimary

@Composable
fun ModelHubScreen(
  viewModel: ModelHubViewModel,
  onBack: () -> Unit,
  onOpenChat: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  Column(modifier = modifier.fillMaxSize().background(NousBackground).padding(horizontal = 20.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedButton(
        onClick = if (state.isDetailOpen) viewModel::clearSelection else onBack,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text(if (state.isDetailOpen) "Back to models" else "Back")
      }
    }

    if (state.isDetailOpen && state.selectedModel != null) {
      ModelDetail(
        model = state.selectedModel!!,
        state = state,
        viewModel = viewModel,
      )
    } else {
      ModelHubContent(state = state, viewModel = viewModel, onOpenChat = onOpenChat)
    }
  }

  state.pendingRemoval?.let { model ->
    AlertDialog(
      onDismissRequest = viewModel::cancelRemoval,
      title = { Text("Remove model?") },
      text = {
        Text(
          "This deletes ${model.repoId} (${formatBytes(model.totalBytes)}) and every downloaded file from this app. " +
            "Models for other engines are not touched.",
        )
      },
      confirmButton = { Button(onClick = viewModel::confirmRemoval) { Text("Remove") } },
      dismissButton = { OutlinedButton(onClick = viewModel::cancelRemoval) { Text("Cancel") } },
    )
  }
}

@Composable
private fun ModelHubContent(
  state: ModelHubUiState,
  viewModel: ModelHubViewModel,
  onOpenChat: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      PageHeader(
        eyebrowIcon = NousIcons.Hub,
        eyebrowText = "ON-DEVICE AI",
        title = "Model Hub",
        intro = "Download models from Hugging Face into this app, then select one for local inference.",
      )
    }

    item { EngineSelector(state = state, viewModel = viewModel) }

    item { ActiveModelCard(state = state, onOpenChat = onOpenChat) }
    state.readinessError?.let { reason ->
      item { Notice(reason, danger = true) }
    }
    state.message?.let { message ->
      item { Notice(message, danger = false) }
    }
    state.error?.let { error ->
      item { Notice(error, danger = true) }
    }

    if (state.suggested.isNotEmpty()) {
      item { SectionTitle("Suggested for ${state.engine.displayName}") }
      items(state.suggested, key = { "suggested-${it.id}" }) { model ->
        CatalogModelCard(model = model, installed = state.installedFor(model.id), onDetails = { viewModel.selectModel(model) })
      }
    }

    item { SectionTitle("Search Hugging Face") }
    item {
      BasicTextField(
        value = state.query,
        onValueChange = viewModel::onQueryChanged,
        modifier = Modifier.fillMaxWidth()
          .border(1.dp, NousCardBorder, RoundedCornerShape(19.dp))
          .padding(14.dp)
          .semantics { contentDescription = "Search Hugging Face public models" },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = NousTextPrimary),
        decorationBox = { inner ->
          if (state.query.isEmpty()) Text("Repository name or keyword", color = NousTextMuted)
          inner()
        },
      )
    }
    item {
      OutlinedButton(
        onClick = viewModel::search,
        enabled = state.query.isNotBlank() && !state.loading,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
      ) { Text("Search") }
    }
    item {
      Text(
        "Only public repository metadata is requested. Prompts, conversations, and personal content are never sent to Hugging Face.",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    if (state.loading) {
      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
          CircularProgressIndicator(color = LocalAccent.current.swatch)
        }
      }
    }

    val results = state.page?.models.orEmpty()
    if (results.isEmpty() && state.query.isNotBlank() && !state.loading && state.page != null) {
      item {
        Text(
          "No models for ${state.engine.displayName} were returned in this page.",
          color = NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    items(results, key = { "result-${it.id}" }) { model ->
      CatalogModelCard(model = model, installed = state.installedFor(model.id), onDetails = { viewModel.selectModel(model) })
    }
    if (state.page?.hasMore == true) {
      item {
        OutlinedButton(onClick = viewModel::loadMore, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
          Text("Load more")
        }
      }
    }

    item { SectionTitle("Installed models") }
    if (state.installedModels.isEmpty()) {
      item {
        Text(
          "No models installed yet. Downloads are stored in this app; nothing is bundled with the APK.",
          color = NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
    items(state.installedModels, key = { "installed-${it.repoId}" }) { model ->
      InstalledModelCard(
        model = model,
        isActive = state.activeModelId == model.repoId,
        onSelect = { viewModel.selectInstalledModel(model.repoId) },
        onRemove = { viewModel.requestRemoval(model) },
      )
    }

    item { SectionTitle("Downloads") }
    if (state.downloads.isEmpty()) {
      item { Text("No active downloads.", color = NousTextMuted, style = MaterialTheme.typography.bodySmall) }
    }
    items(state.downloads.values.toList(), key = { "download-${it.repoId}" }) { info ->
      DownloadCard(info = info, viewModel = viewModel)
    }

    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun EngineSelector(state: ModelHubUiState, viewModel: ModelHubViewModel) {
  Column(Modifier.fillMaxWidth().semantics { contentDescription = "Inference engine selection" }) {
    LocalInferenceEngine.entries.forEach { option ->
      Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
          .clickable { viewModel.selectEngine(option) }
          .semantics { stateDescription = if (state.engine == option) "Selected" else "Not selected" },
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(selected = state.engine == option, onClick = null)
        Column(modifier = Modifier.weight(1f)) {
          Text(option.displayName, color = NousTextPrimary)
          Text(
            when (option) {
              LocalInferenceEngine.MNN -> "Runs downloaded MNN-LLM packages on the packaged MNN runtime (CPU; OpenCL only when packaged)."
              LocalInferenceEngine.ONNX_NEUROPILOT ->
                "ONNX Runtime and the MediaTek NeuroPilot plugin EP are packaged. A session is created for downloaded ONNX graphs; token generation is not implemented yet."
            },
            color = NousTextMuted,
            style = MaterialTheme.typography.bodySmall,
          )
          if (option == LocalInferenceEngine.ONNX_NEUROPILOT) {
            state.onnxRuntimeStatus?.let { status ->
              Text(
                status,
                color = NousTextMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = "ONNX runtime status" },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ActiveModelCard(state: ModelHubUiState, onOpenChat: () -> Unit) {
  val active = state.activeModel
  Column(
    modifier = Modifier.fillMaxWidth()
      .border(1.dp, NousCardBorder, RoundedCornerShape(18.dp))
      .background(NousSurface, RoundedCornerShape(18.dp))
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text("Active model", color = NousTextPrimary, style = MaterialTheme.typography.titleSmall)
    if (active == null) {
      Text(
        "No model selected for ${state.engine.displayName}. Download one below or select an installed model.",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    } else {
      Text(active.repoId, color = NousTextPrimary)
      Text(
        "${active.engine.displayName} · ${active.format} · ${formatBytes(active.totalBytes)} · revision ${active.revision ?: "not reported"}",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
      OutlinedButton(onClick = onOpenChat, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open Chat") }
    }
  }
}

@Composable
private fun CatalogModelCard(model: HubModel, installed: InstalledModel?, onDetails: () -> Unit) {
  Column(
    modifier = Modifier.fillMaxWidth()
      .border(1.dp, NousCardBorder, RoundedCornerShape(18.dp))
      .background(NousSurface, RoundedCornerShape(18.dp))
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(model.id, color = NousTextPrimary, style = MaterialTheme.typography.titleSmall)
    Text(
      "Format ${model.format.name} · ${formatBytes(model.installBytes ?: model.reportedBytes ?: 0L)} to download",
      color = NousTextMuted,
      style = MaterialTheme.typography.bodySmall,
    )
    Text(compatibilityLabel(model.compatibility), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
    if (installed != null) {
      Text("Installed · ${formatBytes(installed.totalBytes)}", color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
    }
    OutlinedButton(onClick = onDetails, modifier = Modifier.heightIn(min = 48.dp)) { Text("Details") }
  }
}

@Composable
private fun ModelDetail(model: HubModel, state: ModelHubUiState, viewModel: ModelHubViewModel) {
  val download = state.downloadFor(model.id)
  val installed = state.installedFor(model.id)
  LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item {
      PageHeader(
        eyebrowIcon = NousIcons.Hub,
        eyebrowText = "MODEL DETAILS",
        title = model.id,
        intro = "Engine · ${model.engine.displayName} · Format ${model.format.name}",
      )
    }
    item { Text("Compatibility · ${compatibilityLabel(model.compatibility)}", color = NousTextPrimary) }
    item { Text(model.explanation, color = NousTextMuted) }
    item {
      Text(
        "Revision · ${model.revision ?: "not reported"}",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    item {
      Text(
        "Total download · ${formatBytes(model.installBytes ?: model.reportedBytes ?: 0L)} · ${model.installFiles.size} file(s)",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    if (model.engine == LocalInferenceEngine.ONNX_NEUROPILOT) {
      item {
        Notice(
          "ONNX Runtime and the MediaTek NeuroPilot plugin EP are packaged in this build. Downloading verifies and stores the files, and a session can be created for the graph. Token generation is not implemented in this milestone, so Chat reports that explicitly — NPU execution is never claimed without session evidence.",
          danger = false,
        )
      }
    }

    item { SectionTitle("Files to download") }
    items(model.installFiles, key = { "file-${it.path}" }) { file ->
      FileRow(file = file, required = file.path in model.requiredPaths)
    }
    if (model.installFiles.isEmpty()) {
      item {
        Text(
          "No usable files for this engine were reported by Hugging Face.",
          color = NousDangerText,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }

    if (download != null) {
      item { DownloadCard(info = download, viewModel = viewModel) }
    }
    if (installed != null) {
      item {
        Text(
          "Installed · ${formatBytes(installed.totalBytes)} · revision ${installed.revision ?: "not reported"}",
          color = NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
      }
      item {
        OutlinedButton(
          onClick = { viewModel.selectInstalledModel(installed.repoId) },
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(if (installed.isSelected) "Selected · prepare again" else "Select this model") }
      }
    } else {
      item {
        Button(
          onClick = { viewModel.startDownload(model) },
          enabled = model.canDownload && download?.isActive != true,
          modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        ) {
          Text(
            if (model.canDownload) "Download from Hugging Face" else "Download unavailable for this manifest",
          )
        }
      }
      if (!model.canDownload) {
        item {
          Text(
            "The action is disabled because this repository does not contain the complete file set required by the selected engine.",
            color = NousTextMuted,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }
    item {
      Text(
        "Files are written to app-private storage only after every size (and published SHA-256) verifies. " +
          "Partial downloads resume where they stopped.",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    item { Spacer(Modifier.height(24.dp)) }
  }
}

@Composable
private fun FileRow(file: HubFile, required: Boolean) {
  Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(modifier = Modifier.weight(1f)) {
      Text(file.path, color = NousTextPrimary, style = MaterialTheme.typography.bodyMedium)
      if (required) {
        Text("Required by the engine", color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
      }
    }
    Text(file.bytes?.let(::formatBytes) ?: "size not reported", color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
  }
}

@Composable
private fun InstalledModelCard(
  model: InstalledModel,
  isActive: Boolean,
  onSelect: () -> Unit,
  onRemove: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth()
      .border(1.dp, if (isActive) LocalAccent.current.swatch else NousCardBorder, RoundedCornerShape(18.dp))
      .background(NousSurface, RoundedCornerShape(18.dp))
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(modifier = Modifier.weight(1f)) {
        Text(model.repoId, color = NousTextPrimary, style = MaterialTheme.typography.titleSmall)
        Text(
          "${model.engine.displayName} · ${model.format} · ${formatBytes(model.totalBytes)}",
          color = NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          "Revision ${model.revision ?: "not reported"} · ${validationLabel(model.validationState)}",
          color = NousTextMuted,
          style = MaterialTheme.typography.bodySmall,
        )
        Text(compatibilityLabel(model.compatibility), color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
      }
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
          onClick = onSelect,
          enabled = !isActive,
          modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(if (isActive) "Selected" else "Select") }
        OutlinedButton(onClick = onRemove, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
      }
    }
  }
}

@Composable
private fun DownloadCard(info: DownloadInfo, viewModel: ModelHubViewModel) {
  Column(
    modifier = Modifier.fillMaxWidth()
      .border(1.dp, NousCardBorder, RoundedCornerShape(18.dp))
      .background(NousSurface, RoundedCornerShape(18.dp))
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(info.repoId, color = NousTextPrimary, style = MaterialTheme.typography.titleSmall)
    Text(
      "${info.engine.ifBlank { "engine not reported" }} · ${statusLabel(info)}" +
        if (info.totalFiles > 1) " · file ${(info.currentFileIndex + 1).coerceAtMost(info.totalFiles)}/${info.totalFiles}" else "",
      color = NousTextMuted,
      style = MaterialTheme.typography.bodySmall,
    )
    if (info.filePath.isNotBlank()) {
      Text(info.filePath, color = NousTextMuted, style = MaterialTheme.typography.bodySmall)
    }
    if (info.totalBytes > 0L) {
      LinearProgressIndicator(
        progress = { info.progress.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(4.dp),
        color = LocalAccent.current.swatch,
        trackColor = NousCardBorder,
      )
      Text(
        "${formatBytes(info.downloadedBytes)} of ${formatBytes(info.totalBytes)} · ${(info.progress * 100).toInt()}%",
        color = NousTextMuted,
        style = MaterialTheme.typography.bodySmall,
      )
    }
    info.error?.let { error ->
      Text(error, color = NousDangerText, style = MaterialTheme.typography.bodyMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      if (info.isActive) {
        OutlinedButton(onClick = { viewModel.cancelDownload(info.repoId) }, modifier = Modifier.heightIn(min = 48.dp)) {
          Text("Pause / cancel")
        }
      }
      if (info.status == DownloadStatus.FAILED || info.status == DownloadStatus.CANCELLED) {
        OutlinedButton(onClick = { viewModel.retryDownload(info.repoId) }, modifier = Modifier.heightIn(min = 48.dp)) {
          Text("Retry")
        }
      }
    }
  }
}

@Composable
private fun SectionTitle(text: String) {
  Text(text, color = NousTextPrimary, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Notice(text: String, danger: Boolean) {
  Text(
    text,
    color = if (danger) NousDangerText else NousTextMuted,
    style = MaterialTheme.typography.bodyMedium,
    modifier = Modifier.fillMaxWidth()
      .border(1.dp, NousCardBorder, RoundedCornerShape(14.dp))
      .padding(12.dp),
  )
}

private fun statusLabel(info: DownloadInfo): String = when (info.status) {
  DownloadStatus.QUEUED -> "Queued"
  DownloadStatus.DOWNLOADING -> "Downloading"
  DownloadStatus.VERIFYING -> "Verifying files"
  DownloadStatus.COMPLETED -> "Installed"
  DownloadStatus.FAILED -> "Failed"
  DownloadStatus.CANCELLED -> "Paused / cancelled"
}

private fun compatibilityLabel(value: ModelCompatibility): String = when (value) {
  ModelCompatibility.COMPATIBLE -> "Compatible"
  ModelCompatibility.LIMITED -> "Limited"
  ModelCompatibility.REQUIRES_VALIDATION -> "Requires validation"
  ModelCompatibility.INCOMPATIBLE -> "Incompatible"
  ModelCompatibility.INSUFFICIENT_METADATA -> "Insufficient metadata"
}

private fun validationLabel(value: ModelValidationState): String = when (value) {
  ModelValidationState.VALIDATED_OK -> "validated OK"
  ModelValidationState.VALIDATION_FAILED -> "validation failed"
  ModelValidationState.NOT_VALIDATED -> "not validated on device"
}

private val LocalInferenceEngine.displayName: String
  get() = when (this) {
    LocalInferenceEngine.MNN -> "MNN"
    LocalInferenceEngine.ONNX_NEUROPILOT -> "ONNX Runtime · NeuroPilot"
  }

private fun formatBytes(bytes: Long): String = when {
  bytes <= 0L -> "size not reported"
  bytes < 1_000_000_000L -> String.format(java.util.Locale.ROOT, "%.2f MB", bytes / 1_000_000.0)
  else -> String.format(java.util.Locale.ROOT, "%.2f GB", bytes / 1_000_000_000.0)
}
