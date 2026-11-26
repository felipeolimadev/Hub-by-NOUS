package com.nous.hub.ui.screens.logs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nous.hub.data.log.AppLogs
import com.nous.hub.ui.theme.NousBackground
import com.nous.hub.ui.theme.NousDangerText
import com.nous.hub.ui.theme.NousStaleText
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.accentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Monospace line style for the raw log. */
private val LogLineStyle =
  TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 15.sp)

/** Clipboard/share payloads above this size are trimmed from the oldest end. */
private const val SHARE_CHAR_LIMIT = 150_000

/** Refresh cadence for the viewer while it is open. */
private const val REFRESH_MS = 700L

/**
 * On-device log viewer — the "send the log without a PC" path.
 *
 * The screen shows the persisted file history (including the **previous session** rotated to
 * `nous.log.1`) plus everything the current session has written, and offers Copy (whole log),
 * Share (ACTION_SEND text) and Clear (explicit confirmation).
 */
@Composable
fun LogViewerScreen(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var text by remember { mutableStateOf("") }
  var previousSessionLines by remember { mutableStateOf(0) }
  var seenRevision by remember { mutableLongStateOf(-1L) }
  var status by remember { mutableStateOf<String?>(null) }
  var confirmClear by remember { mutableStateOf(false) }

  // Poll the revision counter instead of the file: re-read only when something was written,
  // and do the (up to 2 MB × 2) read off the main thread so the list never janks.
  LaunchedEffect(Unit) {
    while (true) {
      val current = AppLogs.revision()
      if (current != seenRevision) {
        seenRevision = current
        val snapshot =
          withContext(Dispatchers.IO) {
            AppLogs.fullText() to AppLogs.instance().previousSessionLineCount()
          }
        text = snapshot.first
        previousSessionLines = snapshot.second
      }
      delay(REFRESH_MS)
    }
  }

  LaunchedEffect(status) {
    if (status != null) {
      delay(2_500)
      status = null
    }
  }

  val lines = remember(text) { text.lineSequence().toList() }
  val listState = rememberLazyListState()
  var stickToBottom by remember { mutableStateOf(true) }

  LaunchedEffect(listState) {
    snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
      .collect { (scrolling, canScrollForward) ->
        if (scrolling && canScrollForward) stickToBottom = false
        if (!canScrollForward) stickToBottom = true
      }
  }
  LaunchedEffect(lines.size) {
    if (stickToBottom && lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
  }

  Column(modifier = modifier.fillMaxSize().background(NousBackground).padding(horizontal = 20.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      OutlinedButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
      Spacer(Modifier.weight(1f))
      Button(
        onClick = {
          scope.launch {
            val full = withContext(Dispatchers.IO) { AppLogs.fullText() }
            status = copyToClipboard(context, full)
          }
        },
        modifier =
          Modifier.heightIn(min = 48.dp)
            .semantics { contentDescription = "Copy the full app log to the clipboard" },
      ) { Text("Copy") }
      OutlinedButton(
        onClick = {
          scope.launch {
            val full = withContext(Dispatchers.IO) { AppLogs.fullText() }
            status = shareLog(context, full)
          }
        },
        modifier =
          Modifier.heightIn(min = 48.dp)
            .semantics { contentDescription = "Share the app log with another app" },
      ) { Text("Share") }
    }

    Text(
      text = "App log",
      style = MaterialTheme.typography.titleMedium,
      color = NousTextPrimary,
      modifier = Modifier.padding(top = 4.dp).semantics { heading() },
    )
    Text(
      text = buildString {
        append("Includes this session and the previous one, kept after a crash. ")
        append("${lines.size} lines")
        if (previousSessionLines > 0) append(" · $previousSessionLines from the previous session")
        append('.')
      },
      style = MaterialTheme.typography.bodySmall,
      color = NousTextMuted,
      modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
    )
    val location = AppLogs.fileLocation()
    Text(
      text =
        if (location.isBlank()) {
          "Stored in app-private storage"
        } else {
          "App-private storage · ${location.substringAfter("/files/", "logs/nous.log")}"
        },
      style = MaterialTheme.typography.bodySmall,
      color = NousTextMuted,
      modifier = Modifier.padding(bottom = 8.dp),
    )

    status?.let { message ->
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = accentColor(),
        modifier =
          Modifier.padding(bottom = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
      )
    }

    Column(
      modifier =
        Modifier.weight(1f)
          .fillMaxWidth()
          .background(NousSurface)
          .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
      LazyColumn(
        state = listState,
        modifier =
          Modifier.fillMaxSize()
            .semantics {
              contentDescription = "App log, ${lines.size} lines, newest at the bottom"
            },
        verticalArrangement = Arrangement.spacedBy(1.dp),
      ) {
        items(lines) { line ->
          Text(text = line, style = LogLineStyle, color = logLineColor(line))
        }
      }
    }

    OutlinedButton(
      onClick = { confirmClear = true },
      modifier =
        Modifier.fillMaxWidth()
          .padding(vertical = 10.dp)
          .defaultMinSize(minHeight = 48.dp)
          .semantics { contentDescription = "Clear the stored app log" },
    ) { Text("Clear log") }
  }

  if (confirmClear) {
    AlertDialog(
      onDismissRequest = { confirmClear = false },
      title = { Text("Clear the app log?") },
      text = {
        Text(
          "This deletes this session and the previous session from app-private storage. " +
            "Copy or share the log first if you still need it.",
        )
      },
      confirmButton = {
        Button(
          onClick = {
            AppLogs.instance().clear()
            confirmClear = false
            seenRevision = -1L
            status = "Log cleared"
          },
        ) { Text("Clear") }
      },
      dismissButton = {
        OutlinedButton(onClick = { confirmClear = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun logLineColor(line: String): Color = when {
  line.contains("| ERROR |") -> NousDangerText
  line.contains("| WARN |") -> NousStaleText
  line.contains("| DEBUG |") -> NousTextMuted
  line.contains("| INFO |") -> NousTextPrimary
  line.startsWith("===") -> accentColor()
  else -> NousTextMuted
}

private fun copyToClipboard(context: Context, fullText: String): String {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    ?: return "Clipboard unavailable"
  val copied = runCatching {
    clipboard.setPrimaryClip(ClipData.newPlainText("NOUS app log", fullText))
    true
  }.getOrDefault(false)
  if (copied) return "Copied the full log to the clipboard."
  val fallback = fullText.takeLast(SHARE_CHAR_LIMIT)
  val retried = runCatching {
    clipboard.setPrimaryClip(ClipData.newPlainText("NOUS app log", fallback))
    true
  }.getOrDefault(false)
  return if (retried) {
    "The log was too large for the clipboard; copied the most recent part."
  } else {
    "Could not copy the log."
  }
}

private fun shareLog(context: Context, fullText: String): String {
  val payload = if (fullText.length > SHARE_CHAR_LIMIT) {
    "[Earlier lines trimmed for sharing — use Copy for the full log]\n" +
      fullText.takeLast(SHARE_CHAR_LIMIT)
  } else {
    fullText
  }
  val intent =
    Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, "NOUS app log")
      putExtra(Intent.EXTRA_TEXT, payload)
    }
  return runCatching {
    context.startActivity(Intent.createChooser(intent, "Share app log"))
    "Opening the share sheet."
  }.getOrElse { "No app is available to share the log." }
}
