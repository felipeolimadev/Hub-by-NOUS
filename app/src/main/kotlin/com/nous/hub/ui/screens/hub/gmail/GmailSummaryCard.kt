package com.nous.hub.ui.screens.hub.gmail

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope
import com.nous.hub.data.NousGraph
import com.nous.hub.data.gmail.GMAIL_READONLY_SCOPE
import com.nous.hub.data.gmail.EncryptedGmailSummaryCache
import com.nous.hub.data.gmail.SummarySourceBasis
import com.nous.hub.ui.screens.hub.HubCardShell
import com.nous.hub.ui.screens.hub.nousClickable
import com.nous.hub.ui.theme.LocalAccent
import com.nous.hub.ui.theme.NousEmailSub
import com.nous.hub.ui.theme.NousTextPrimary
import com.nous.hub.ui.theme.accentColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
fun GmailSummaryCard(
  refreshNonce: Long,
  onOpenChat: () -> Unit,
  onWorkingChanged: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  topStrip: (@Composable () -> Unit)? = null,
) {
  val context = LocalContext.current
  val vm: GmailViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
    GmailViewModel(
      inference = SharedGmailSummaryModel(NousGraph.localInferenceRepository),
      cache = EncryptedGmailSummaryCache(context.applicationContext),
    )
  }
  val state by vm.uiState.collectAsStateWithLifecycle()
  var authorizationBusy by remember { mutableStateOf(false) }
  var forceAfterConsent by remember { mutableStateOf(false) }

  val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
    authorizationBusy = false
    if (result.resultCode == Activity.RESULT_OK && result.data != null) {
      val token = runCatching {
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(result.data!!).accessToken
      }.getOrNull()
      if (token.isNullOrBlank()) vm.permissionNeeded() else vm.authorized(token, forceAfterConsent)
    } else {
      vm.authorizationCancelled()
    }
  }

  fun authorize(force: Boolean) {
    if (authorizationBusy || state.isWorking) return
    forceAfterConsent = force
    authorizationBusy = true
    val request = AuthorizationRequest.builder()
      .setRequestedScopes(listOf(Scope(GMAIL_READONLY_SCOPE)))
      .build()
    Identity.getAuthorizationClient(context).authorize(request)
      .addOnSuccessListener { authorization ->
        val pending = authorization.pendingIntent
        if (pending != null) {
          launcher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
        } else {
          authorizationBusy = false
          val token = authorization.accessToken
          if (token.isNullOrBlank()) vm.permissionNeeded() else vm.authorized(token, force)
        }
      }
      .addOnFailureListener {
        authorizationBusy = false
        vm.authorizationFailed()
      }
  }

  // Pull-to-refresh is an explicit refresh action. No Gmail fetch runs in background.
  LaunchedEffect(refreshNonce) {
    if (refreshNonce > 0L && state.phase != GmailPhase.NOT_CONNECTED && state.phase != GmailPhase.CANCELLED) {
      authorize(force = true)
    }
  }
  LaunchedEffect(state.isWorking, authorizationBusy) { onWorkingChanged(state.isWorking || authorizationBusy) }

  HubCardShell(
    modifier = modifier.defaultMinSize(minHeight = 220.dp),
    contentPadding = PaddingValues(22.dp),
    topStrip = topStrip,
  ) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Gmail", style = MaterialTheme.typography.titleMedium, color = NousTextPrimary)
          Text("Last 7 days", style = MaterialTheme.typography.labelMedium, color = NousEmailSub)
        }
      }

      val summary = state.summary
      if (summary != null) {
        if (state.phase == GmailPhase.PERMISSION_REQUIRED) {
          Text(
            state.errorMessage ?: "Allow read-only access to Gmail previews to update this summary. Your saved summary remains available.",
            style = MaterialTheme.typography.bodySmall,
            color = NousEmailSub,
          )
          ActionButton("Allow snippet access", enabled = !authorizationBusy) { authorize(force = true) }
        }
        if (state.phase == GmailPhase.MODEL_UNAVAILABLE) {
          Text(state.errorMessage ?: "The local model is unavailable. Your saved summary remains available.", style = MaterialTheme.typography.bodySmall, color = NousEmailSub)
          ActionButton("Open Chat to install the model", enabled = true, onClick = onOpenChat)
        }
        androidx.compose.foundation.text.selection.SelectionContainer {
          Text(
            text = summary.text,
            style = MaterialTheme.typography.bodyMedium,
            color = NousTextPrimary,
          )
        }
        Text(
          when (summary.sourceBasis) {
            SummarySourceBasis.SNIPPETS -> "Based on Gmail previews"
            SummarySourceBasis.SUBJECTS_ONLY -> "Based on subjects only"
          },
          style = MaterialTheme.typography.labelSmall,
          color = NousEmailSub,
        )
        val coverage = if (state.isPartial) {
          if (state.estimatedTotal > state.analyzedCount) {
            "Sampled ${state.analyzedCount} of about ${state.estimatedTotal} messages · coverage is partial"
          } else "Sampled ${state.analyzedCount} messages · coverage is partial"
        } else "Analyzed ${state.analyzedCount} messages"
        Text(
          text = "$coverage${state.generatedAtMillis?.let { " · Updated ${formatUpdatedAt(it)}" }.orEmpty()}",
          style = MaterialTheme.typography.labelSmall,
          color = NousEmailSub,
        )
        if (state.errorMessage != null) {
          state.errorMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = NousEmailSub) }
        }
      } else {
        when (state.phase) {
          GmailPhase.NOT_CONNECTED, GmailPhase.CANCELLED -> {
            Text(
              "Connect Gmail to summarize recent messages. NOUS requests Gmail read-only access and fetches only message previews and selected headers, not full bodies or attachments. Processing stays on this device.",
              style = MaterialTheme.typography.bodySmall,
              color = NousEmailSub,
            )
            state.errorMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = NousEmailSub) }
            ActionButton("Connect Gmail", enabled = !authorizationBusy) { authorize(force = false) }
          }
          GmailPhase.PERMISSION_REQUIRED -> {
            Text(
              state.errorMessage ?: "To summarize previews, Gmail needs an additional read-only permission. NOUS requests short Gmail snippets and headers only; the full message body and attachments are not fetched.",
              style = MaterialTheme.typography.bodySmall,
              color = NousEmailSub,
            )
            ActionButton("Allow snippet access", enabled = !authorizationBusy) { authorize(force = false) }
          }
          GmailPhase.EMPTY -> Text("No messages arrived in the last 7 days.", style = MaterialTheme.typography.bodyMedium, color = NousEmailSub)
          GmailPhase.ERROR -> {
            Text(state.errorMessage ?: "Gmail couldn't update. Try again.", style = MaterialTheme.typography.bodySmall, color = NousEmailSub)
            ActionButton("Try again", enabled = !authorizationBusy) { authorize(force = true) }
          }
          GmailPhase.MODEL_UNAVAILABLE -> {
            Text(state.errorMessage ?: "The local model is unavailable.", style = MaterialTheme.typography.bodySmall, color = NousEmailSub)
            ActionButton("Open Chat to install the model", enabled = true, onClick = onOpenChat)
          }
          GmailPhase.MODEL_BUSY -> {
            Text(state.errorMessage ?: "The local model is busy. Try again shortly.", style = MaterialTheme.typography.bodySmall, color = NousEmailSub)
            ActionButton("Try again", enabled = true) { authorize(force = false) }
          }
          GmailPhase.CHECKING_INBOX, GmailPhase.PREPARING_MODEL, GmailPhase.SUMMARIZING, GmailPhase.READY -> Unit
        }
        state.checkedMessageCount?.takeIf { it > 0 }?.let { checkedCount ->
          Text(
            text = formatCheckedCoverage(
              messageCount = checkedCount,
              estimatedTotal = state.checkedEstimatedTotal ?: checkedCount,
              isPartial = state.checkedIsPartial == true,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = NousEmailSub,
          )
        }
      }

      if (state.isWorking || authorizationBusy) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          CircularProgressIndicator(modifier = Modifier.size(20.dp), color = accentColor(), strokeWidth = 2.dp)
          Text(
            when (state.phase) {
              GmailPhase.PREPARING_MODEL -> "Preparing the local model…"
              GmailPhase.SUMMARIZING -> "Summarizing previews on this device…"
              else -> "Checking Gmail…"
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = NousEmailSub,
          )
          Text("Cancel", style = MaterialTheme.typography.labelLarge, color = accentColor(), modifier = Modifier.height(48.dp).nousClickable { vm.cancelCurrentWork() }.padding(horizontal = 8.dp, vertical = 14.dp))
        }
      } else if (summary != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          ActionButton("Refresh", enabled = true, modifier = Modifier.weight(1f)) { authorize(force = true) }
          ActionButton("Disconnect", enabled = true, secondary = true, modifier = Modifier.weight(1f)) {
            vm.disconnect()
            Identity.getAuthorizationClient(context).revokeAccess(RevokeAccessRequest.builder().build())
          }
        }
      }
    }
  }
}

@Composable
private fun ActionButton(
  label: String,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  secondary: Boolean = false,
  onClick: () -> Unit,
) {
  Box(
    modifier = modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp))
      .background(if (secondary) accentColor().copy(alpha = 0.10f) else accentColor())
      .nousClickable(enabled = enabled, onClick = onClick)
      .semantics { role = Role.Button },
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = if (secondary) accentColor() else LocalAccent.current.onAccent,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 8.dp),
    )
  }
}

private fun formatUpdatedAt(epochMillis: Long): String =
  DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.getDefault())
    .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

private fun formatCheckedCoverage(messageCount: Int, estimatedTotal: Int, isPartial: Boolean): String =
  if (isPartial && estimatedTotal > messageCount) {
    "Checked $messageCount of about $estimatedTotal messages · coverage is partial"
  } else if (isPartial) {
    "Checked $messageCount messages · coverage is partial"
  } else {
    "Checked $messageCount messages"
  }
