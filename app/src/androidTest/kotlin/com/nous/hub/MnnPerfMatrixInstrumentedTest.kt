package com.nous.hub

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nous.hub.data.NousGraph
import com.nous.hub.data.ai.InferenceBackend
import com.nous.hub.data.ai.LocalInferenceRepository
import com.nous.hub.data.ai.ObservedBackend
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit null so an "unavailable" measurement is written as JSON null, not a missing key. */
private fun JSONObject.putValue(key: String, value: Any?): JSONObject = put(key, value ?: JSONObject.NULL)

/**
 * Cold/warm prefill-decode matrix over four fixed synthetic prompt shapes.
 * Protocol this harness follows (a measurement artifact is only meaningful when all of these
 * are recorded next to the numbers):
 *  - cold and warm samples are labelled per sample, never inferred by the reader. Cold means the
 *    first use of that (backend, size) shape in this process, so run this class in a fresh
 *    process: `-e class com.nous.hub.MnnPerfMatrixInstrumentedTest`.
 *  - `mnn_cachefile.bin` existence, size and SHA-256 are captured before the run, per sample and
 *    at the end, so a cache/no-cache mix can never hide inside one table.
 *  - within a repetition each shape runs forward then reverse (ABBA), so even `repeats=1`
 *    produces a cold/warm pair per shape; backend order reverses on odd repetitions.
 *  - battery temperature is read before and after the round; a round that starts above
 *    [DEFAULT_START_TEMP_C] or heats by more than [DEFAULT_DELTA_TEMP_C] is flagged for discard
 *    and excluded from the medians/min/max aggregates.
 *  - the cache condition is declared by the host (`-e cacheCondition present|absent`), verified
 *    at the start of the round, and `mnn_cachefile.bin` state is captured before, per sample and
 *    after. The harness never deletes it.
 *  - GPU rows count inverse-backend ("CPU fallback") entries from the operation profile.
 *  - latency from an `MNN_GPU_TIME_PROFILE` runtime is flagged invalid instead of being reported
 *    as if it were clean, because that build perturbs OpenCL execution.
 *
 * Prompts are synthetic and neutral: no names, accounts, addresses or real message content. Only
 * character and token counts are logged, never prompt text.
 */
@RunWith(AndroidJUnit4::class)
class MnnPerfMatrixInstrumentedTest {
  private lateinit var context: Context
  private lateinit var repository: LocalInferenceRepository

  @Before
  fun installGraph() {
    context = ApplicationProvider.getApplicationContext()
    NousGraph.install(context)
    repository = NousGraph.localInferenceRepository
  }

  @Test
  fun measuresColdAndWarmPrefillDecodeMatrix() {
    val arguments = InstrumentationRegistry.getArguments()
    val repeats = (arguments.getString(ARG_REPEATS)?.toIntOrNull() ?: DEFAULT_REPEATS).coerceIn(1, MAX_REPEATS)
    val requestedBackends = parseBackends(arguments.getString(ARG_BACKENDS) ?: DEFAULT_BACKENDS)
    val declaredCacheCondition = arguments.getString(ARG_CACHE_CONDITION) ?: CACHE_UNSPECIFIED
    require(declaredCacheCondition in setOf(CACHE_PRESENT, CACHE_ABSENT, CACHE_UNSPECIFIED)) {
      "Unknown cacheCondition '$declaredCacheCondition'. Use $CACHE_PRESENT, $CACHE_ABSENT or $CACHE_UNSPECIFIED."
    }
    val startTemperatureLimitC = arguments.getString(ARG_START_TEMP_C)?.toDoubleOrNull() ?: DEFAULT_START_TEMP_C
    val deltaTemperatureLimitC = arguments.getString(ARG_DELTA_TEMP_C)?.toDoubleOrNull() ?: DEFAULT_DELTA_TEMP_C

    val capabilities = repository.backendCapabilities.value
    requestedBackends.forEach { backend ->
      val capability = capabilities.firstOrNull { it.backend == backend }
      assertTrue(
        "Requested backend ${backend.name} is not supported by this build: ${capability?.reason ?: "no capability"}. " +
          "Build with -PmnnOpenClPackaged=true for GPU rows.",
        capability?.supported == true,
      )
    }

    val condition = if (declaredCacheCondition == CACHE_UNSPECIFIED) {
      if (repeats == 1 && requestedBackends.size == 1) "smoke" else "matrix"
    } else {
      "cache-$declaredCacheCondition"
    }
    val batteryAtStart = batteryTemperatureC()
    val runStartedAt = SystemClock.elapsedRealtime()
    val cacheAtStart = snapshotCacheFiles()
    // The cache condition is set up by the host (force-stop + remove only mnn_cachefile.bin).
    // This harness never deletes it; it verifies the state it was asked to measure and fails
    // fast instead of silently labelling a mislabelled round.
    if (declaredCacheCondition != CACHE_UNSPECIFIED) {
      val observedCache = cacheAtStart.filter { it.exists }
        .joinToString(", ") { it.describe() }
        .ifEmpty { "absent (no $MNN_CACHE_FILE_NAME under cacheDir)" }
      assertTrue(
        "Declared cacheCondition=$declaredCacheCondition but the observed state is $observedCache. " +
          "Set the condition on the host before running (force-stop, then delete only $MNN_CACHE_FILE_NAME).",
        cacheMatches(declaredCacheCondition, cacheAtStart),
      )
    }
    val samples = mutableListOf<Sample>()
    val engineLoads = mutableListOf<JSONObject>()

    // Repetition-major so backend and size order can alternate (ABBA) per repetition.
    for (repeat in 0 until repeats) {
      val backendOrder = if (repeat % 2 == 0) requestedBackends else requestedBackends.reversed()
      for (backend in backendOrder) {
        // The engine is (re)loaded only when the backend actually changes; its cost is measured
        // separately so it never lands inside a sample's prefill/decode numbers.
        engineLoads += JSONObject()
          .putValue("backend", backend.name.lowercase())
          .putValue("repeat", repeat)
          .putValue("loadWallMs", selectAndPrepare(backend))
        // Each repetition measures every shape twice: forward, then the reverse order. That
        // makes one repetition enough for a cold+warm pair per (backend, size) — the first use
        // of a shape in the process is cold, the second is warm — and the two passes are the
        // A/B halves of the ABBA pattern (repetition 0 runs F,R; repetition 1 runs R,F).
        val forward = if (repeat % 2 == 0) PROMPTS else PROMPTS.reversed()
        var orderIndex = 0
        for (pass in listOf(forward, forward.reversed())) {
          for (prompt in pass) {
            val mode = if (samples.any { it.backend == backend && it.size.id == prompt.id }) MODE_WARM else MODE_COLD
            samples += measure(backend, prompt, mode, repeat, orderIndex++)
          }
        }
      }
    }

    val runWallMs = SystemClock.elapsedRealtime() - runStartedAt
    val batteryAtEnd = batteryTemperatureC()
    val cacheAtEnd = snapshotCacheFiles()
    val battery = batteryVerdict(batteryAtStart, batteryAtEnd, startTemperatureLimitC, deltaTemperatureLimitC)
    val artifact = buildArtifact(
      condition = condition,
      declaredCacheCondition = declaredCacheCondition,
      repeats = repeats,
      backends = requestedBackends,
      batteryVerdict = battery,
      samples = samples,
      engineLoads = engineLoads,
      cacheAtStart = cacheAtStart,
      cacheAtEnd = cacheAtEnd,
      runWallMs = runWallMs,
    )

    val artifactDirectory = File(context.cacheDir, ARTIFACT_DIRECTORY).apply { mkdirs() }
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    val artifactFile = File(artifactDirectory, "$condition-$stamp.json")
    artifactFile.writeText(artifact.toString(2), Charsets.UTF_8)

    Log.i(
      LOG_TAG,
      "completed=true condition=$condition cacheCondition=$declaredCacheCondition repeats=$repeats " +
        "backends=${requestedBackends.joinToString(",") { it.name.lowercase() }} samples=${samples.size} " +
        "runtimeGpuProfile=${BuildConfig.MNN_GPU_PROFILE_RUNTIME} " +
        "runWallMs=$runWallMs batteryStartC=${batteryAtStart ?: "na"} batteryEndC=${batteryAtEnd ?: "na"} " +
        "discardRecommended=${battery.discard} privateTextLogged=false " +
        "artifact=${artifactFile.absolutePath} artifactBytes=${artifactFile.length()}",
    )

    assertTrue("Perf matrix artifact is empty.", artifactFile.length() > 0L)
    assertEquals(
      "Every (backend, size) pair must have exactly $repeats cold+warm sample pairs.",
      repeats * requestedBackends.size * PROMPTS.size * 2,
      samples.size,
    )
    assertTrue(
      "Every backend must have one cold sample per size.",
      samples.count { it.mode == MODE_COLD } == requestedBackends.size * PROMPTS.size,
    )
    samples.forEach { sample ->
      assertEquals(
        "TTFT must never surface as a fake zero for ${sample.size.id}/${sample.mode}.",
        true,
        sample.ttftMs == null || sample.ttftMs > 0L,
      )
      // The GPU validity rule: 100% OpenCL dispatches and zero inverse-backend entries.
      if (sample.backend == InferenceBackend.GPU) {
        assertEquals(
          "Profile for ${sample.size.id}/${sample.mode} reports inverse-backend CPU entries: " +
            "GPU numbers from this run are not valid.",
          0,
          sample.profileFallbackEntries,
        )
        assertTrue(
          "Profile for ${sample.size.id}/${sample.mode} is empty; GPU placement cannot be proven.",
          sample.profileEntryCount > 0,
        )
        assertEquals(
          "Profile for ${sample.size.id}/${sample.mode} is not 100% OpenCL: ${sample.profileActualBackends}.",
          listOf(OPENCL_FORWARD_TYPE),
          sample.profileActualBackends,
        )
        assertEquals(
          "observedBackend for ${sample.size.id}/${sample.mode} must be GPU when the profile proves OpenCL.",
          ObservedBackend.GPU,
          sample.observedBackend,
        )
      }
    }
    val timedGpuBuild = samples.any { it.gpuKernelTimerActive }
    if (BuildConfig.MNN_GPU_PROFILE_RUNTIME) {
      Log.w(
        LOG_TAG,
        "latencyValidity=INVALID this APK packages the MNN_GPU_TIME_PROFILE attribution " +
          "runtime (BuildConfig.MNN_GPU_PROFILE_RUNTIME=true), so its latencies must not be " +
          "used for the matrix.",
      )
    } else if (timedGpuBuild) {
      Log.w(
        LOG_TAG,
        "latencyValidity=INVALID the build claims a non-profiled runtime but samples still " +
          "report per-operation GPU kernel timers; the runtime identity is not trustworthy.",
      )
    }
    val reproduction = artifact.optJSONObject("reproduction")
    if (reproduction != null && !reproduction.optBoolean("withinBounds", true)) {
      // Not a test failure: outside the warm-up-OFF reference bounds is the finding to report,
      // and the protocol forbids scaling up on a disagreement.
      Log.w(LOG_TAG, "reproduction=OUTSIDE_REFERENCE detail=${reproduction.optString("summary")}")
    } else if (reproduction != null) {
      Log.i(LOG_TAG, "reproduction=within_bounds detail=${reproduction.optString("summary")}")
    }
  }

  private fun cacheMatches(declared: String, snapshot: List<CacheFileState>): Boolean {
    val present = snapshot.any { it.exists && it.sizeBytes > 0L }
    return when (declared) {
      CACHE_PRESENT -> present
      CACHE_ABSENT -> !present
      else -> true
    }
  }

  private data class BatteryVerdict(
    val startC: Double?,
    val endC: Double?,
    val deltaC: Double?,
    val startLimitC: Double,
    val deltaLimitC: Double,
    val discard: Boolean,
    val reasons: List<String>,
  ) {
    fun toJson(): JSONObject = JSONObject()
      .putValue("startC", startC)
      .putValue("endC", endC)
      .putValue("deltaC", deltaC)
      .putValue("startLimitC", startLimitC)
      .putValue("deltaLimitC", deltaLimitC)
      .putValue("discardRecommended", discard)
      .putValue("reasons", JSONArray(reasons))
      .putValue("excludedFromAggregates", true)
  }

  /** A round that starts hot or heats up cannot be compared with a cool round; discard it. */
  private fun batteryVerdict(
    startC: Double?,
    endC: Double?,
    startLimitC: Double,
    deltaLimitC: Double,
  ): BatteryVerdict {
    val reasons = mutableListOf<String>()
    if (startC == null || endC == null) {
      reasons += "battery temperature unavailable"
    } else {
      if (startC > startLimitC) reasons += "start=${startC}C above limit ${startLimitC}C"
      if (endC - startC > deltaLimitC) reasons += "delta=${endC - startC}C above limit ${deltaLimitC}C"
    }
    val delta = if (startC != null && endC != null) endC - startC else null
    return BatteryVerdict(startC, endC, delta, startLimitC, deltaLimitC, reasons.isNotEmpty(), reasons)
  }

  private fun parseBackends(raw: String): List<InferenceBackend> {
    val parsed = raw.split(',')
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .map { name ->
        requireNotNull(InferenceBackend.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }) {
          "Unknown backend '$name'. Use one of ${InferenceBackend.entries.joinToString(",") { it.name.lowercase() }}."
        }
      }
    require(parsed.isNotEmpty()) { "At least one backend is required." }
    return parsed.distinct()
  }

  private fun selectAndPrepare(backend: InferenceBackend): Long = runBlocking {
    val start = SystemClock.elapsedRealtime()
    val selected = repository.selectBackend(backend)
    assertTrue("Backend selection failed for ${backend.name}: ${selected.exceptionOrNull()}", selected.isSuccess)
    assertTrue("The local model did not become ready for ${backend.name}.", repository.prepare())
    SystemClock.elapsedRealtime() - start
  }

  private fun measure(
    backend: InferenceBackend,
    prompt: PromptSize,
    mode: String,
    repeat: Int,
    orderIndex: Int,
  ): Sample {
    val batteryBefore = batteryTemperatureC()
    val cacheBefore = snapshotCacheFiles()
    val start = SystemClock.elapsedRealtime()
    val result = runBlocking {
      repository.generateBenchmarkResult(
        prompt = prompt.text,
        backend = backend,
        // The profile is required to prove placement; it is host-dispatch aggregation, not the
        // MNN_GPU_TIME_PROFILE kernel timer, and that distinction is recorded in the artifact.
        collectExecutionProfile = true,
        maxNewTokens = MAX_NEW_TOKENS,
      )
    }
    val harnessWallMs = SystemClock.elapsedRealtime() - start
    val failure = result.exceptionOrNull()
    assertTrue(
      "Generation failed for ${backend.name}/${prompt.id}/$mode: ${failure?.javaClass?.simpleName}: ${failure?.message}",
      result.isSuccess,
    )
    val inference = result.getOrThrow()
    val stats = requireNotNull(inference.stats) { "${backend.name}/${prompt.id}/$mode returned no stats." }
    val profile = profileFacts(stats.executionProfileJson)
    val batteryAfter = batteryTemperatureC()
    val promptTokens = stats.promptTokens

    assertTrue("${prompt.id} answer was empty.", inference.text.isNotBlank())
    assertTrue(
      "${prompt.id} answer is degenerate (only repeated '=').",
      inference.text.count { it == '=' } < inference.text.length,
    )
    requireNotNull(promptTokens) { "${backend.name}/${prompt.id}/$mode did not report a prompt token count." }
    assertTrue(
      "${prompt.id} prompt ($promptTokens tokens) plus $MAX_NEW_TOKENS new tokens exceeds maxAllTokens.",
      promptTokens + MAX_NEW_TOKENS <= MAX_ALL_TOKENS,
    )

    return Sample(
      backend = backend,
      size = prompt,
      mode = mode,
      repeat = repeat,
      order = orderIndex,
      promptChars = prompt.text.length,
      promptTokens = promptTokens,
      generatedTokens = stats.generatedTokens,
      prefillMs = stats.prefillMs,
      decodeMs = stats.decodeMs,
      ttftMs = stats.timeToFirstTokenMs,
      tokensPerSecond = stats.tokensPerSecond,
      totalMs = stats.totalMs,
      harnessWallMs = harnessWallMs,
      stopReason = stats.stopReason,
      observedBackend = stats.observedBackend,
      profileEntryCount = profile.entryCount,
      profileFallbackEntries = profile.fallbackEntries,
      profileActualBackends = profile.actualBackends,
      gpuKernelTimerActive = stats.lastGpuOperationMs != null,
      batteryBeforeC = batteryBefore,
      batteryAfterC = batteryAfter,
      outputChars = inference.text.length,
      cacheBefore = cacheBefore,
      // The cache can be created by the load/first turn, so the after-state is the interesting one.
      cacheAfter = snapshotCacheFiles(),
      engineModelId = stats.modelId,
    )
  }

  /** Aggregates only the profile fields this harness is allowed to claim. */
  private fun profileFacts(json: String?): ProfileFacts {
    if (json.isNullOrBlank()) return ProfileFacts(0, 0, emptyList())
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return ProfileFacts(0, 0, emptyList())
    val entries = root.optJSONArray("entries") ?: return ProfileFacts(0, 0, emptyList())
    var fallback = 0
    val actualBackends = sortedSetOf<Int>()
    for (index in 0 until entries.length()) {
      val entry = entries.optJSONObject(index) ?: continue
      if (entry.optBoolean("fallback", false)) fallback++
      actualBackends += entry.optInt("actual_backend", UNKNOWN_FORWARD_TYPE)
    }
    return ProfileFacts(entries.length(), fallback, actualBackends.toList())
  }

  private fun buildArtifact(
    condition: String,
    declaredCacheCondition: String,
    repeats: Int,
    backends: List<InferenceBackend>,
    batteryVerdict: BatteryVerdict,
    samples: List<Sample>,
    engineLoads: List<JSONObject>,
    cacheAtStart: List<CacheFileState>,
    cacheAtEnd: List<CacheFileState>,
    runWallMs: Long,
  ): JSONObject {
    val rows = JSONArray()
    samples.forEach { rows.put(it.toJson(batteryVerdict.discard)) }

    val aggregates = JSONArray()
    for (backend in backends) {
      for (prompt in PROMPTS) {
        for (mode in listOf(MODE_COLD, MODE_WARM)) {
          val group = samples.filter { it.backend == backend && it.size.id == prompt.id && it.mode == mode }
          val admissible = if (batteryVerdict.discard) emptyList() else group
          aggregates.put(
            JSONObject()
              .putValue("backend", backend.name.lowercase())
              .putValue("size", prompt.id)
              .putValue("mode", mode)
              .putValue("samples", group.size)
              .putValue("samplesExcludedDiscardedRound", group.size - admissible.size)
              .putValue("prefillMs", summarize(admissible.mapNotNull { it.prefillMs?.toDouble() }))
              .putValue("decodeMs", summarize(admissible.mapNotNull { it.decodeMs?.toDouble() }))
              .putValue("ttftMs", summarize(admissible.mapNotNull { it.ttftMs?.toDouble() }))
              .putValue("tokensPerSecond", summarize(admissible.mapNotNull { it.tokensPerSecond }))
              .putValue("harnessWallMs", summarize(admissible.map { it.harnessWallMs.toDouble() })),
          )
        }
      }
    }

    val gpuKernelTimerDetected = samples.any { it.gpuKernelTimerActive }
    // Two independent facts decide validity: which libMNN.so this APK carries (stated by the
    // build, BuildConfig.MNN_GPU_PROFILE_RUNTIME) and what the runtime actually reported per
    // sample. "clean" requires both — a non-profiled build that still emits timers is a
    // contradiction and must not be called clean.
    val runtimeIsProfiled = BuildConfig.MNN_GPU_PROFILE_RUNTIME
    val latencyValidity = when {
      runtimeIsProfiled -> "INVALID_MNN_GPU_TIME_PROFILE_RUNTIME"
      gpuKernelTimerDetected -> "INVALID_RUNTIME_REPORTED_GPU_TIMER"
      else -> "clean"
    }
    val cacheCreatedDuringRun = cacheAtStart.none { it.exists && it.sizeBytes > 0L } &&
      cacheAtEnd.any { it.exists && it.sizeBytes > 0L }

    return JSONObject()
      .putValue("schema", ARTIFACT_SCHEMA)
      .putValue("condition", condition)
      .putValue("declaredCacheCondition", declaredCacheCondition)
      .putValue("cacheConditionVerifiedAtStart", cacheMatches(declaredCacheCondition, cacheAtStart))
      .putValue("cacheCreatedDuringRun", cacheCreatedDuringRun)
      .putValue("repeats", repeats)
      .putValue("backends", JSONArray(backends.map { it.name.lowercase() }))
      .putValue("maxNewTokens", MAX_NEW_TOKENS)
      .putValue("maxAllTokens", MAX_ALL_TOKENS)
      .putValue("promptShapes", JSONArray(PROMPTS.map { JSONObject().putValue("id", it.id).putValue("chars", it.text.length) }))
      .putValue("device", deviceJson())
      .putValue("runWallMs", runWallMs)
      .putValue("engineLoads", JSONArray(engineLoads))
      .putValue("coldDefinition", "first use of that (backend,size) shape in this process")
      .putValue("orderPattern", "repetition-major; inside a repetition each shape runs forward then reverse (ABBA), backend order reverses on odd repetitions")
      .putValue("profileCollected", true)
      .putValue("profileTimingSemantics", "host dispatch wall time, not GPU kernel time")
      .putValue("runtimeGpuProfile", BuildConfig.MNN_GPU_PROFILE_RUNTIME)
      .putValue("latencyValidity", latencyValidity)
      .putValue("battery", batteryVerdict.toJson())
      .putValue("predictions", predictionsJson())
      .putValue("reproduction", reproductionJson(samples))
      .putValue("cacheAtStart", JSONArray(cacheAtStart.map { it.toJson() }))
      .putValue("cacheAtEnd", JSONArray(cacheAtEnd.map { it.toJson() }))
      .putValue("samples", rows)
      .putValue("aggregates", aggregates)
  }

  /**
   * Stated before the run, not after: these are the values the C1/C2 experiment tries to
   * falsify. Reference bounds are for a **warm-up OFF** build (this cycle's baseline), from
   * `run1.json` / `run2.json`. `after-freshns.json` was measured with the 328-token warm-up ON
   * and is deliberately not used here.
   */
  private fun predictionsJson(): JSONObject = JSONObject()
    .putValue("source", "scratch/backend-attribution/run1.json + run2.json (warm-up OFF build)")
    .putValue("warmUp", "disabled")
    .putValue("calibrationShape", CALIBRATION_ID)
    .putValue(
      "cachePresent",
      "gpu/$CALIBRATION_ID cold prefill close to the warm value (~19 s) if the tuning cache is the cause",
    )
    .putValue(
      "cacheAbsent",
      "gpu/$CALIBRATION_ID cold prefill ~41-45 s (no tuning cache to reuse)",
    )

  /**
   * Compares this run's calibration pair with the warm-up-OFF reference bounds.
   *
   * A miss is reported, never hidden. A miss on a `cacheCondition=absent` round is a possible
   * finding rather than a harness fault, so it is surfaced without failing the test; the
   * decision to scale up belongs to the reviewer.
   */
  private fun reproductionJson(samples: List<Sample>): JSONObject {
    val observed = mutableListOf<JSONObject>()
    val misses = mutableListOf<String>()

    fun check(backend: InferenceBackend, sizeId: String, coldRange: LongRange, warmRange: LongRange?) {
      val cold = samples.firstOrNull { it.backend == backend && it.size.id == sizeId && it.mode == MODE_COLD }?.prefillMs
      val warm = samples.firstOrNull { it.backend == backend && it.size.id == sizeId && it.mode == MODE_WARM }?.prefillMs
      if (cold == null) return
      val row = JSONObject()
        .putValue("backend", backend.name.lowercase())
        .putValue("size", sizeId)
        .putValue("coldMs", cold)
        .putValue("coldRange", "${coldRange.first}..${coldRange.last}")
        .putValue("coldWithinBounds", cold in coldRange)
      if (cold !in coldRange) misses += "$backend/$sizeId cold ${cold}ms outside ${coldRange.first}..${coldRange.last}"
      if (warmRange != null) {
        row.putValue("warmMs", warm)
        row.putValue("warmRange", "${warmRange.first}..${warmRange.last}")
        if (warm != null) {
          row.putValue("warmWithinBounds", warm in warmRange)
          if (warm !in warmRange) misses += "$backend/$sizeId warm ${warm}ms outside ${warmRange.first}..${warmRange.last}"
        }
      }
      observed += row
    }

    check(InferenceBackend.GPU, CALIBRATION_ID, 41_000L..45_000L, 18_000L..20_000L)
    check(InferenceBackend.GPU, "short_30t", 1_300L..1_700L, 280L..360L)
    check(InferenceBackend.CPU, CALIBRATION_ID, 28_600L..32_000L, null)

    if (observed.isEmpty()) {
      return JSONObject().putValue("available", false).putValue("summary", "no calibration pair for this backend set")
    }
    return JSONObject()
      .putValue("available", true)
      .putValue("referenceSource", "run1.json/run2.json, warm-up OFF")
      .putValue("observed", JSONArray(observed))
      .putValue("withinBounds", misses.isEmpty())
      .putValue("misses", JSONArray(misses))
      .putValue(
        "summary",
        if (misses.isEmpty()) "within warm-up-off reference bounds" else misses.joinToString("; "),
      )
  }

  private fun summarize(values: List<Double>): JSONObject {
    if (values.isEmpty()) {
      return JSONObject()
        .putValue("n", 0)
        .putValue("median", null)
        .putValue("min", null)
        .putValue("max", null)
    }
    val sorted = values.sorted()
    val median = if (sorted.size % 2 == 1) {
      sorted[sorted.size / 2]
    } else {
      (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
    }
    return JSONObject()
      .putValue("n", sorted.size)
      .putValue("median", median)
      .putValue("min", sorted.first())
      .putValue("max", sorted.last())
  }

  /** Finds every MNN tuning cache in this app's cache directory, wherever the engine put it. */
  private fun snapshotCacheFiles(): List<CacheFileState> {
    val found = mutableListOf<CacheFileState>()
    val root = context.cacheDir
    root.walkTopDown()
      .filter { it.isFile && it.name == MNN_CACHE_FILE_NAME }
      .sortedBy { it.absolutePath }
      .forEach { found += CacheFileState.from(context, it) }
    return found
  }

  private fun batteryTemperatureC(): Double? {
    val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, INVALID_BATTERY_TEMPERATURE)
      ?: INVALID_BATTERY_TEMPERATURE
    return tenths.takeIf { it != INVALID_BATTERY_TEMPERATURE }?.div(10.0)
  }

  private fun deviceJson(): JSONObject = JSONObject()
    .putValue("manufacturer", Build.MANUFACTURER)
    .putValue("model", Build.MODEL)
    .putValue("device", Build.DEVICE)
    .putValue("sdkInt", Build.VERSION.SDK_INT)
    .putValue("release", Build.VERSION.RELEASE)

  private data class ProfileFacts(val entryCount: Int, val fallbackEntries: Int, val actualBackends: List<Int>)

  private data class PromptSize(val id: String, val text: String)

  private data class CacheFileState(
    val relativePath: String,
    val exists: Boolean,
    val sizeBytes: Long,
    val sha256: String,
    val lastModified: Long,
  ) {
    fun describe(): String = if (exists && sizeBytes > 0L) {
      "present($relativePath, $sizeBytes B, sha256=$sha256)"
    } else {
      "absent"
    }

    fun toJson(): JSONObject = JSONObject()
      .putValue("path", relativePath)
      .putValue("exists", exists)
      .putValue("sizeBytes", sizeBytes)
      .putValue("sha256", sha256)
      .putValue("lastModified", lastModified)

    companion object {
      fun from(context: Context, file: File): CacheFileState {
        val relative = runCatching { file.relativeTo(context.cacheDir).invariantSeparatorsPath }.getOrDefault(file.name)
        if (!file.isFile) return CacheFileState(relative, false, 0L, "", 0L)
        return CacheFileState(
          relativePath = relative,
          exists = true,
          sizeBytes = file.length(),
          sha256 = sha256(file),
          lastModified = file.lastModified(),
        )
      }

      private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
          }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
      }
    }
  }

  private data class Sample(
    val backend: InferenceBackend,
    val size: PromptSize,
    val mode: String,
    val repeat: Int,
    val order: Int,
    val promptChars: Int,
    val promptTokens: Int?,
    val generatedTokens: Int?,
    val prefillMs: Long?,
    val decodeMs: Long?,
    val ttftMs: Long?,
    val tokensPerSecond: Double?,
    val totalMs: Long,
    val harnessWallMs: Long,
    val stopReason: String?,
    val observedBackend: ObservedBackend,
    val profileEntryCount: Int,
    val profileFallbackEntries: Int,
    val profileActualBackends: List<Int>,
    val gpuKernelTimerActive: Boolean,
    val batteryBeforeC: Double?,
    val batteryAfterC: Double?,
    val outputChars: Int,
    val cacheBefore: List<CacheFileState>,
    val cacheAfter: List<CacheFileState>,
    val engineModelId: String,
  ) {
    fun toJson(roundDiscarded: Boolean): JSONObject = JSONObject()
      .putValue("backend", backend.name.lowercase())
      .putValue("size", size.id)
      .putValue("mode", mode)
      .putValue("repeat", repeat)
      .putValue("order", order)
      .putValue("engineModelId", engineModelId)
      .putValue("promptChars", promptChars)
      .putValue("promptTokens", promptTokens)
      .putValue("generatedTokens", generatedTokens)
      .putValue("prefillMs", prefillMs)
      .putValue("decodeMs", decodeMs)
      .putValue("ttftMs", ttftMs)
      .putValue("tokensPerSecond", tokensPerSecond)
      .putValue("totalMs", totalMs)
      .putValue("harnessWallMs", harnessWallMs)
      .putValue("outputChars", outputChars)
      .putValue("stopReason", stopReason)
      .putValue("requestedBackend", backend.name)
      .putValue("observedBackend", observedBackend.name)
      .putValue("profileEntryCount", profileEntryCount)
      .putValue("profileFallbackEntries", profileFallbackEntries)
      .putValue("profileActualBackends", JSONArray(profileActualBackends))
      .putValue("gpuKernelTimerActive", gpuKernelTimerActive)
      .putValue("batteryBeforeC", batteryBeforeC)
      .putValue("batteryAfterC", batteryAfterC)
      .putValue("roundDiscarded", roundDiscarded)
      .putValue("cacheBefore", JSONArray(cacheBefore.map { it.toJson() }))
      .putValue("cacheAfter", JSONArray(cacheAfter.map { it.toJson() }))
  }

  private companion object {
    const val LOG_TAG = "MNN_PERF_MATRIX"
    const val ARTIFACT_SCHEMA = "nous-mnn-perf-matrix-v1"
    const val ARTIFACT_DIRECTORY = "perf-matrix"
    const val MNN_CACHE_FILE_NAME = "mnn_cachefile.bin"
    const val MODE_COLD = "cold"
    const val MODE_WARM = "warm"
    const val MAX_NEW_TOKENS = 64
    const val MAX_ALL_TOKENS = 4096
    const val DEFAULT_REPEATS = 1
    const val MAX_REPEATS = 20
    const val DEFAULT_BACKENDS = "gpu"
    const val ARG_REPEATS = "repeats"
    const val ARG_BACKENDS = "backends"
    const val ARG_CACHE_CONDITION = "cacheCondition"
    const val ARG_START_TEMP_C = "startTempLimitC"
    const val ARG_DELTA_TEMP_C = "deltaTempLimitC"
    const val CACHE_PRESENT = "present"
    const val CACHE_ABSENT = "absent"
    const val CACHE_UNSPECIFIED = "unspecified"
    const val DEFAULT_START_TEMP_C = 38.0
    const val DEFAULT_DELTA_TEMP_C = 4.0
    const val INVALID_BATTERY_TEMPERATURE = Int.MIN_VALUE
    /** MNN_FORWARD_OPENCL from MNNForwardType.h. */
    const val OPENCL_FORWARD_TYPE = 3
    /** -1 when an entry carries no usable backend value. */
    const val UNKNOWN_FORWARD_TYPE = -1
    const val CALIBRATION_ID = "calib_mail32_exact"

    // Entirely fictional and neutral; generated for this harness, with no real account, sender
    // or email content. Deliberately the same text as the attribution test so the long shape is
    // comparable with earlier measurements.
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

    const val MAIL_HEADER =
      "Summarize these fictional email previews by topic, decisions, deadlines, and open questions. Do not invent details."
    const val MAIL_ECHO = "This fictional preview has no real sender or account and requests no external action."

    /** Builds a neutral preview list; only the requested slice is rendered. */
    fun mailPreviews(count: Int, label: String = "Preview", startIndex: Int = 0): String = buildString {
      for (offset in 0 until count) {
        val index = (startIndex + offset) % syntheticMessages.size
        append(label).append(' ').append(startIndex + offset + 1).append(": ")
        appendLine(syntheticMessages[index])
        appendLine(MAIL_ECHO)
      }
    }

    /**
     * Shapes are sized from the measured ~5.1 chars/token of this tokenizer (the authoritative
     * artifact recorded 8,593 chars = 1,676 tokens for the mail body):
     * ~34 / ~310 / ~2,500 tokens. Characters, not tokens, are fixed so the shapes are stable.
     *
     * [CALIBRATION] is byte-identical to the prompt in `MnnBackendAttributionInstrumentedTest`
     * so the numbers can be compared with `scratch/backend-attribution/after-freshns.json`
     * instead of being trusted on their own.
     */
    val PROMPTS = listOf(
      PromptSize(
        id = "short_30t",
        text = "Este texto é sintético e neutro. Ele descreve uma rotina curta de conferência, " +
          "não contém nomes, contas ou dados pessoais e não pede nenhuma ação externa.",
      ),
      PromptSize(
        id = "medium_300t",
        text = buildString {
          appendLine(MAIL_HEADER)
          append(mailPreviews(count = 6))
          append("Answer in one short paragraph and do not invent details.")
        },
      ),
      PromptSize(
        id = "long_2500t",
        text = buildString {
          appendLine(MAIL_HEADER)
          append(mailPreviews(count = syntheticMessages.size))
          append(mailPreviews(count = 16, label = "Continued preview"))
          append("Answer with a short topic summary and do not invent details.")
        },
      ),
      PromptSize(
        id = CALIBRATION_ID,
        text = buildString {
          appendLine(MAIL_HEADER)
          syntheticMessages.forEachIndexed { index, message ->
            append("Preview ${index + 1}: ")
            appendLine(message)
            appendLine(MAIL_ECHO)
          }
        },
      ),
    )
  }
}
