package com.nous.hub

import androidx.test.core.app.ApplicationProvider
import com.nous.hub.data.NousGraph
import com.nous.hub.data.gmail.GmailClient
import com.nous.hub.data.gmail.GmailMessage
import com.nous.hub.data.gmail.GmailSummaryOutputException
import com.nous.hub.data.gmail.GmailSummaryPrompt
import com.nous.hub.data.gmail.GmailWindowResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Runs the selected local MNN model only on synthetic inboxes; generated text is never logged. */
class GmailMnnParserInstrumentedTest {
  @Before fun installGraph() {
    NousGraph.install(ApplicationProvider.getApplicationContext())
  }

  @Test fun selectedLocalModelProducesUsefulPlainTextForSyntheticPortugueseAndSpanishInboxes() = runBlocking {
    val inference = NousGraph.localInferenceRepository
    assertTrue("Selected local model is not installed/ready.", inference.prepare())

    val now = System.currentTimeMillis()
    val portuguese = syntheticWindow(
      id = "synthetic-pt-001",
      now = now,
      subject = "Revisão do projeto sintético",
      snippet = "A equipe deve revisar o plano do projeto até sexta-feira e confirmar a reunião de segunda-feira.",
    )
    val spanish = syntheticWindow(
      id = "synthetic-es-001",
      now = now,
      subject = "Revisión del proyecto sintético",
      snippet = "El equipo debe revisar el plan del proyecto antes del viernes y confirmar la reunión del lunes.",
    )

    val portugueseResult = generatePlainSummary(portuguese, "pt-BR")
    val spanishResult = generatePlainSummary(spanish, "es-ES")

    assertUsefulPlainText("pt-BR", portugueseResult)
    assertUsefulPlainText("es-ES", spanishResult)
  }

  private suspend fun generatePlainSummary(window: GmailWindowResult, locale: String) = withTimeout(180_000) {
    GmailSummaryPrompt.generate(window, locale) { prompt ->
      NousGraph.localInferenceRepository.generateIsolated(prompt)
    }
  }

  private fun assertUsefulPlainText(locale: String, result: Result<com.nous.hub.data.gmail.GmailSummary>) {
    val failure = result.exceptionOrNull()
    val summary = result.getOrNull()
    val diagnostics = summary?.text?.let(::safeShape) ?: "failure=${failure?.let { safeFailure(it) } ?: "UNKNOWN"}"
    assertTrue("Synthetic $locale summary failed: $diagnostics", summary != null)

    val text = requireNotNull(summary).text
    val words = text.split(Regex("\\s+")).count(String::isNotBlank)
    assertTrue("Synthetic $locale summary was too short: ${safeShape(text)}", text.length >= 25 && words >= 5)
    assertTrue("Synthetic $locale output was not plain text: ${safeShape(text)}", isPlainText(text))
  }

  private fun isPlainText(text: String): Boolean =
    !(text.trim().startsWith('{') && text.trim().endsWith('}')) &&
      !(text.trim().startsWith('[') && text.trim().endsWith(']')) &&
      "```" !in text && "BEGIN_UNTRUSTED_DATA" !in text && "END_UNTRUSTED_DATA" !in text

  private fun safeShape(text: String): String {
    val bulletCount = text.lineSequence().count { line ->
      line.trimStart().matches(Regex("^(?:[-*•]\\s+|\\d+[.)]\\s+).+"))
    }
    return "chars=${text.length},words=${text.split(Regex("\\s+")).count(String::isNotBlank)},lines=${text.lineSequence().count()},bullets=$bulletCount,plain=${isPlainText(text)}"
  }

  private fun safeFailure(failure: Throwable): String = when (failure) {
    is GmailSummaryOutputException -> "OUTPUT_INVALID"
    else -> failure::class.simpleName ?: "UNKNOWN"
  }

  private fun syntheticWindow(id: String, now: Long, subject: String, snippet: String) = GmailWindowResult(
    messages = listOf(
      GmailMessage(
        id = id,
        internalDateMillis = now - 60_000,
        sender = "Synthetic Sender",
        subject = subject,
        snippet = snippet,
      ),
    ),
    windowStartMillis = now - GmailClient.SEVEN_DAYS_MILLIS,
    windowEndMillis = now,
    isPartial = false,
    estimatedTotal = 1,
  )
}
