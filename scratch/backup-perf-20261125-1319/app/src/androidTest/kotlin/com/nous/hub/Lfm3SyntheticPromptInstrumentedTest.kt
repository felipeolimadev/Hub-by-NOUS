package com.nous.hub

import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nous.hub.data.NousGraph
import com.nous.hub.data.ai.GenerationEvent
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.InferenceResult
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises one synthetic Portuguese prompt through the production MNN engine path. */
@RunWith(AndroidJUnit4::class)
class Lfm3SyntheticPromptInstrumentedTest {
  @Before
  fun installGraph() {
    NousGraph.install(ApplicationProvider.getApplicationContext())
  }

  @Test
  fun syntheticPortuguesePromptReportsShapeAndLatencyWithoutLoggingText() = runBlocking {
    val startedAt = SystemClock.elapsedRealtime()
    val output = StringBuilder()
    var completed = false
    withTimeout(180_000) {
      NousGraph.localInferenceRepository.generateChat("Quem é você?").collect { event ->
        when (event) {
          is GenerationEvent.Token -> output.append(event.text)
          is GenerationEvent.Complete -> {
            output.clear()
            output.append(event.text)
            completed = true
          }
          is GenerationEvent.Failure -> throw AssertionError("Synthetic inference failed: ${event::class.simpleName}")
        }
      }
    }
    val elapsedMs = SystemClock.elapsedRealtime() - startedAt
    val text = output.toString()
    val equalCount = text.count { it == '=' }
    val uniqueCodePoints = text.codePoints().distinct().count()

    Log.i(
      "LFM3_SYNTH_TEST",
      "completed=$completed promptChars=12 outputChars=${text.length} equalChars=$equalCount " +
        "uniqueCodePoints=$uniqueCodePoints elapsedMs=$elapsedMs",
    )
    assertTrue("Synthetic generation did not complete normally.", completed)
    assertFalse("Synthetic response was empty.", text.isBlank())
    assertTrue("Synthetic response is only repeated equals signs.", equalCount < text.length)
  }

  @Test
  fun isolatedCpuGpuComparisonReportsPlacementAndNpuAvailability() = runBlocking {
    val repository = NousGraph.localInferenceRepository
    val prompt = "Quem é você?"
    val npu = repository.backendCapabilities.value.first { it.backend == InferenceBackend.NPU }
    assertFalse("NPU must remain disabled without a verified adapter.", npu.supported)
    assertFalse("Unavailable NPU must explain why.", npu.reason.isNullOrBlank())

    val cpuResult = withTimeout(180_000) {
      repository.generateBenchmarkResult(prompt, InferenceBackend.CPU)
    }
    assertTrue("Synthetic CPU benchmark failed.", cpuResult.isSuccess)
    val cpu = cpuResult.getOrThrow()
    assertSyntheticShape("cpu", cpu)
    logBenchmark("cpu", cpu)

    val gpuCapability = repository.backendCapabilities.value.first { it.backend == InferenceBackend.GPU }
    if (gpuCapability.supported) {
      val gpuResult = withTimeout(180_000) {
        repository.generateBenchmarkResult(prompt, InferenceBackend.GPU)
      }
      if (gpuResult.isSuccess) {
        val gpu = gpuResult.getOrThrow()
        assertSyntheticShape("opencl_requested", gpu)
        logBenchmark("opencl_requested", gpu)
      } else {
        // OpenCL package/driver/model compatibility is device-specific; preserve
        // diagnostic evidence without claiming a GPU result or failing CPU smoke.
        Log.i("LFM3_BENCHMARK", "backend=opencl_requested success=false failure=${gpuResult.exceptionOrNull()?.javaClass?.simpleName}")
      }
    } else {
      Log.i("LFM3_BENCHMARK", "backend=opencl_requested supported=false")
    }
    Log.i("LFM3_BENCHMARK", "backend=npu supported=false reasonPresent=${!npu.reason.isNullOrBlank()}")
    Unit
  }

  private fun assertSyntheticShape(backend: String, result: InferenceResult) {
    val text = result.text
    assertFalse("$backend returned an empty synthetic response.", text.isBlank())
    assertTrue("$backend returned a repeated-equals output.", text.count { it == '=' } < text.length)
    assertTrue("$backend returned a degenerate output.", text.codePoints().distinct().count() > 1)
  }

  private fun logBenchmark(backend: String, result: InferenceResult) {
    val stats = result.stats
    Log.i(
      "LFM3_BENCHMARK",
      "backend=$backend success=true outputChars=${result.text.length} " +
        "equalChars=${result.text.count { it == '=' }} uniqueCodePoints=${result.text.codePoints().distinct().count()} " +
        "requested=${stats?.requestedBackend} actual=${stats?.actualBackend} " +
        "placementVerified=${stats?.placementVerified} gpuActivity=${stats?.gpuActivityObserved} " +
        "lastGpuOperationMs=${stats?.lastGpuOperationMs} promptTokens=${stats?.promptTokens} " +
        "generatedTokens=${stats?.generatedTokens} ttftMs=${stats?.timeToFirstTokenMs} " +
        "prefillMs=${stats?.prefillMs} decodeMs=${stats?.decodeMs} tokPerSec=${stats?.tokensPerSecond} " +
        "totalMs=${stats?.totalMs} stop=${stats?.stopReason} threads=${stats?.threadCount} " +
        "precision=${stats?.precision}",
    )
  }
}

