package com.nous.hub

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nous.hub.data.ai.BackendCapability
import com.nous.hub.data.ai.GenerationStats
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.ObservedBackend
import com.nous.hub.ui.screens.chat.BackendBenchmarkRow
import com.nous.hub.ui.screens.chat.BackendBenchmarkStatus
import com.nous.hub.ui.screens.chat.ChatBenchmarkUiState
import com.nous.hub.ui.screens.chat.ChatGenerationPhase
import com.nous.hub.ui.screens.chat.ChatScreen
import com.nous.hub.ui.screens.chat.ChatUiState
import com.nous.hub.ui.theme.NousTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatRuntimeControlsTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun backendPickerExplainsUnsupportedOptionsAndRunsExplicitBenchmark() {
    var benchmarkRequested = false
    composeRule.setContent {
      NousTheme {
        ChatScreen(
          state = ChatUiState(
            modelName = "Qwen on device",
            modelId = "qwen.synthetic",
            modelReady = true,
            selectedBackend = InferenceBackend.CPU,
            backendCapabilities = listOf(
              BackendCapability(InferenceBackend.CPU, supported = true),
              BackendCapability(InferenceBackend.GPU, supported = false, reason = "GPU support is not included in this runtime."),
              BackendCapability(InferenceBackend.NPU, supported = false, reason = "NPU support is not included in this runtime."),
            ),
          ),
          onPromptChange = {},
          onSend = {},
          onCancelGeneration = {},
          onDownload = {},
          onCancelDownload = {},
          onConfirmDownload = {},
          onRetryLoad = {},
          onSelectBackend = {},
          onRunBenchmark = { benchmarkRequested = true },
          onCancelBenchmark = {},
          onA2uiAction = {},
          onA2uiDataChange = { _, _, _ -> },
        )
      }
    }

    composeRule.onNodeWithText("Inference backend").performClick()
    composeRule.onNodeWithText("GPU support is not included in this runtime.").assertIsDisplayed()
    composeRule.onNodeWithText("NPU support is not included in this runtime.").assertIsDisplayed()
    composeRule.onNodeWithContentDescription("GPU, GPU support is not included in this runtime.").assertIsNotEnabled()
    composeRule.onNodeWithText("Compare CPU · GPU · NPU").performClick()
    composeRule.runOnIdle { assertTrue(benchmarkRequested) }
  }

  @Test
  fun generationInfoShowsRequestedAndEffectiveBackendAndMeasuredStats() {
    composeRule.setContent {
      NousTheme {
        ChatScreen(
          state = ChatUiState(
            modelName = "Qwen on device",
            modelId = "qwen.synthetic",
            modelReady = true,
            generationPhase = ChatGenerationPhase.COMPLETE,
            generationStats = GenerationStats(
              requestedBackend = InferenceBackend.GPU,
              observedBackend = ObservedBackend.CPU,
              modelId = "qwen.synthetic",
              promptTokens = 14,
              generatedTokens = 18,
              timeToFirstTokenMs = 350,
              prefillMs = 220,
              decodeMs = 1_100,
              tokensPerSecond = 16.36,
              totalMs = 1_450,
              stopReason = "eos",
              threadCount = 4,
              precision = "int4",
            ),
            benchmark = ChatBenchmarkUiState(),
          ),
          onPromptChange = {},
          onSend = {},
          onCancelGeneration = {},
          onDownload = {},
          onCancelDownload = {},
          onConfirmDownload = {},
          onRetryLoad = {},
          onSelectBackend = {},
          onRunBenchmark = {},
          onCancelBenchmark = {},
          onA2uiAction = {},
          onA2uiDataChange = { _, _, _ -> },
        )
      }
    }

    composeRule.onNodeWithText("Generation info").performClick()
    composeRule.onNodeWithText("Requested backend: GPU").assertIsDisplayed()
    composeRule.onNodeWithText("Effective backend: CPU").assertIsDisplayed()
    composeRule.onNodeWithText("Prompt tokens: 14 · generated tokens: 18").assertIsDisplayed()
    composeRule.onNodeWithText("Stop reason: eos").assertIsDisplayed()
  }

  @Test
  fun benchmarkDisplaysMixedBackendResultsAndCanBeCancelled() {
    var cancelled = false
    composeRule.setContent {
      NousTheme {
        ChatScreen(
          state = ChatUiState(
            modelName = "Qwen on device",
            modelReady = true,
            backendCapabilities = listOf(
              BackendCapability(InferenceBackend.CPU, supported = true),
              BackendCapability(InferenceBackend.GPU, supported = false, reason = "GPU support is not included in this runtime."),
              BackendCapability(InferenceBackend.NPU, supported = false, reason = "NPU support is not included in this runtime."),
            ),
            benchmark = ChatBenchmarkUiState(
              isRunning = true,
              currentBackend = InferenceBackend.CPU,
              results = listOf(
                BackendBenchmarkRow(InferenceBackend.CPU, BackendBenchmarkStatus.RUNNING),
                BackendBenchmarkRow(InferenceBackend.GPU, BackendBenchmarkStatus.UNAVAILABLE, reason = "GPU support is not included in this runtime."),
                BackendBenchmarkRow(InferenceBackend.NPU, BackendBenchmarkStatus.FAILED, reason = "Couldn’t benchmark this backend."),
              ),
            ),
          ),
          onPromptChange = {},
          onSend = {},
          onCancelGeneration = {},
          onDownload = {},
          onCancelDownload = {},
          onConfirmDownload = {},
          onRetryLoad = {},
          onSelectBackend = {},
          onRunBenchmark = {},
          onCancelBenchmark = { cancelled = true },
          onA2uiAction = {},
          onA2uiDataChange = { _, _, _ -> },
        )
      }
    }

    composeRule.onNodeWithText("Inference backend").performClick()
    composeRule.onNodeWithText("Benchmarking CPU…").assertIsDisplayed()
    composeRule.onNodeWithText("GPU · Unavailable · GPU support is not included in this runtime.").assertIsDisplayed()
    composeRule.onNodeWithText("NPU · Failed · Couldn’t benchmark this backend.").assertIsDisplayed()
    composeRule.onNodeWithText("Cancel benchmark").performClick()
    composeRule.runOnIdle { assertTrue(cancelled) }
  }
}
