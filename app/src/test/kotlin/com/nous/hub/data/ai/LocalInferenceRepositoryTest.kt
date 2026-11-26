package com.nous.hub.data.ai

import com.nous.hub.data.modelhub.InstalledModel
import com.nous.hub.data.modelhub.ModelCompatibility
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalInferenceRepositoryTest {
  @Test
  fun isolatedGenerationUsesSeparateEngineEntryPoint() = runTest {
    val fake = FakeEngine()
    val repository = repository(fake)
    repository.selectModel(mnnModel())

    val result = repository.generateIsolated("summarize synthetic messages")

    assertTrue(result.isSuccess)
    assertEquals("isolated result", result.getOrThrow())
    assertEquals(1, fake.isolatedCalls)
    assertEquals(0, fake.chatCalls)
  }

  @Test
  fun concurrentChatGenerationFailsFastWhileIsolatedCallOwnsLease() = runTest {
    val entered = CompletableDeferred<Unit>()
    val fake = FakeEngine(
      isolatedFlow = flow {
        entered.complete(Unit)
        kotlinx.coroutines.awaitCancellation()
      },
    )
    val repository = repository(fake)
    repository.selectModel(mnnModel())
    val isolated = async { repository.generateIsolated("synthetic prompt") }
    entered.await()

    assertFalse(repository.prepare())
    assertTrue(repository.readiness.value.isGenerating)
    assertTrue(repository.readiness.value.errorMessage.orEmpty().contains("busy"))

    val chatEvents = mutableListOf<GenerationEvent>()
    repository.generateChat("ordinary chat message").collect { chatEvents += it }

    assertEquals(1, chatEvents.size)
    assertTrue((chatEvents.single() as GenerationEvent.Failure).message.contains("busy"))
    isolated.cancelAndJoin()
  }

  @Test
  fun prepareWithoutSelectedModelReportsExplicitReason() = runTest {
    val repository = repository(FakeEngine())

    assertFalse(repository.prepare())
    assertTrue(repository.readiness.value.errorMessage.orEmpty().contains("No on-device model is selected"))
  }

  @Test
  fun modelInstalledForAnotherEngineIsNeverSilentlyFallback() = runTest {
    val repository = repository(FakeEngine())
    repository.selectModel(mnnModel().copy(repoId = "onnx/repo", engine = LocalInferenceEngine.ONNX_NEUROPILOT))

    assertFalse(repository.prepare())
    val error = repository.readiness.value.errorMessage.orEmpty()
    assertTrue(error.contains("installed for ONNX Runtime"))
    assertTrue(error.contains("No engine fallback"))
  }

  @Test
  fun missingPackageDirectoryIsReportedAsIncomplete() = runTest {
    val repository = LocalInferenceRepository(
      cacheDirectory = File("/cache"),
      modelDirectoryProvider = { _, _ -> null },
      engineFactory = { _, _, _, _, _ -> FakeEngine() },
    )
    repository.selectModel(mnnModel())

    assertFalse(repository.prepare())
    assertTrue(repository.readiness.value.errorMessage.orEmpty().contains("missing or incomplete"))
  }

  @Test
  fun onnxEngineRoutesToThePackagedRuntimeInsteadOfBlocking() = runTest {
    val repository = repository(FakeEngine())
    repository.selectEngine(LocalInferenceEngine.ONNX_NEUROPILOT)
    repository.selectModel(
      mnnModel().copy(repoId = "onnx/repo", engine = LocalInferenceEngine.ONNX_NEUROPILOT),
    )

    assertTrue(repository.prepare())
    assertTrue(repository.readiness.value.isReady)
  }

  @Test
  fun onnxEngineLoadFailureIsReportedVerbatim() = runTest {
    val failure = "ONNX Runtime could not create a session for this graph: " +
      "RegisterExecutionProviderLibrary(neuropilot): libneuron_op_capability.so not found"
    val repository = repository(FakeEngine(loadState = ModelReadiness.Failed(failure)))
    repository.selectEngine(LocalInferenceEngine.ONNX_NEUROPILOT)
    repository.selectModel(
      mnnModel().copy(repoId = "onnx/repo", engine = LocalInferenceEngine.ONNX_NEUROPILOT),
    )

    assertFalse(repository.prepare())
    assertEquals(failure, repository.readiness.value.errorMessage)
  }

  private fun repository(engine: FakeEngine) = LocalInferenceRepository(
    cacheDirectory = File("/cache"),
    modelDirectoryProvider = { _, _ -> File("/installed/model") },
    engineFactory = { _, _, _, _, _ -> engine },
  )

  private fun mnnModel() = InstalledModel(
    repoId = "selected-model",
    engine = LocalInferenceEngine.MNN,
    format = "MNN",
    totalBytes = 100L,
    directory = "/installed/model",
    compatibility = ModelCompatibility.REQUIRES_VALIDATION,
  )

  private class FakeEngine(
    private val isolatedFlow: Flow<GenerationEvent> = flowOf(
      GenerationEvent.Token("isolated "),
      GenerationEvent.Complete("isolated result"),
    ),
    private val loadState: ModelReadiness? = null,
  ) : LocalGenerationEngine {
    private val _readiness = MutableStateFlow<ModelReadiness>(ModelReadiness.Unchecked)
    override val readiness = _readiness
    var isolatedCalls = 0
    var chatCalls = 0

    override suspend fun load() {
      _readiness.value = loadState ?: ModelReadiness.Ready(File("/installed/model"))
    }

    override fun generate(prompt: String): Flow<GenerationEvent> {
      chatCalls++
      return flowOf(GenerationEvent.Complete("chat result"))
    }

    override fun generateIsolated(prompt: String): Flow<GenerationEvent> {
      isolatedCalls++
      return isolatedFlow
    }

    override fun cancelGeneration() = Unit
    override fun close() = Unit
  }
}
