package com.nous.hub.data.log

import android.content.Context
import android.os.Build
import com.nous.hub.BuildConfig
import com.nous.hub.data.NousGraph
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Clock
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Severity of one app-log entry. */
enum class LogLevel { DEBUG, INFO, WARN, ERROR }

/**
 * One line of the app log.
 *
 * The canonical on-disk shape is `ISO-8601 | LEVEL | tag | message`, followed by the
 * stack trace on its own lines when [detail] is present. Every session also writes a
 * `=== session start <timestamp> <label> ===` banner so history is readable after a
 * crash or a restart.
 */
data class LogEntry(
  val timestamp: java.time.Instant,
  val level: LogLevel,
  val tag: String,
  val message: String,
  val detail: String? = null,
) {
  fun format(): String = buildString {
    append(TIMESTAMP_FORMAT.format(timestamp))
    append(" | ")
    append(level.name)
    append(" | ")
    append(tag)
    append(" | ")
    append(message)
    detail?.takeIf(String::isNotBlank)?.let { text ->
      append('\n')
      append(text.trimEnd())
    }
  }

  companion object {
    /** Fixed-width ISO-8601 in UTC: `2026-11-25T12:00:00.123Z`. */
    val TIMESTAMP_FORMAT: DateTimeFormatter =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
  }
}

/**
 * App-wide, crash-durable logger.
 *
 * Durability model (why a native crash still leaves lines on disk):
 *  1. every entry is appended to `filesDir/logs/nous.log` by a dedicated writer thread;
 *  2. the writer **flushes after every single line** and the file handle stays open, so a
 *     SIGSEGV, OOM kill or ANR force-kill loses at most the line currently in flight;
 *  3. ERROR entries (and the JVM uncaught-exception handler) additionally wait for the write
 *     and `fd.sync()`, so fatal paths reach the disk before the process dies;
 *  4. the file is never truncated on startup. A previous session is rotated to
 *     `nous.log.1`, so the Log Viewer and its Copy button always include it.
 *
 * The in-memory ring buffer mirrors the newest entries for the UI and is the fallback when
 * file logging is unavailable (e.g. JVM unit tests, unwritable storage).
 */
class AppLog(
  private val directory: File?,
  private val clock: Clock = Clock.systemUTC(),
  private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
  private val maxFileBytes: Long = DEFAULT_MAX_FILE_BYTES,
  sessionLabel: String = "",
) : AutoCloseable {

  private val buffer = ArrayDeque<LogEntry>(minOf(maxEntries, 256))
  private val queue = LinkedBlockingQueue<Any>(QUEUE_UNBOUNDED)
  private val writeLock = Any()
  private val revisions = AtomicLong(0L)

  @Volatile private var stream: FileOutputStream? = null
  private var writtenBytes = 0L
  @Volatile private var banner: String = ""

  private val writerThread: Thread?

  init {
    val targetDirectory = directory
    if (targetDirectory != null) {
      val opened = runCatching {
        targetDirectory.mkdirs()
        rotateAtStartup(targetDirectory)
        val file = File(targetDirectory, CURRENT_FILE)
        val openedStream = FileOutputStream(file, true)
        writtenBytes = file.length()
        openedStream
      }.getOrNull()
      stream = opened
      writerThread = if (opened != null) {
        Thread({ runWriter() }, "nous-app-log").apply {
          isDaemon = true
          start()
        }
      } else {
        null
      }
    } else {
      writerThread = null
    }

    banner = buildString {
      append("=== session start ")
      append(LogEntry.TIMESTAMP_FORMAT.format(clock.instant()))
      if (sessionLabel.isNotBlank()) {
        append(' ')
        append(sessionLabel)
      }
      append(" ===")
    }
    writeLocked(banner + "\n", sync = true)
  }

  // --- Public API -----------------------------------------------------------

  fun d(tag: String, message: String) = log(LogLevel.DEBUG, tag, message, null)

  fun i(tag: String, message: String) = log(LogLevel.INFO, tag, message, null)

  fun w(tag: String, message: String, error: Throwable? = null) = log(LogLevel.WARN, tag, message, error)

  fun e(tag: String, message: String, error: Throwable? = null) = log(LogLevel.ERROR, tag, message, error)

  /**
   * Structured operational event: `name key=value key=value`.
   *
   * Keys about content (prompts, responses, mail bodies, credentials) are replaced by
   * `[omitted]`, and every value still passes through [redact].
   */
  fun event(name: String, vararg pairs: Pair<String, Any?>) {
    val body = buildString {
      append(name)
      for ((key, value) in pairs) {
        append(' ')
        append(key)
        append('=')
        append(
          if (key.lowercase(Locale.ROOT) in BLOCKED_EVENT_KEYS) {
            "[omitted]"
          } else {
            when (value) {
              null -> "null"
              is Throwable -> stackTrace(value).lineSequence().firstOrNull().orEmpty()
              else -> value.toString().replace('\n', ' ')
            }
          },
        )
      }
    }
    i(STRUCTURED_TAG, body)
  }

  /** Newest-first-safe list of buffered entries (oldest → newest). */
  fun bufferEntries(): List<LogEntry> = synchronized(buffer) { buffer.toList() }

  /** Current-session text from memory: banner plus buffered entries. */
  fun bufferText(): String = buildString {
    if (banner.isNotBlank()) append(banner).append('\n')
    for (entry in bufferEntries()) append(entry.format()).append('\n')
  }

  /** The previous session's log file, verbatim. */
  fun previousSessionText(): String = readText(previousFile())

  /** The live file, verbatim (flushed content only). */
  fun currentSessionFileText(): String = readText(currentFile())

  fun previousSessionLineCount(): Int =
    previousSessionText().lineSequence().count { it.isNotBlank() }

  /**
   * The complete log the user can copy: previous session (`nous.log.1`) followed by the
   * current session (live file, or the memory buffer when file logging is unavailable).
   */
  fun fullText(): String {
    flushNow()
    val builder = StringBuilder()
    val previous = previousSessionText()
    if (previous.isNotBlank()) builder.append(previous.trimEnd()).append('\n')
    val current = currentSessionFileText()
    if (current.isNotBlank()) builder.append(current.trimEnd()).append('\n') else builder.append(bufferText())
    return builder.toString()
  }

  /** Monotonic counter bumped on every append, so the viewer only re-reads on change. */
  fun revision(): Long = revisions.get()

  fun fileLocation(): String = currentFile()?.absolutePath.orEmpty()

  /** Blocks until everything queued so far has been written and flushed (bounded wait). */
  fun flushNow() {
    if (stream == null || writerThread == null) return
    val latch = CountDownLatch(1)
    if (!queue.offer(Barrier(latch))) return
    runCatching { latch.await(FLUSH_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
  }

  /**
   * Writes the JVM uncaught-exception report synchronously (flush + fsync) before the process
   * dies. This is a bonus on top of per-line flushing, never the primary durability mechanism.
   */
  fun recordCrash(thread: Thread, error: Throwable) {
    flushNow()
    val entry = LogEntry(
      timestamp = clock.instant(),
      level = LogLevel.ERROR,
      tag = "crash",
      message = "Uncaught exception in thread \"${thread.name}\"",
      detail = redact(stackTrace(error)),
    )
    push(entry)
    writeLocked(entry.format() + "\n", sync = true)
    revisions.incrementAndGet()
  }

  /** Deletes both files and starts a fresh session banner (user-initiated, with confirmation). */
  fun clear() {
    synchronized(buffer) { buffer.clear() }
    synchronized(writeLock) {
      runCatching {
        stream?.flush()
        stream?.close()
      }
      stream = null
      currentFile()?.delete()
      previousFile()?.delete()
      writtenBytes = 0L
      val targetDirectory = directory
      if (targetDirectory != null) {
        stream = runCatching {
          targetDirectory.mkdirs()
          FileOutputStream(File(targetDirectory, CURRENT_FILE), true)
        }.getOrNull()
      }
    }
    banner = "=== session start ${LogEntry.TIMESTAMP_FORMAT.format(clock.instant())} (log cleared) ==="
    writeLocked(banner + "\n", sync = true)
    revisions.incrementAndGet()
  }

  override fun close() {
    flushNow()
    val writer = writerThread
    if (writer != null) {
      queue.offer(Stop)
      runCatching { writer.join(CLOSE_JOIN_MS) }
    }
    synchronized(writeLock) {
      runCatching {
        stream?.flush()
        stream?.fd?.sync()
        stream?.close()
      }
      stream = null
    }
  }

  // --- Writing --------------------------------------------------------------

  private fun log(level: LogLevel, tag: String, message: String, error: Throwable?) {
    val entry = LogEntry(
      timestamp = clock.instant(),
      level = level,
      tag = tag,
      message = redact(message).trim().take(MAX_MESSAGE_CHARS),
      detail = error?.let { redact(stackTrace(it)) },
    )
    push(entry)
    val needsDurability = level == LogLevel.ERROR
    enqueue(entry.format() + "\n", sync = needsDurability)
    if (needsDurability) flushNow()
    revisions.incrementAndGet()
  }

  private fun push(entry: LogEntry) {
    synchronized(buffer) {
      while (buffer.size >= maxEntries) buffer.removeFirst()
      buffer.addLast(entry)
    }
  }

  private fun enqueue(text: String, sync: Boolean) {
    if (stream == null || writerThread == null) return
    queue.offer(Line(text, sync))
  }

  private fun runWriter() {
    while (true) {
      val item = try {
        queue.take()
      } catch (_: InterruptedException) {
        continue
      }
      when (item) {
        is Line -> writeLocked(item.text, item.sync)
        is Barrier -> item.latch.countDown()
        Stop -> return
      }
    }
  }

  /** Appends one chunk and flushes it. Caller must hold no lock. */
  private fun writeLocked(text: String, sync: Boolean) {
    synchronized(writeLock) {
      val out = stream ?: return
      try {
        if (writtenBytes > 0L && writtenBytes + text.length > maxFileBytes) rotateRuntimeLocked()
        val active = stream ?: return
        val bytes = text.toByteArray(Charsets.UTF_8)
        active.write(bytes)
        active.flush()
        writtenBytes += bytes.size
        if (sync) runCatching { active.fd.sync() }
      } catch (_: IOException) {
        // Storage became unavailable: keep logging in memory instead of crashing the app.
        runCatching { stream?.close() }
        stream = null
      }
    }
  }

  private fun rotateRuntimeLocked() {
    val dir = directory ?: return
    val current = File(dir, CURRENT_FILE)
    runCatching {
      stream?.flush()
      stream?.fd?.sync()
      stream?.close()
    }
    stream = null
    val previous = File(dir, PREVIOUS_FILE)
    previous.delete()
    if (!current.renameTo(previous)) {
      runCatching { current.copyTo(previous, overwrite = true) }
      runCatching { current.delete() }
    }
    writtenBytes = 0L
    stream = runCatching { FileOutputStream(current, true) }.getOrNull()
    // Keep the session marker in the fresh file so the viewer still labels the session.
    if (banner.isNotBlank()) {
      runCatching {
        stream?.write((banner + "\n").toByteArray(Charsets.UTF_8))
        stream?.flush()
      }
      writtenBytes = banner.length.toLong()
    }
  }

  private fun rotateAtStartup(dir: File) {
    val current = File(dir, CURRENT_FILE)
    if (!current.isFile || current.length() == 0L) return
    val previous = File(dir, PREVIOUS_FILE)
    previous.delete()
    if (current.renameTo(previous)) return
    // Windows keeps an open handle; copying preserves the previous session either way.
    runCatching { current.copyTo(previous, overwrite = true) }
    runCatching { current.delete() }
  }

  private fun currentFile(): File? = directory?.let { File(it, CURRENT_FILE) }

  private fun previousFile(): File? = directory?.let { File(it, PREVIOUS_FILE) }

  private fun readText(file: File?): String {
    val target = file?.takeIf { it.isFile && it.length() > 0L } ?: return ""
    return runCatching { target.readText() }.getOrDefault("")
  }

  private fun stackTrace(error: Throwable): String {
    val writer = StringWriter()
    PrintWriter(writer).use { error.printStackTrace(it) }
    return writer.toString()
  }

  private sealed interface Queued
  private class Line(val text: String, val sync: Boolean) : Queued
  private class Barrier(val latch: CountDownLatch) : Queued
  private object Stop : Queued

  companion object {
    const val LOG_DIRECTORY = "logs"
    const val CURRENT_FILE = "nous.log"
    const val PREVIOUS_FILE = "nous.log.1"

    const val DEFAULT_MAX_ENTRIES = 5_000
    const val DEFAULT_MAX_FILE_BYTES = 2L * 1024L * 1024L

    private const val STRUCTURED_TAG = "event"
    private const val MAX_MESSAGE_CHARS = 4_000
    private const val FLUSH_TIMEOUT_MS = 2_000L
    private const val CLOSE_JOIN_MS = 1_000L
    private const val QUEUE_UNBOUNDED = Int.MAX_VALUE

    /** Keys whose values are never written, even when a caller passes them by mistake. */
    private val BLOCKED_EVENT_KEYS = setOf(
      "prompt", "message", "response", "output", "text", "body", "snippet", "subject",
      "email", "token", "access_token", "authorization", "cookie", "conversation",
      "content", "model_output",
    )
  }
}

/**
 * The app-wide logger. `install(context)` is idempotent and is called from
 * [com.nous.hub.NousApplication] before any Activity or WorkManager worker runs, so the
 * previous session is rotated and the new session banner exists from the first log line.
 *
 * Before installation (JVM unit tests, previews) every call is a cheap in-memory no-op file-wise.
 */
object AppLogs {
  private val installLock = Any()

  @Volatile private var log: AppLog = AppLog(directory = null)

  @Volatile private var installed = false

  fun install(context: Context) {
    synchronized(installLock) {
      if (installed) return
      val label = "NOUS ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
      log = AppLog(
        directory = File(context.applicationContext.filesDir, AppLog.LOG_DIRECTORY),
        sessionLabel = label,
      )
      installed = true
      installCrashHandler()
    }
  }

  fun instance(): AppLog = log

  fun d(tag: String, message: String) = log.d(tag, message)

  fun i(tag: String, message: String) = log.i(tag, message)

  fun w(tag: String, message: String, error: Throwable? = null) = log.w(tag, message, error)

  fun e(tag: String, message: String, error: Throwable? = null) = log.e(tag, message, error)

  fun event(name: String, vararg pairs: Pair<String, Any?>) = log.event(name, *pairs)

  fun fullText(): String = log.fullText()

  fun revision(): Long = log.revision()

  fun fileLocation(): String = log.fileLocation()

  /** Startup banner: version, device, Android, ABI and the persisted inference selection. */
  fun logStartupEnvironment() {
    val inference = runCatching { NousGraph.localInferenceRepository }.getOrNull()
    event(
      "app.start",
      "version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
      "device" to "${Build.MANUFACTURER} ${Build.MODEL}",
      "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
      "abi" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"),
      "engine" to (inference?.selectedEngine?.value?.name ?: "unavailable"),
      "model" to (inference?.selectedModel?.value?.repoId ?: "none"),
      "backend" to (inference?.selectedBackend?.value?.name ?: "unavailable"),
    )
  }

  private fun installCrashHandler() {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    if (previous is CrashHandler) return
    Thread.setDefaultUncaughtExceptionHandler(CrashHandler(previous))
  }

  private class CrashHandler(private val previous: Thread.UncaughtExceptionHandler?) :
    Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, error: Throwable) {
      runCatching { log.recordCrash(thread, error) }
      previous?.uncaughtException(thread, error)
    }
  }
}
