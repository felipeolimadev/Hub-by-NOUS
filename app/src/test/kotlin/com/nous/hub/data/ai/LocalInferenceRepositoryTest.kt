package com.nous.hub.data.ai

import com.nous.hub.data.modeldelivery.DeliveryState
import com.nous.hub.data.modeldelivery.DeliveryStatus
import com.nous.hub.data.modeldelivery.ModelDescriptor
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

  private fun repository(engine: FakeEngine) = LocalInferenceRepository(
    descriptorProvider = {
      ModelDescriptor("selected-model", "Selected model", 100L, null, "Apache-2.0", null)
    },
    deliveryState = MutableStateFlow(DeliveryState(status = DeliveryStatus.INSTALLED)),
    modelDirectoryProvider = { File("/installed/model") },
    cacheDirectory = File("/cache"),
    engineFactory = { _, _, _ -> engine },
  )

  private class FakeEngine(
    private val isolatedFlow: Flow<GenerationEvent> = flowOf(
      GenerationEvent.Token("isolated "),
      GenerationEvent.Complete("isolated result"),
    ),
  ) : LocalGenerationEngine {
    private val _readiness = MutableStateFlow<ModelReadiness>(ModelReadiness.Unchecked)
    override val readiness = _readiness
    var isolatedCalls = 0
    var chatCalls = 0

    override suspend fun load() {
      _readiness.value = ModelReadiness.Ready(File("/installed/model"))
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
