package com.nous.hub.ui.screens.hub.weather

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.nous.hub.data.weather.TemperatureUnit

/**
 * Every action the weather card / Settings row can trigger. The permission
 * dialog, the two Settings deep links and the preference writes all funnel
 * through here so there is exactly one permission path (§4.1).
 */
data class WeatherActions(
  /** "Use my location" / "Try again" / "Turn on" — the only dialog-raising action. */
  val onEnableLocation: () -> Unit = {},
  /** "Update" / "Retry" — never raises the permission dialog. */
  val onUpdate: () -> Unit = {},
  /** "Not now" — collapses the card and persists the dismissal. */
  val onNotNow: () -> Unit = {},
  val onOpenAppSettings: () -> Unit = {},
  val onOpenLocationSettings: () -> Unit = {},
  val onSetUnits: (TemperatureUnit) -> Boolean = { true },
  val onSetAutoRefresh: (Boolean) -> Boolean = { true },
)

/**
 * Binds [WeatherViewModel] to the platform: registers the permission contract,
 * turns `permissionRequests` into the system dialog, and wires the two Settings
 * intents. Called once at the app shell, then passed down to Hub and Settings.
 */
@Composable
fun rememberWeatherActions(viewModel: WeatherViewModel): WeatherActions {
  val context = LocalContext.current
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      viewModel.onPermissionResult(granted)
    }

  LaunchedEffect(viewModel) {
    viewModel.permissionRequests.collect { launcher.launch(LOCATION_PERMISSION) }
  }

  return remember(viewModel, context) {
    WeatherActions(
      onEnableLocation = viewModel::requestLocation,
      onUpdate = viewModel::retry,
      onNotNow = viewModel::collapse,
      onOpenAppSettings = { openAppSettings(context) },
      onOpenLocationSettings = { openLocationSettings(context) },
      onSetUnits = viewModel::setUnits,
      onSetAutoRefresh = viewModel::setAutoRefreshOnOpen,
    )
  }
}

/**
 * The two live permission facts, read from the platform on every call — never
 * cached, so a revocation in system Settings is picked up on the next resume.
 *
 * **S-1:** the Activity is bound weakly and only at the UI boundary. The grant
 * check needs no Activity at all (`applicationContext` is enough and is always
 * safe to retain); only `shouldShowRequestPermissionRationale` needs one, and it
 * is answered from [activitySlot], which the composable rebinds on rotation.
 *
 * With no Activity bound, [canAskAgain] answers `true`: before the boundary binds
 * (or after the owner is gone) the honest answer for an un-granted permission is
 * "we can still ask", which keeps the card on `Denied` with its `Try again`
 * CTA — never on `Blocked` (which would send the user to Settings for no reason).
 */
class AndroidLocationPermissionGateway(
  context: Context,
  initialActivity: Activity? = null,
) : LocationPermissionGateway {

  /** Application context: holds no Activity, so retention here is harmless. */
  private val appContext: Context = context.applicationContext

  private val activitySlot = WeakReferenceSlot<Activity>().apply { bind(initialActivity) }

  /** Rebind to the current owner (rotation). Never retains it strongly. */
  fun attach(activity: Activity?) {
    activitySlot.bind(activity)
  }

  /** Clear only if this exact owner is still bound (stale teardown is a no-op). */
  fun detach(activity: Activity?) {
    activitySlot.unbind(activity)
  }

  override fun isGranted(): Boolean =
    ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  override fun canAskAgain(): Boolean {
    val activity = activitySlot.get() ?: return true
    return ActivityCompat.shouldShowRequestPermissionRationale(
      activity,
      Manifest.permission.ACCESS_COARSE_LOCATION,
    )
  }
}

/**
 * Approximate (coarse) location only (?0.2). Asking for coarse alone is what
 * makes the Android 12+ dialog offer "Approximate" with no precise toggle;
 * `ACCESS_FINE_LOCATION` is not in the manifest, so requesting it would fail.
 */
private const val LOCATION_PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

/** Resolves the hosting Activity from a (possibly wrapped) Compose context. */
fun Context.findActivity(): Activity? {
  var current: Context = this
  while (current is ContextWrapper) {
    if (current is Activity) return current
    current = current.baseContext
  }
  return null
}

/** `Settings.ACTION_APPLICATION_DETAILS_SETTINGS` for this package (§3.8). */
private fun openAppSettings(context: Context) {
  val intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.fromParts("package", context.packageName, null)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  launchSafely(context, intent)
}

/** `Settings.ACTION_LOCATION_SOURCE_SETTINGS` (§3.6). */
private fun openLocationSettings(context: Context) {
  val intent =
    Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  launchSafely(context, intent)
}

private fun launchSafely(context: Context, intent: Intent) {
  try {
    context.startActivity(intent)
  } catch (_: ActivityNotFoundException) {
    // Some OEM builds omit one of these screens. The card stays on its state and
    // the user can still reach Settings manually — never crash for this.
  } catch (_: SecurityException) {
    // Same rationale: a denied intent must not take the app down.
  }
}
