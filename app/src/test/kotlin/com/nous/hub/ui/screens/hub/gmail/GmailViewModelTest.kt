package com.nous.hub.ui.screens.hub.gmail

import androidx.lifecycle.viewModelScope
import com.nous.hub.data.ai.LocalInferenceReadiness
import com.nous.hub.data.gmail.GmailHttpTransport
import com.nous.hub.data.gmail.GmailMessage
import com.nous.hub.data.gmail.GmailSummaryCacheRecord
import com.nous.hub.data.gmail.GmailSummaryCacheStore
import com.nous.hub.data.gmail.GmailSummary
import com.nous.hub.data.gmail.SummarySourceBasis
import com.nous.hub.testing.MainDispatcherRule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GmailViewModelTest {
  @get:Rule val mainDispatcherRule = MainDispatcherRule()
  private val now = 1_800_000_000_000L

  @Test fun persistsThenRestoresSameAccountCacheAndSkipsInferenceWhenSourceUnchanged() = runTest {
    val transport = MutableTransport(now)
    val cache = MemoryCache()
    val model = FakeSummaryModel()
    val first = vm(transport, cache, model)
    first.authorized("token")
    advanceUntilIdle()
    assertEquals(GmailPhase.READY, first.uiState.value.phase)
    assertEquals(2, model.calls) // one bounded batch plus synthesis
    val summary = first.uiState.value.summary
    assertTrue(cache.record != null)

    val restarted = vm(transport, cache, model)
    restarted.authorized("token")
    advanceUntilIdle()
    assertEquals(summary, restarted.uiState.value.summary)
    assertTrue(restarted.uiState.value.isRestoredCache)
    assertEquals(2, model.calls)

    first.viewModelScope.cancel()
    restarted.viewModelScope.cancel()
  }

  @Test fun changedSourceAndExplicitForceRegenerateButUnchangedCheckDoesNot() = runTest {
    val transport = MutableTransport(now)
    val cache = MemoryCache()
    val model = FakeSummaryModel()
    val vm = vm(transport, cache, model)
    vm.authorized("token")
    advanceUntilIdle()
    val initialCalls = model.calls

    vm.authorized("token", force = false)
    advanceUntilIdle()
    assertEquals(initialCalls, model.calls)

    transport.rows = listOf(transport.rows.first().copy(snippet = "A changed preview"))
    vm.authorized("token", force = false)
    advanceUntilIdle()
    assertTrue(model.calls > initialCalls)
    val changedCalls = model.calls

    vm.authorized("token", force = true)
    advanceUntilIdle()
    assertTrue(model.calls > changedCalls)
    vm.viewModelScope.cancel()
  }

  @Test fun accountSwitchClearsVisibleAndStoredSummaryBeforeNewInference() = runTest {
    val transport = MutableTransport(now)
    val cache = MemoryCache()
    val model = FakeSummaryModel()
    val vm = vm(transport, cache, model)
    vm.authorized("token")
    advanceUntilIdle()
    assertTrue(vm.uiState.value.summary != null)
    val previousAccountHash = cache.record?.accountHash

    transport.account = "different@example.test"
    model.delayMillis = 500
    vm.authorized("token")
    runCurrent()
    assertNull(vm.uiState.value.summary)
    assertNull(cache.record)
    advanceUntilIdle()
    assertTrue(vm.uiState.value.summary != null)
    assertTrue(cache.record?.accountHash != previousAccountHash)
    vm.viewModelScope.cancel()
  }

  @Test fun simultaneousAuthorizationCallbacksDoNotStartDuplicateSummaries() = runTest {
    val transport = MutableTransport(now)
    val cache = MemoryCache()
    val model = FakeSummaryModel().apply { delayMillis = 500 }
    val vm = vm(transport, cache, model)
    vm.authorized("token")
    runCurrent()
    vm.authorized("token", force = true)
    assertTrue(vm.uiState.value.isWorking)
    advanceUntilIdle()
    assertEquals(2, model.calls)
    vm.viewModelScope.cancel()
  }

  @Test fun invalidModelOutputKeepsPreviousValidCacheAndShowsRecoverableFailure() = runTest {
    val transport = MutableTransport(now)
    val cache = MemoryCache()
    val model = FakeSummaryModel()
    val vm = vm(transport, cache, model)
    vm.authorized("token")
    advanceUntilIdle()
    val cached = cache.record
    transport.rows = listOf(transport.rows.first().copy(subject = "Changed"))
    model.output = "<think>untrusted internal block</think>"
    vm.authorized("token")
    advanceUntilIdle()
    assertEquals(GmailPhase.ERROR, vm.uiState.value.phase)
    assertTrue(vm.uiState.value.summary != null)
    assertTrue(vm.uiState.value.errorMessage?.contains("plain-text summary") == true)
    assertEquals(cached, cache.record)
    assertEquals(cached?.generatedAtMillis, vm.uiState.value.generatedAtMillis)
    assertEquals(cached?.analyzedCount, vm.uiState.value.analyzedCount)
    vm.viewModelScope.cancel()
  }

  @Test fun firstOutputFailureAfterFetchShowsConfirmedCountWithoutWritingFallback() = runTest {
    val transport = MutableTransport(now)
    val cache = MemoryCache()
    val model = FakeSummaryModel().apply { output = "" }
    val vm = vm(transport, cache, model)
    vm.authorized("token")
    advanceUntilIdle()
    assertEquals(GmailPhase.ERROR, vm.uiState.value.phase)
    assertNull(vm.uiState.value.summary)
    assertEquals(1, vm.uiState.value.checkedMessageCount)
    assertEquals(1, vm.uiState.value.checkedEstimatedTotal)
    assertEquals(false, vm.uiState.value.checkedIsPartial)
    assertNull(cache.record)
    vm.viewModelScope.cancel()
  }

  @Test fun secureCacheFailureHasDistinctSafeStateAndDoesNotClaimSummaryWasSaved() = runTest {
    val cache = MemoryCache().apply { failWrites = true }
    val vm = vm(MutableTransport(now), cache, FakeSummaryModel())
    vm.authorized("token")
    advanceUntilIdle()
    assertEquals(GmailPhase.ERROR, vm.uiState.value.phase)
    assertNull(vm.uiState.value.summary)
    assertNull(cache.record)
    assertTrue(vm.uiState.value.errorMessage?.contains("couldn't be saved securely") == true)
    vm.viewModelScope.cancel()
  }

  private fun vm(transport: MutableTransport, cache: MemoryCache, model: FakeSummaryModel) = GmailViewModel(
    inference = model,
    cache = cache,
    client = com.nous.hub.data.gmail.GmailClient(transport, maxMessages = 40, pageSize = 20),
    nowMillis = { now },
    localeTag = { "en-US" },
  )

  private class MemoryCache : GmailSummaryCacheStore {
    var record: GmailSummaryCacheRecord? = null
    var failWrites = false
    override suspend fun read(accountHash: String): GmailSummaryCacheRecord? = record?.takeIf { it.accountHash == accountHash }
      .also { if (record != null && record?.accountHash != accountHash) record = null }
    override suspend fun write(record: GmailSummaryCacheRecord) {
      if (failWrites) throw java.io.IOException("synthetic storage failure")
      this.record = record
    }
    override suspend fun clear() { record = null }
  }

  private class FakeSummaryModel : GmailSummaryModel {
    override val readiness = LocalInferenceReadiness("active-model", "Selected local model", isInstalled = true, isReady = true)
    override val modelId: String get() = readiness.modelId
    override val modelName: String get() = readiness.modelName
    var calls = 0
    var delayMillis = 0L
    var output = VALID_OUTPUT
    override suspend fun prepare(): Boolean = true
    override suspend fun generateIsolated(prompt: String): Result<String> {
      calls++
      if (delayMillis > 0) delay(delayMillis)
      return Result.success(output)
    }
  }

  private class MutableTransport(private val now: Long) : GmailHttpTransport {
    var account = "person@example.test"
    var rows = listOf(GmailMessage("id1", now - 5_000, "Sender <sender@example.test>", "Review the plan", "Review the plan by Friday"))
    override suspend fun get(url: String, accessToken: String): String {
      if (accessToken != "token") throw CancellationException("synthetic auth")
      if (url.contains("/profile")) return """{"emailAddress":"$account"}"""
      if (url.contains("/messages?")) {
        val list = rows.joinToString(",") { "{\"id\":\"${it.id}\"}" }
        return """{"messages":[$list],"resultSizeEstimate":${rows.size}}"""
      }
      val id = url.substringAfter("/messages/").substringBefore('?')
      val row = rows.first { it.id == id }
      val snippet = row.snippet.replace("\\", "\\\\").replace("\"", "\\\"")
      val subject = row.subject.replace("\\", "\\\\").replace("\"", "\\\"")
      return """{"internalDate":"${row.internalDateMillis}","snippet":"$snippet","payload":{"headers":[{"name":"From","value":"${row.sender}"},{"name":"Subject","value":"$subject"}]}}"""
    }
  }

  private companion object {
    const val VALID_OUTPUT = "Your week has two clear priorities.\n- Project review is due Friday.\n- Confirm the next meeting."
  }
}
