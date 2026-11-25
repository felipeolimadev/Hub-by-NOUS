package com.nous.hub.data.gmail

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailSummaryTest {
  @Test fun batchesSyntheticInputAndReturnsPlainTextWithoutChatHistory() = runTest {
    val window = window((1..11).map { sample("m$it", "planning", "Review by Friday") })
    val prompts = mutableListOf<String>()
    val outputs = ArrayDeque(listOf(VALID_TEXT, VALID_TEXT, "Planning has one clear follow-up."))
    val result = GmailSummaryPrompt.generate(window, "pt-BR") { prompt ->
      prompts += prompt
      Result.success(outputs.removeFirst())
    }.getOrThrow()

    assertEquals(3, prompts.size) // two bounded input batches and one synthesis pass
    assertEquals(11, window.messages.size)
    assertEquals("Planning has one clear follow-up.", result.text)
    assertEquals(SummarySourceBasis.SNIPPETS, result.sourceBasis)
    assertTrue(prompts.first().contains("BEGIN_UNTRUSTED_DATA"))
    assertTrue(prompts.first().contains("plain-text summary"))
    assertFalse(prompts.any { it.contains("FORMAT RETRY") || it.contains("Output exactly compact JSON") })
  }

  @Test fun subjectOnlySourceIsExplicitInReturnedSummary() = runTest {
    val window = window(listOf(sample("m1", "Quarterly review", "")))
    val result = GmailSummaryPrompt.generate(window, "en-US") {
      Result.success("One project update needs attention.")
    }.getOrThrow()
    assertEquals(SummarySourceBasis.SUBJECTS_ONLY, result.sourceBasis)
  }

  @Test fun invalidFirstResponseFailsWithoutAFormattingRetryOrEmailFallback() = runTest {
    var calls = 0
    val result = GmailSummaryPrompt.generate(
      window(listOf(sample("m1", "Synthetic subject", "Synthetic preview"))), "en-US",
    ) { prompt ->
      calls++
      assertFalse(prompt.contains("FORMAT RETRY"))
      Result.success("<think>private reasoning</think>")
    }
    assertTrue(result.isFailure)
    assertTrue(result.exceptionOrNull() is GmailSummaryOutputException)
    assertEquals(1, calls)
  }

  @Test fun normalizesWhitespaceAndPreservesRtlCjkAndBullets() {
    val raw = "  今日の更新があります。\r\n\r\n  مرحبًا بالعالم.\r\n- Next step  "
    val summary = normalizeSummaryText(raw)
    assertEquals("今日の更新があります。\n\nمرحبًا بالعالم.\n- Next step", summary.text)
  }

  @Test fun emptyBlocksMarkersJsonAndOversizedOutputAreNeverCacheable() {
    listOf(
      "  \n\u0000",
      "```text\\nSome text\\n```",
      "<think>hidden block</think>Visible text.",
      "{\"summary\":\"A JSON block.\"}",
      "BEGIN_UNTRUSTED_DATA\nsource\nEND_UNTRUSTED_DATA",
      "x".repeat(GmailSummaryPrompt.MAX_SUMMARY_CHARS + 1),
    ).forEach { raw ->
      kotlin.runCatching { normalizeSummaryText(raw) }.onSuccess { error("invalid output was accepted") }
    }
  }

  @Test fun encryptedLegacyLeadAndTopicsCacheMigratesWhilePreservingAccountAndTimestamp() {
    val account = "a".repeat(64)
    val source = "b".repeat(64)
    for (version in 1..2) {
      val oldJson = """
        {"version":$version,"accountHash":"$account","sourceFingerprint":"$source","modelId":"model-a","localeTag":"en-US","generatedAtMillis":1234,"analyzedCount":7,"estimatedTotal":9,"isPartial":true,"summary":{"lead":"Your week has two clear priorities.","topics":["Project: review the plan.","Planning: confirm a meeting."],"sourceBasis":"SNIPPETS"}}
      """.trimIndent()
      val migrated = decodeGmailSummaryCacheRecord(oldJson)
      assertEquals(version, migrated.version)
      assertEquals(account, migrated.accountHash)
      assertEquals(source, migrated.sourceFingerprint)
      assertEquals(1234L, migrated.generatedAtMillis)
      assertEquals(7, migrated.analyzedCount)
      assertEquals(9, migrated.estimatedTotal)
      assertTrue(migrated.isPartial)
      assertEquals(
        "Your week has two clear priorities.\n• Project: review the plan.\n• Planning: confirm a meeting.",
        migrated.summary.text,
      )
      assertEquals(SummarySourceBasis.SNIPPETS, migrated.summary.sourceBasis)
      assertTrue(shouldRegenerateSummary(migrated, account, source, "model-a", "en-US", force = false))
    }
  }

  @Test fun accountAndSourceChangesInvalidateCacheButUnchangedCacheIsReusable() {
    val account = accountFingerprint("person@example.test")
    val otherAccount = accountFingerprint("other@example.test")
    val firstSource = sourceFingerprint(window(listOf(sample("m1", "Subject", "Preview"))), "en-US", "model-a")
    val changedSource = sourceFingerprint(window(listOf(sample("m1", "Changed", "Preview"))), "en-US", "model-a")
    val record = GmailSummaryCacheRecord(
      accountHash = account,
      sourceFingerprint = firstSource,
      modelId = "model-a",
      localeTag = "en-US",
      generatedAtMillis = 1L,
      analyzedCount = 1,
      estimatedTotal = 1,
      isPartial = false,
      summary = GmailSummary("One project update needs attention.", SummarySourceBasis.SNIPPETS),
    )

    assertFalse(shouldRegenerateSummary(record, account, firstSource, "model-a", "en-US", force = false))
    assertTrue(shouldRegenerateSummary(record, account, changedSource, "model-a", "en-US", force = false))
    assertTrue(shouldRegenerateSummary(record, otherAccount, firstSource, "model-a", "en-US", force = false))
    assertTrue(shouldRegenerateSummary(record, account, firstSource, "model-a", "en-US", force = true))
    assertNotEquals(account, otherAccount)
  }

  @Test fun oldSummaryCacheVersionRemainsReadableButAlwaysRegenerates() {
    val record = GmailSummaryCacheRecord(
      version = 2,
      accountHash = accountFingerprint("person@example.test"),
      sourceFingerprint = "a".repeat(64),
      modelId = "model-a",
      localeTag = "en-US",
      generatedAtMillis = 1L,
      analyzedCount = 1,
      estimatedTotal = 1,
      isPartial = false,
      summary = GmailSummary("Old summary.\n• Prior topic.", SummarySourceBasis.SNIPPETS),
    )
    assertTrue(shouldRegenerateSummary(record, record.accountHash, record.sourceFingerprint, record.modelId, record.localeTag, false))
  }

  @Test fun cacheValidationRejectsEmptyMarkersAndOversizedPlainText() {
    val base = GmailSummaryCacheRecord(
      accountHash = "a".repeat(64),
      sourceFingerprint = "b".repeat(64),
      modelId = "model-a",
      localeTag = "en-US",
      generatedAtMillis = 1L,
      analyzedCount = 1,
      estimatedTotal = 1,
      isPartial = false,
      summary = GmailSummary("A concise summary.", SummarySourceBasis.SNIPPETS),
    )
    validateSummaryCacheRecord(base)
    listOf("", "<think>reasoning</think>", "x".repeat(GmailSummaryPrompt.MAX_SUMMARY_CHARS + 1)).forEach { text ->
      kotlin.runCatching { validateSummaryCacheRecord(base.copy(summary = GmailSummary(text, base.summary.sourceBasis))) }
        .onSuccess { error("invalid summary was cacheable") }
    }
  }

  @Test fun fingerprintChangesWhenMessageLeavesEffectiveWindowAndStaysStableOtherwise() {
    val kept = sample("keep", "A", "1")
    val expired = sample("expire", "B", "2")
    val first = sourceFingerprint(window(listOf(kept, expired)), "pt-BR", "m")
    val sameItemsLater = sourceFingerprint(window(listOf(kept, expired), now = 999_999L), "pt-BR", "m")
    val afterExpiry = sourceFingerprint(window(listOf(kept)), "pt-BR", "m")
    assertEquals(first, sameItemsLater)
    assertNotEquals(first, afterExpiry)
  }

  private fun sample(id: String, subject: String, snippet: String) =
    GmailMessage(id, 1_700_000_000_000L, "Example <sender@example.test>", subject, snippet)

  private fun window(messages: List<GmailMessage>, now: Long = 1_800_000_000_000L) =
    GmailWindowResult(messages, now - GmailClient.SEVEN_DAYS_MILLIS, now, false, messages.size)

  private companion object {
    const val VALID_TEXT = "A project update needs attention.\n- Review the plan by Friday.\n- Confirm the meeting."
  }
}
