package com.nous.hub.data.weather

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicLong

/**
 * Weather data port. Owns fetch, cache and preference access; the ViewModel owns
 * state transitions only.
 *
 * [refresh] never throws for expected conditions — it returns a typed
 * [WeatherFetchResult] so the ViewModel can decide between `Fresh`, `Stale` and
 * `Error` without a try/catch of its own. Cancellation still propagates.
 */
interface WeatherRepository {
  val preferences: WeatherPreferences

  /** Last known good snapshot (persisted; null when absent, corrupt or expired). */
  fun cachedSnapshot(): WeatherSnapshot?

  /**
   * Retention (fix contract §6): delete the persisted snapshot.
   *
   * Suspending because the underlying `remove()` is a blocking commit: callers on
   * the main thread (collapse, revocation) must not write to disk inline.
   * Serialized with an in-flight save and not cancellable once started, so a purge
   * is never lost to a ViewModel cancellation and never overtaken by a save.
   * Idempotent — deleting an absent snapshot is not an error.
   */
  suspend fun discardSnapshot()

  /** Whether the platform has location services on right now (no permission required). */
  fun isLocationEnabled(): Boolean

  /**
   * @param forceNewLocation `true` = acquire a new device fix; `false` = reuse the
   *   session fix when one exists (a forecast retry must not spin location again).
   */
  suspend fun refresh(forceNewLocation: Boolean): WeatherFetchResult
}

/**
 * Default pipeline: one coarse foreground fix (with the 6s last-known fallback)
 * → Open-Meteo, plus — **only when that fix is a current active-request fix** —
 * BigDataCloud for the place label → snapshot.
 *
 * Privacy invariants enforced here:
 *  - coordinates live in a session field only — never persisted, never logged;
 *  - the persisted [WeatherSnapshot] carries the sanitised `placeLabel` and no
 *    coordinate, no raw response and no `lookupSource`;
 *  - a lookup is issued only from a fix obtained by an active request in this
 *    refresh **and** current by its own platform timestamp; a last-known,
 *    platform-cached, replayed or provenance-less fix never names a place, and a
 *    cached snapshot never triggers a lookup (`weather-place-label-rev5.md` §4.1,
 *    §4.4);
 *  - the fix is reserved as "looked up" **when the request is emitted**, so a
 *    failed forecast and the retry that follows it cannot replay the coordinates
 *    (SEC-001 F-1), and a purge drops the session fix with the snapshot (F-6);
 *  - the label is bound to the snapshot it was resolved for: no "last good name",
 *    no cross-snapshot pairing.
 */
class DefaultWeatherRepository(
  private val service: WeatherService,
  private val locationSource: LocationSource,
  override val preferences: WeatherPreferences,
  /** The single reverse geocoder. It is called only through the gate above. */
  private val placeLookup: PlaceLookup,
  private val now: () -> Long = System::currentTimeMillis,
  /**
   * Monotonic clock used for the fix-currency check. `Location.elapsedRealtimeNanos`
   * is "time since boot including sleep", so it must be compared with the same
   * clock, not with `System.nanoTime()` or wall time.
   */
  private val elapsedRealtimeNanos: () -> Long = { android.os.SystemClock.elapsedRealtimeNanos() },
  /**
   * Snapshot writes are synchronous (`commit()`) and therefore never run on the
   * caller's thread: `refresh()` is driven from `viewModelScope` (Main). The
   * dispatcher is a constructor seam so tests can observe the hop and keep
   * virtual time deterministic. Commit semantics (a boolean result) are preserved.
   */
  private val snapshotIoDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WeatherRepository {

  /** Session-only fix. Cleared by process death and by every purge. */
  private var lastFix: GeoFix? = null

  /**
   * The fix a lookup has **already been emitted for**. Set when the request is
   * issued, not when its answer arrives (SEC-001 F-1): if the forecast fails and
   * the user retries with the same session fix, `shouldLookup` must refuse to emit
   * a second request, whether or not the first one ever answered.
   */
  private var reservedFix: GeoFix? = null

  /**
   * The label that request produced, or null when it produced none. Held in memory
   * only and keyed to [reservedFix]: it is never persisted separately from the
   * snapshot it ends up in (`weather-place-label-rev5.md` §4.1 rule 5, §6).
   */
  private var resolvedLabel: String? = null

  /** Serializes snapshot writes, repair mutations and purges (§6, §7). */
  private val snapshotLock = Mutex()

  /** Bumped by every purge so an older, already-started write cannot resurrect. */
  private val purgeEpoch = AtomicLong(0L)

  /**
   * Scope for read-repair mutations. Deliberately not the caller's scope: a
   * cold-start read on the frame thread must hand its `commit()` to IO without
   * depending on a ViewModel that may already be gone.
   */
  private val repairScope = CoroutineScope(SupervisorJob() + snapshotIoDispatcher)

  /**
   * Retention, evaluated on every read so it also covers a cold start: a snapshot
   * older than 24h is treated as absent, and a corrupt or legacy blob is reported
   * for repair (fix contract §6, §7).
   *
   * The **read** stays synchronous because it is the documented cold-start order
   * (permission check → cache read → state, docs §3) and touching one small file.
   * The **mutations** it implies — drop expired, drop corrupt, rewrite a retired
   * field — never run here: they are queued on [snapshotIoDispatcher] because each
   * one is a blocking `commit()` and this method runs on the frame thread.
   */
  override fun cachedSnapshot(): WeatherSnapshot? {
    val read = preferences.peekSnapshot()
    return when (read) {
      SnapshotRead.Absent -> null
      SnapshotRead.Corrupt -> {
        scheduleRepair { preferences.clearSnapshot() }
        null
      }
      is SnapshotRead.Present -> {
        val snapshot = read.snapshot
        if (WeatherRules.isExpired(snapshot.observedAtEpochMillis, now())) {
          scheduleRepair { preferences.clearSnapshot() }
          null
        } else {
          if (read.needsCanonicalization) scheduleRepair { preferences.rewriteCanonically(snapshot) }
          snapshot
        }
      }
    }
  }

  /**
   * Explicit retention purge (collapse, permanent revocation).
   *
   * Two guarantees beyond a plain delete:
   *  - it is **serialized** with an in-flight snapshot save by the same lock, so
   *    the last write on disk is the delete, never a resurrected snapshot;
   *  - it is **not cancellable** once invoked: a privacy deletion must not be
   *    dropped because the ViewModel was cleared in the same breath.
   *
   * The epoch bump happens before the lock so a save that has not yet reached its
   * write sees the purge and skips altogether (no write-then-delete churn).
   */
  override suspend fun discardSnapshot() {
    purgeEpoch.incrementAndGet()
    // Everything location-derived we hold in memory dies with the snapshot it was
    // prepared for: the label, the reservation that prevented a replay, and the
    // session fix itself. A purge is a deletion, not a cache flush (SEC-001 F-6).
    lastFix = null
    reservedFix = null
    resolvedLabel = null
    withContext(snapshotIoDispatcher + NonCancellable) {
      snapshotLock.withLock { preferences.clearSnapshot() }
    }
  }

  override fun isLocationEnabled(): Boolean = locationSource.isLocationEnabled()

  override suspend fun refresh(forceNewLocation: Boolean): WeatherFetchResult {
    // Captured before anything suspends: a purge that lands during the fetch
    // invalidates this write even if cancellation cannot reach it in time.
    val writeEpoch = purgeEpoch.get()
    val cached = cachedSnapshot()

    if (!locationSource.isLocationEnabled()) {
      return WeatherFetchResult.Failure(WeatherErrorReason.LOCATION_SERVICES_OFF, cached)
    }

    val fix =
      try {
        val existing = lastFix
        if (forceNewLocation || existing == null) acquireFix() else existing
      } catch (e: CancellationException) {
        throw e
      } catch (_: SecurityException) {
        // Permission revoked mid-flight; the ViewModel maps this to Denied/Blocked.
        return WeatherFetchResult.Failure(WeatherErrorReason.PERMISSION_DENIED, cached)
      }

    // No fresh fix and no usable last-known fix inside the 10s budget: a
    // *location* timeout, which is a different state from a provider timeout.
    if (fix == null) return WeatherFetchResult.Failure(WeatherErrorReason.LOCATION_TIMEOUT, cached)
    lastFix = fix

    // One snapshot, two concurrent calls, both started on the same fix (§4.3).
    // The naming side only exists when the gate allows it (`shouldLookup`).
    return supervisorScope {
      val allowLookup = shouldLookup(fix)
      if (allowLookup) {
        // Reserve *before* emitting (SEC-001 F-1). Recording the attempt only after
        // awaiting the answer left a replay window: a provider failure cancelled the
        // job, the reservation was never written, and the user's retry re-sent the
        // same coordinates to the vendor. The reservation is the request's provenance,
        // so it must exist the moment the request does.
        reservedFix = fix
        resolvedLabel = null
      }
      val lookupJob: Deferred<String?>? =
        if (allowLookup) async { resolveLabelFor(fix) } else null

      val provider =
        try {
          service.fetch(fix.latitude, fix.longitude)
        } catch (e: CancellationException) {
          throw e
        } catch (e: WeatherServiceException) {
          settleLookup(lookupJob)
          return@supervisorScope WeatherFetchResult.Failure(e.reason, cached)
        } catch (_: Exception) {
          settleLookup(lookupJob)
          return@supervisorScope WeatherFetchResult.Failure(WeatherErrorReason.NETWORK, cached)
        }

      val placeLabel =
        when {
          // The request this fix owns: its answer, or null if it produced none.
          lookupJob != null -> lookupJob.await()
          // A retry with the same session fix: reuse whatever that one request
          // produced, including "nothing", and never ask again (§4.1 rule 5).
          fix == reservedFix -> resolvedLabel
          else -> null
        }
      // Only a label that still belongs to a live reservation is kept: a purge that
      // landed while this fetch was running already dropped it, and re-adding it
      // would resurrect location-derived state the deletion removed.
      if (lookupJob != null && purgeEpoch.get() == writeEpoch) resolvedLabel = placeLabel

      val snapshot =
        WeatherSnapshot(
          // Received-at, not the provider's 15-minute-rounded `current.time`: the
          // freshness label must read "just now" right after a successful fetch.
          observedAtEpochMillis = now(),
          tempC = provider.tempC,
          conditionCode = provider.conditionCode,
          highC = provider.highC,
          lowC = provider.lowC,
          isDay = provider.isDay,
          aqi = provider.aqi,
          locationTimeZone = provider.timeZone,
          // The label travels with this snapshot and with no other (§4.4 rule 1).
          placeLabel = placeLabel,
        )

      // A failed snapshot write does not invalidate the data on screen, but it is
      // reported so nothing claims it was saved (§4.4.5). The write is a blocking
      // `commit()`, so it is dispatched off Main: no disk I/O on the frame thread.
      // It is also serialized against purges and skipped when one happened while
      // this fetch was running, so a revoked permission cannot gain a snapshot.
      val persisted =
        withContext(snapshotIoDispatcher) {
          snapshotLock.withLock {
            if (purgeEpoch.get() != writeEpoch) {
              false
            } else {
              preferences.saveSnapshot(snapshot)
            }
          }
        }
      WeatherFetchResult.Success(snapshot, persisted)
    }
  }

  /**
   * The fix-source gate (§4.1 rule 2, §4.4), checked before a request can exist:
   *
   *  - the fix must have been obtained by an **active request in this refresh**
   *    (`CURRENT_REQUEST`), never the platform's last-known/cached fix;
   *  - its own platform timestamp must be inside the 10s refresh budget, so a
   *    location the platform answered from its cache is refused too;
   *  - and no request may already have been emitted for this exact fix (one lookup
   *    per distinct fix, reserved at emission — SEC-001 F-1).
   *
   * A refusal still allows the forecast: an unnamed forecast is honest.
   */
  private fun shouldLookup(fix: GeoFix): Boolean {
    if (fix == reservedFix) return false
    return fix.isCurrentForNaming(elapsedRealtimeNanos())
  }

  /**
   * Keeps a lookup's answer when it arrived anyway, so a forecast retry can reuse
   * it; otherwise abandons the job. Either way the reservation stays, so the fix is
   * never sent twice (§4.1 rule 5, SEC-001 F-1).
   */
  private fun settleLookup(job: Deferred<String?>?) {
    if (job == null) return
    if (job.isCompleted && !job.isCancelled) {
      // Completed before the forecast failed: this is a real answer for this fix.
      @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
      resolvedLabel = runCatching { job.getCompleted() }.getOrNull()
    } else {
      job.cancel()
    }
  }

  /** One lookup, capped, that never turns into a card failure. */
  private suspend fun resolveLabelFor(fix: GeoFix): String? =
    try {
      withTimeoutOrNull(LOOKUP_TIMEOUT_MILLIS.toLong()) {
        placeLookup.lookup(fix.latitude, fix.longitude)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }

  /**
   * Queues a read-repair mutation (drop expired/corrupt, canonicalise a legacy
   * blob) on the snapshot IO dispatcher, under the same lock as writes and purges
   * so it cannot overtake a delete. A purge that happened after the read makes the
   * repair moot, so it is skipped rather than resurrecting the blob.
   */
  private fun scheduleRepair(block: () -> Unit) {
    val epoch = purgeEpoch.get()
    repairScope.launch {
      snapshotLock.withLock { if (purgeEpoch.get() == epoch) block() }
    }
  }

  /**
   * §2.2.1 acquisition order, one foreground attempt and one 10s budget:
   *
   *  1. `currentFix()` (NETWORK provider) starts immediately;
   *  2. at **6s**, the platform last-known fix is considered (accepted when it is
   *     at most 24h old). It is **not** read before then — the platform's last fix
   *     is only consulted when the fresh one is missing, which is the least-data
   *     order;
   *  3. if the fresh fix still arrives before 10s it wins — one snapshot, never
   *     two emissions;
   *  4. otherwise the last-known fix is used; if neither exists the caller maps
   *     `null` to `Error(LocationTimeout)` at the 10s mark;
   *  5. cancelling the in-flight fix on every exit path removes the single
   *     registration, so nothing is left behind. (Without this the scope would
   *     wait for a fix that never comes — the request would hang forever.)
   */
  private suspend fun acquireFix(): GeoFix? =
    supervisorScope {
      val fresh = async { freshOutcome() }
      try {
        when (val early = withTimeoutOrNull(LAST_KNOWN_FALLBACK_MILLIS) { fresh.await() }) {
          is FreshOutcome.Fix -> return@supervisorScope early.fix
          FreshOutcome.PermissionLost -> throw SecurityException("location permission revoked")
          FreshOutcome.Unavailable, null -> Unit
        }

        val fallback =
          readLastKnownSafely()
            ?.takeIf(::isUsableLastKnown)
            // Provenance is carried across the merge: a fallback fix is never a
            // naming source, whatever the value it arrived with (§4.1 rule 2).
            ?.let { it.copy(fix = it.fix.copy(source = FixSource.LAST_KNOWN)) }

        val remainingBudget =
          FRESH_FIX_BUDGET_MILLIS - LAST_KNOWN_FALLBACK_MILLIS - LAST_KNOWN_READ_MILLIS
        when (val late = withTimeoutOrNull(remainingBudget) { fresh.await() }) {
          is FreshOutcome.Fix -> late.fix
          FreshOutcome.PermissionLost -> throw SecurityException("location permission revoked")
          FreshOutcome.Unavailable, null -> fallback?.fix
        }
      } finally {
        fresh.cancel()
      }
    }

  private suspend fun freshOutcome(): FreshOutcome =
    try {
      FreshOutcome.Fix(locationSource.currentFix())
    } catch (e: CancellationException) {
      throw e
    } catch (_: SecurityException) {
      FreshOutcome.PermissionLost
    } catch (_: NoLocationFixException) {
      FreshOutcome.Unavailable
    } catch (_: Exception) {
      FreshOutcome.Unavailable
    }

  private suspend fun readLastKnownSafely(): TimedGeoFix? =
    try {
      withTimeoutOrNull(LAST_KNOWN_READ_MILLIS) { locationSource.lastKnownFix() }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }

  /** §2.2.1: a last-known fix is usable only when it is at most 24h old. */
  private fun isUsableLastKnown(timed: TimedGeoFix): Boolean =
    now() - timed.timeMillis <= LAST_KNOWN_MAX_AGE_MILLIS

  private sealed interface FreshOutcome {
    data class Fix(val fix: GeoFix) : FreshOutcome

    data object Unavailable : FreshOutcome

    data object PermissionLost : FreshOutcome
  }

  private companion object {
    /** §2.2.1: read the platform last-known fix after this long without one. */
    const val LAST_KNOWN_FALLBACK_MILLIS = 6_000L

    /** §2.2.1: total foreground budget, fresh fix first. */
    const val FRESH_FIX_BUDGET_MILLIS = 10_000L

    /** A last-known read must not consume the budget. */
    const val LAST_KNOWN_READ_MILLIS = 1_000L

    /** §2.2.1: a last-known fix older than a day is not a fix, it is history. */
    const val LAST_KNOWN_MAX_AGE_MILLIS = 24L * 60L * 60L * 1000L
  }
}
