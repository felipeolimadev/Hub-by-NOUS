package com.nous.hub

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nous.hub.data.NousGraph
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.InferenceResult
import com.nous.hub.data.ai.LocalInferenceRepository
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** CPU/OpenCL attribution comparison with fixed synthetic prompts and no account data. */
@RunWith(AndroidJUnit4::class)
class MnnBackendAttributionInstrumentedTest {
  private lateinit var context: Context
  private lateinit var repository: LocalInferenceRepository

  @Before
  fun installGraph() {
    context = ApplicationProvider.getApplicationContext()
    NousGraph.install(context)
    repository = NousGraph.localInferenceRepository
  }

  @Test
  fun profilesCpuAndOpenClForShortAndSyntheticMailPrefills() {
    val capabilities = repository.backendCapabilities.value.associateBy { it.backend }
    assertTrue("CPU runtime is unavailable.", capabilities[InferenceBackend.CPU]?.supported == true)
    assertTrue("OpenCL runtime is unavailable.", capabilities[InferenceBackend.GPU]?.supported == true)

    val samples = JSONArray()
    val requests = listOf(
      PromptCase("short", SHORT_PROMPT),
      PromptCase("synthetic_mail_32", syntheticMailPrompt()),
    )

    // Baseline then profiled request for each exact prompt/backend pair. The result
    // records both native generation time and outer repository wall time.
    for (backend in listOf(InferenceBackend.CPU, InferenceBackend.GPU)) {
      for (request in requests) {
        val baseline = generate(request, backend, profile = false)
        val profiled = generate(request, backend, profile = true)
        val baselineStats = requireNotNull(baseline.result.stats)
        val profiledStats = requireNotNull(profiled.result.stats)
        assertSyntheticShape(baseline.result)
        assertSyntheticShape(profiled.result)

        val baselineProfiledDelta = if (baselineStats.generatedTokens == profiledStats.generatedTokens) {
          profiledStats.totalMs - baselineStats.totalMs
        } else {
          null
        }
        val profileJson = profiledStats.executionProfileJson
        assertNotNull("Profile JSON missing for ${backend.name}/${request.id}.", profileJson)
        val parsedProfile = JSONObject(requireNotNull(profileJson))
        assertEquals("host_dispatch_ns_not_kernel_time", parsedProfile.optString("timing_semantics"))
        val entries = parsedProfile.optJSONArray("entries")
        assertNotNull("Profile entries missing for ${backend.name}/${request.id}.", entries)
        assertTrue("Profile contains no execution entries for ${backend.name}/${request.id}.", requireNotNull(entries).length() > 0)

        samples.put(
          JSONObject()
            .put("backend", backend.name.lowercase())
            .put("promptCase", request.id)
            .put("promptChars", request.text.length)
            .put("baseline", sampleResultJson(baseline))
            .put("profiled", sampleResultJson(profiled).put("executionProfile", parsedProfile))
            .put("profileOverheadEstimateMsWhenTokenCountMatches", baselineProfiledDelta),
        )
      }
    }

    val report = JSONObject()
      .put("schema", "nous-mnn-backend-attribution-v1")
      .put("devicePromptData", "synthetic_only")
      .put("sampler", "model_config_defaults; identical settings, token sequence may vary")
      .put("maxNewTokens", BENCHMARK_MAX_NEW_TOKENS)
      .put("maxAllTokens", 4096)
      .put("profileTimingSemantics", "host dispatch wall time, not GPU kernel time")
      .put("samples", samples)

    val reportDirectory = File(context.cacheDir, "backend-attribution").apply { mkdirs() }
    val reportFile = File(reportDirectory, "cpu-opencl-attribution.json")
    reportFile.writeText(report.toString(2), Charsets.UTF_8)
    Log.i(
      "MNN_ATTRIBUTION_TEST",
      "completed=true samplePairs=${samples.length()} reportFile=${reportFile.absolutePath} " +
        "reportBytes=${reportFile.length()} privateTextLogged=false",
    )
    assertTrue("Attribution artifact is empty.", reportFile.length() > 0L)
  }

  private fun generate(
    request: PromptCase,
    backend: InferenceBackend,
    profile: Boolean,
  ): TimedResult {
    val start = SystemClock.elapsedRealtime()
    val result = kotlinx.coroutines.runBlocking {
      val attempt = repository.generateBenchmarkResult(
        request.text,
        backend,
        collectExecutionProfile = profile,
        maxNewTokens = BENCHMARK_MAX_NEW_TOKENS,
      )
      assertTrue("${backend.name}/${request.id} failed: ${attempt.exceptionOrNull()?.javaClass?.simpleName}", attempt.isSuccess)
      attempt.getOrThrow()
    }
    val promptTokens = result.stats?.promptTokens
    assertNotNull("${backend.name}/${request.id} did not report prompt token count.", promptTokens)
    assertTrue(
      "${backend.name}/${request.id} prompt plus bounded output exceeds 4096 tokens.",
      requireNotNull(promptTokens) + BENCHMARK_MAX_NEW_TOKENS <= 4096,
    )
    return TimedResult(result, SystemClock.elapsedRealtime() - start)
  }

  private fun assertSyntheticShape(result: InferenceResult) {
    assertFalse("Synthetic response was empty.", result.text.isBlank())
    assertTrue("Synthetic response was only repeated equals signs.", result.text.count { it == '=' } < result.text.length)
  }

  private fun sampleResultJson(timed: TimedResult): JSONObject {
    val stats = requireNotNull(timed.result.stats)
    return JSONObject()
      .put("outputChars", timed.result.text.length)
      .put("equalChars", timed.result.text.count { it == '=' })
      .put("uniqueCodePoints", timed.result.text.codePoints().distinct().count())
      .put("harnessWallMs", timed.harnessWallMs)
      .put("nativeTotalMs", stats.totalMs)
      .put("outerMinusNativeMs", (timed.harnessWallMs - stats.totalMs).coerceAtLeast(0L))
      .put("promptTokens", stats.promptTokens)
      .put("generatedTokens", stats.generatedTokens)
      .put("ttftMs", stats.timeToFirstTokenMs)
      .put("prefillMs", stats.prefillMs)
      .put("decodeMs", stats.decodeMs)
      .put("tokensPerSecond", stats.tokensPerSecond)
      .put("stopReason", stats.stopReason)
      .put("requestedBackend", stats.requestedBackend.name)
      .put("actualBackend", stats.actualBackend?.name)
      .put("placementVerified", stats.placementVerified)
      .put("gpuActivityObserved", stats.gpuActivityObserved)
      .put("lastGpuOperationMs", stats.lastGpuOperationMs)
      .put("threadCount", stats.threadCount)
      .put("precision", stats.precision)
  }

  private fun syntheticMailPrompt(): String = buildString {
    appendLine("Summarize these 32 fictional email previews by topic, decisions, deadlines, and open questions. Do not invent details.")
    syntheticMessages.forEachIndexed { index, message ->
      append("Preview ${index + 1}: ")
      appendLine(message)
      appendLine("This fictional preview has no real sender or account and requests no external action.")
    }
  }

  private data class PromptCase(val id: String, val text: String)
  private data class TimedResult(val result: InferenceResult, val harnessWallMs: Long)

  private companion object {
    const val SHORT_PROMPT = "Quem é você?"
    const val BENCHMARK_MAX_NEW_TOKENS = 64

    // Entirely fictional and generated for this test; no real account, sender, or email data.
    val syntheticMessages = listOf(
      "Sender A says the fictional design review moved to Tuesday morning, asks attendees to read draft two, and requests comments on the navigation labels before the meeting.",
      "Sender B confirms the sample inventory contains twelve demonstration units, notes two labels need correction, and asks the group to approve the revised count by Thursday.",
      "Sender C shares a made-up project schedule with a prototype checkpoint next week, a review two days later, and a final handoff after unresolved accessibility notes are closed.",
      "Sender D asks whether the placeholder budget should include shipping, reports that the estimate excludes taxes, and requests a decision before the synthetic purchase window closes Friday.",
      "Sender E summarizes a fictional support drill: three example requests were routed correctly, one category needs a clearer name, and the team should retest it tomorrow.",
      "Sender F offers two possible times for a pretend planning call, Wednesday at ten or Thursday at two, and asks the coordinator to choose one slot.",
      "Sender G notes the mock dashboard still shows last month's sample dates, proposes replacing them with neutral fixtures, and asks for confirmation before capturing screenshots.",
      "Sender H reports that a fictional document has four comments, two resolved suggestions, and one open question about the summary format; a short review is requested.",
      "Sender I says the example workshop needs a projector adapter and printed cards, confirms the room is reserved, and asks who will bring the remaining supplies.",
      "Sender J forwards a made-up release checklist with localization, offline behavior, and keyboard navigation still open, and requests owners for each item by Monday.",
      "Sender K confirms the synthetic survey has twenty responses, mentions that most favor shorter instructions, and asks whether to include the small sample caveat in the report.",
      "Sender L says the demo build starts correctly on the test handset but needs another pass for background resume; the proposed retest is scheduled for Friday afternoon.",
      "Sender M asks the group to select a neutral icon from three draft options, explains that color contrast is equal across them, and sets a Wednesday decision deadline.",
      "Sender N reports a fictional supplier changed the demonstration delivery date by one day, says no budget change is expected, and asks whether the calendar entry should be updated.",
      "Sender O shares a pretend meeting summary: the team accepted the compact layout, deferred the export control, and assigned a follow-up review of empty-state wording.",
      "Sender P asks for two volunteers to test a sample onboarding flow, specifying that each should record only completion time and navigation errors, not personal information.",
      "Sender Q says the mock spreadsheet formulas now match the documented totals, highlights one blank category that needs a label, and requests a second-person check.",
      "Sender R confirms the fictional training room is available in the afternoon, asks whether remote participants need a separate link, and requests the final headcount.",
      "Sender S notes a draft summary repeats the same recommendation twice, proposes merging those lines, and asks the editor to preserve the original action deadlines.",
      "Sender T reports the sample image set is ready, but two files use inconsistent dimensions; a normalized export is promised before the next design review.",
      "Sender U asks whether the pretend task board should group work by deadline or owner, notes that both views are available, and requests a choice before setup.",
      "Sender V says the fictional usability session found one confusing button label and a delayed confirmation message; the next test should focus on those two observations.",
      "Sender W confirms the test fixture contains no network-dependent steps, asks the reviewer to verify airplane-mode behavior, and suggests recording any unexpected retry indicators.",
      "Sender X says the example policy draft is ready for review, asks readers to check the retention paragraph, and sets a nonbinding comment deadline for next Tuesday.",
      "Sender Y notes the mock calendar has overlapping placeholder events on Thursday, proposes moving the review to Friday, and asks the organizer to verify availability.",
      "Sender Z reports a fictional build completed with two nonblocking warnings, says neither affects the demonstration, and asks whether the warning notes belong in the handoff.",
      "Sender AA requests approval for a pretend agenda with status, risks, and decisions, limits the meeting to twenty minutes, and asks attendees to send topics early.",
      "Sender AB says the synthetic accessibility checklist now includes focus order and text scaling, but still needs a screen-reader pass before the sample review.",
      "Sender AC confirms that the demonstration notes were moved into the shared draft, points out one missing owner for the export task, and asks for assignment.",
      "Sender AD says the fictional maintenance window can happen either Saturday morning or Sunday afternoon, expects no data changes, and requests the preferred low-traffic option.",
      "Sender AE asks the editor to shorten three explanatory paragraphs, preserve all dates and owners, and return a revised draft before the placeholder review next week.",
      "Sender AF closes the thread by listing two accepted decisions, one postponed choice about notifications, and a follow-up date to revisit that choice after testing.",
    )
  }
}
