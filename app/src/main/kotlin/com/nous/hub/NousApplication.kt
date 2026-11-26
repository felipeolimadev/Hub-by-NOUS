package com.nous.hub

import android.app.Application
import com.nous.hub.data.log.AppLogs

/**
 * Installs the durable app log before anything else can run.
 *
 * This must be an [Application] rather than `MainActivity`: WorkManager can start the process
 * for a model download without ever launching the Activity, and a crash during startup has to
 * be captured too. The logger rotates the previous session to `nous.log.1`, writes the
 * `=== session start … ===` banner and starts flushing every line immediately.
 */
class NousApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    AppLogs.install(this)
  }
}
