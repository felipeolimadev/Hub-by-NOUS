package com.nous.hub.data.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.function.Consumer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Thrown when the platform has no usable foreground fix (`Error(LocationTimeout)`). */
class NoLocationFixException : Exception()

/**
 * Foreground single-fix location port (§0.2, §2.2.1).
 *
 * Two reads only:
 *  - [currentFix] — one `NETWORK_PROVIDER` single shot;
 *  - [lastKnownFix] — the platform's last-known network fix, read (never
 *    stored) and used only as the 6s fallback.
 *
 * No GPS, no passive provider, no continuous updates, no background location.
 *
 * Both reads carry the fix's **provenance** and its own platform timestamp
 * (`Location.elapsedRealtimeNanos`). That is additive: provider choice, request
 * method, permission, cancellation and the 6s/10s budgets are unchanged. The
 * place lookup needs both facts to refuse a stale or cached fix for naming
 * (`weather-place-label-rev5.md` §4.1 rule 2).
 */
interface LocationSource {
  fun isLocationEnabled(): Boolean

  /**
   * One foreground fix. Throws [NoLocationFixException] or `SecurityException`.
   * The result carries [FixSource.CURRENT_REQUEST] plus the platform's own
   * `elapsedRealtimeNanos`, so a caller can tell "current" from "cached".
   */
  suspend fun currentFix(): GeoFix

  /**
   * The platform's last-known network fix, with its timestamp so the caller can
   * apply the 24h freshness rule. Null when absent or unreadable. A read, not a
   * store: nothing is written anywhere.
   */
  suspend fun lastKnownFix(): TimedGeoFix?
}

/**
 * Platform `LocationManager` source, coarse (approximate) only.
 *
 * With only `ACCESS_COARSE_LOCATION` the network provider is the one that can
 * answer; asking GPS would throw and asking PASSIVE would return a stale fix
 * with no timeliness guarantee. Every registration is removed on success,
 * failure or cancellation — nothing is left behind (§2.2.1 item 5).
 */
class AndroidLocationSource(private val context: Context) : LocationSource {

  override fun isLocationEnabled(): Boolean {
    val manager = locationManager() ?: return false
    return try {
      // minSdk 29: LocationManager#isLocationEnabled has existed since API 28.
      manager.isLocationEnabled
    } catch (_: SecurityException) {
      // Some builds gate the query behind location permission; treat as available
      // and let the actual request surface the permission error.
      true
    }
  }

  @SuppressLint("MissingPermission") // Callers hold the coarse grant; SecurityException is mapped by the repository.
  override suspend fun currentFix(): GeoFix {
    val manager = locationManager() ?: throw NoLocationFixException()
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) !=
      PackageManager.PERMISSION_GRANTED
    ) {
      throw SecurityException("ACCESS_COARSE_LOCATION not granted")
    }

    val provider = LocationManager.NETWORK_PROVIDER
    val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
    if (!enabled) throw NoLocationFixException()

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      suspendCancellableCoroutine { continuation ->
        val signal = android.os.CancellationSignal()
        // A cancellation (the caller's 6s/10s budget) drops the pending single
        // fix instead of leaving it registered.
        continuation.invokeOnCancellation { signal.cancel() }
        manager.getCurrentLocation(
          provider,
          signal,
          context.mainExecutor,
          Consumer<Location> { location ->
            if (!continuation.isActive) return@Consumer
            if (location != null) {
              continuation.resume(location.toFix(FixSource.CURRENT_REQUEST))
            } else {
              continuation.resumeWithException(NoLocationFixException())
            }
          },
        )
      }
    } else {
      // API 29: a single-shot registration, removed on the first callback.
      suspendCancellableCoroutine { continuation ->
        val listener =
          object : LocationListener {
            override fun onLocationChanged(location: Location) {
              manager.removeUpdates(this)
              if (continuation.isActive) {
                continuation.resume(location.toFix(FixSource.CURRENT_REQUEST))
              }
            }

            override fun onProviderDisabled(provider: String) {
              manager.removeUpdates(this)
              if (continuation.isActive) continuation.resumeWithException(NoLocationFixException())
            }

            override fun onProviderEnabled(provider: String) = Unit

            @Deprecated("Required by the platform interface below API 29")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
          }
        manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
        continuation.invokeOnCancellation { manager.removeUpdates(listener) }
      }
    }
  }

  @SuppressLint("MissingPermission")
  override suspend fun lastKnownFix(): TimedGeoFix? =
    withContext(Dispatchers.IO) {
      try {
        val manager = locationManager() ?: return@withContext null
        val location =
          manager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) ?: return@withContext null
        TimedGeoFix(
          fix = location.toFix(FixSource.LAST_KNOWN),
          timeMillis = location.time,
        )
      } catch (e: CancellationException) {
        throw e
      } catch (_: SecurityException) {
        null
      } catch (_: IllegalArgumentException) {
        null
      }
    }

  private fun locationManager(): LocationManager? =
    context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
}

/**
 * Carries the facts the naming gate needs (and the forecast never did): the
 * platform's own fix timestamp and where the fix came from.
 */
private fun Location.toFix(source: FixSource): GeoFix =
  GeoFix(
    latitude = latitude,
    longitude = longitude,
    elapsedRealtimeNanos = elapsedRealtimeNanos,
    source = source,
  )
