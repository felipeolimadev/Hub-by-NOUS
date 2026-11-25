package com.nous.hub

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nous.hub.data.NousGraph
import com.nous.hub.data.ai.GenerationEvent
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.LocalInferenceRepository
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the GPU warm-up contract on a real engine instance:
 *  - the isolated warm-up leaves native session state clean,
 *  - two consecutive Chat turns both complete and stay on topic,
 *  - a longer (~330 token) prompt after them still produces a usable answer.
 */
@RunWith(AndroidJUnit4::class)
class MnnWarmUpChatInstrumentedTest {
  private lateinit var context: Context

  @Before
  fun installGraph() {
    context = ApplicationProvider.getApplicationContext()
    NousGraph.install(context)
  }

  @Test
  fun chatTurnsAfterGpuWarmUpAreValidAndLongPromptCompletes(): Unit = runBlocking {
    val repository = NousGraph.localInferenceRepository
    val gpuSupported = repository.backendCapabilities.value
      .firstOrNull { it.backend == InferenceBackend.GPU }?.supported == true
    assertTrue("OpenCL runtime is unavailable.", gpuSupported)

    val selected = repository.selectBackend(InferenceBackend.GPU)
    assertTrue("Backend selection failed: ${selected.exceptionOrNull()}", selected.isSuccess)
    try {
      // Triggers load() -> warm-up before readiness becomes Ready.
      assertTrue("The local model did not become ready.", repository.prepare())

      val first = chat(repository, "Responda em uma frase curta: o que é um inventário?")
      assertTrue("First Chat turn returned an empty answer.", first.first.isNotBlank())
      assertFalse("First Chat answer looks degenerate.", looksDegenerate(first.first))

      val second = chat(repository, "E qual é o primeiro passo para organizar um inventário?")
      assertTrue("Second Chat turn returned an empty answer.", second.first.isNotBlank())
      assertFalse("Second Chat answer looks degenerate.", looksDegenerate(second.first))
      val topicHits = TOPIC_WORDS.count { second.first.lowercase().contains(it) }
      assertTrue("Second Chat answer left the inventory topic.", topicHits >= 1)

      val long = repository.generateBenchmarkResult(
        prompt = LONG_PROMPT,
        backend = InferenceBackend.GPU,
        maxNewTokens = 48,
      )
      assertTrue("Long isolated turn failed: ${long.exceptionOrNull()}", long.isSuccess)
      val longResult = long.getOrThrow()
      val longTokens = longResult.stats?.promptTokens
      assertNotNull("Long isolated turn did not report a prompt token count.", longTokens)
      assertTrue("Long isolated answer is empty.", longResult.text.isNotBlank())
      assertFalse("Long isolated answer looks degenerate.", looksDegenerate(longResult.text))

      Log.i(
        "MNN_WARMUP_CHAT",
        "ok=true turn1Chars=${first.first.length} turn2Chars=${second.first.length} " +
          "turn2TopicHits=$topicHits turn2Generated=${second.second} " +
          "longPromptTokens=$longTokens longAnswerChars=${longResult.text.length}",
      )
    } finally {
      repository.selectBackend(InferenceBackend.CPU)
    }
  }

  private suspend fun chat(
    repository: LocalInferenceRepository,
    prompt: String,
  ): Pair<String, Int> {
    val events = repository.generateChat(prompt).toList()
    val failure = events.filterIsInstance<GenerationEvent.Failure>().lastOrNull()
    val complete = events.filterIsInstance<GenerationEvent.Complete>().lastOrNull()
    assertNotNull("Chat turn did not complete (failure=${failure?.message}).", complete)
    val answer = requireNotNull(complete).text
    return answer to (complete.stats?.generatedTokens ?: -1)
  }

  private fun looksDegenerate(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.length < 20) return false
    val repeated = trimmed.windowed(20, 1).groupingBy { it }.eachCount().values.maxOrNull() ?: 0
    return repeated > 4
  }

  private companion object {
    val TOPIC_WORDS = listOf("invent", "iten", "lista", "cont", "estoqu", "confer", "registr")

    // Neutral synthetic text, ~330 tokens; no personal data, no external action.
    const val LONG_PROMPT = "Este texto é sintético e neutro, sem nomes próprios, contas ou dados pessoais. " +
      "Ele serve apenas para exercitar uma entrada longa com frases completas e variadas. " +
      "A rotina começa com uma revisão de inventário. Um responsável fictício confere se cada item listado " +
      "possui nome, categoria, quantidade e data de atualização. Quando um campo está vazio, o item é marcado " +
      "para conferência e segue para uma segunda etapa, onde duas pessoas comparam a lista com um registro anterior. " +
      "Divergências pequenas são corrigidas na hora; divergências grandes geram uma nota de acompanhamento. " +
      "Em seguida, a rotina descreve a organização de uma agenda semanal. Cada bloco de trabalho recebe um título " +
      "curto, um objetivo explícito e uma duração aproximada. Reuniões longas são divididas em partes menores, " +
      "com pausas entre elas, para que o foco se mantenha estável. Ao final do dia, um resumo de cinco linhas " +
      "registra o que foi concluído, o que ficou pendente e qual é o próximo passo combinado. " +
      "Por fim, a rotina encerra com uma checagem de qualidade. A checagem pergunta se todas as seções estão " +
      "presentes, se os títulos são consistentes e se nenhuma instrução contradiz outra. Responda em uma frase " +
      "curta: qual é o objetivo principal dessa rotina?"
  }
}
