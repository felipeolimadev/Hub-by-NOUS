package com.nous.hub.data.log

import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Durability and privacy contract of [AppLog].
 *
 * The important properties: entries reach the file before any graceful close, the previous
 * session survives a restart (with its own banner), and credentials / e-mail addresses never
 * reach the ring buffer or the disk.
 */
class AppLogTest {

  private val fixedClock: Clock =
    Clock.fixed(Instant.parse("2026-11-25T12:00:00.123Z"), ZoneOffset.UTC)

  @Test
  fun ringBufferKeepsOnlyNewestEntriesWithinCap() {
    val log = AppLog(directory = null, clock = fixedClock, maxEntries = 3)
    try {
      repeat(5) { index -> log.i("T", "m$index") }

      assertEquals(3, log.bufferEntries().size)
      assertEquals(listOf("m2", "m3", "m4"), log.bufferEntries().map(LogEntry::message))
    } finally {
      log.close()
    }
  }

  @Test
  fun entryFormatIsIsoTimestampLevelTagMessage() {
    val log = AppLog(directory = null, clock = fixedClock)
    try {
      log.i("Main", "hello")

      assertEquals(
        "2026-11-25T12:00:00.123Z | INFO | Main | hello",
        log.bufferEntries().single().format(),
      )
    } finally {
      log.close()
    }
  }

  @Test
  fun redactionScrubsHuggingFaceTokens() {
    val scrubbed = redact("downloading with hf_abcdefghijklmnopqrstuvwxyz0123")
    assertFalse(scrubbed.contains("hf_abcdefghijklmnopqrstuvwxyz0123"))
    assertTrue(scrubbed.contains("[REDACTED_HF_TOKEN]"))
  }

  @Test
  fun redactionScrubsAuthorizationHeadersAndEmails() {
    val scrubbed = redact("Authorization: Bearer abcdef1234567890 for filipe@example.com")
    assertFalse(scrubbed.contains("abcdef1234567890"))
    assertFalse(scrubbed.contains("filipe@example.com"))
    assertTrue(scrubbed.contains("[REDACTED_EMAIL]"))
  }

  @Test
  fun redactionScrubsGoogleAccessTokensAndSecretQueryParameters() {
    val scrubbed = redact("GET /v1?access_token=ya29.a0AfH6SMB1234567890&x=1")
    assertFalse(scrubbed.contains("ya29."))
    assertFalse(scrubbed.contains("AfH6SMB1234567890"))
    assertTrue(scrubbed.contains("access_token=[REDACTED]"))
  }

  @Test
  fun loggedEntriesAreRedactedBeforeTheyReachTheBuffer() {
    val log = AppLog(directory = null, clock = fixedClock)
    try {
      log.e("Gmail", "sync failed for filipe@example.com with hf_abcdefghijklmnopqrst")

      val message = log.bufferEntries().single().message
      assertFalse(message.contains("filipe@example.com"))
      assertFalse(message.contains("hf_abcdefghijklmnopqrst"))
    } finally {
      log.close()
    }
  }

  @Test
  fun structuredEventsDropPromptLikeValues() {
    val log = AppLog(directory = null, clock = fixedClock)
    try {
      log.event("chat.send", "prompt" to "my private diary entry", "promptChars" to 12)

      val message = log.bufferEntries().single().message
      assertFalse(message.contains("diary"))
      assertTrue(message.contains("prompt=[omitted]"))
      assertTrue(message.contains("promptChars=12"))
    } finally {
      log.close()
    }
  }

  @Test
  fun entryReachesDiskBeforeAnyClose() {
    withTempDirectory { directory ->
      val log = AppLog(directory, fixedClock)
      try {
        log.i("Durability", "written before abort")
        log.flushNow()

        val onDisk = File(directory, AppLog.CURRENT_FILE).readText()
        assertTrue(onDisk.contains("written before abort"))
      } finally {
        log.close()
      }
    }
  }

  @Test
  fun previousSessionSurvivesReinstantiationAfterSimulatedAbort() {
    withTempDirectory { directory ->
      // No close(): the first instance is abandoned exactly like a killed process.
      val crashedSession = AppLog(directory, fixedClock)
      crashedSession.i("Chat", "tail line before the process died")
      crashedSession.flushNow()

      val restarted = AppLog(directory, fixedClock)
      try {
        val text = restarted.fullText()
        assertTrue(text.contains("tail line before the process died"))
        assertTrue(text.contains("=== session start"))
        assertTrue(File(directory, AppLog.PREVIOUS_FILE).isFile)
      } finally {
        restarted.close()
        crashedSession.close()
      }
    }
  }

  @Test
  fun everyLaunchWritesASessionBannerAndKeepsBothSessions() {
    withTempDirectory { directory ->
      val first = AppLog(directory, fixedClock, sessionLabel = "NOUS 1.0 (1)")
      first.i("T", "first session line")
      first.close()

      val second = AppLog(directory, fixedClock, sessionLabel = "NOUS 1.0 (1)")
      try {
        second.i("T", "second session line")
        val text = second.fullText()

        assertEquals(2, Regex("=== session start ").findAll(text).count())
        assertTrue(text.contains("first session line"))
        assertTrue(text.contains("second session line"))
        assertTrue(second.previousSessionLineCount() > 0)
      } finally {
        second.close()
      }
    }
  }

  @Test
  fun clearRemovesBothSessionsAndStartsAFreshBanner() {
    withTempDirectory { directory ->
      val log = AppLog(directory, fixedClock)
      try {
        log.i("T", "before clear")
        log.flushNow()
        log.clear()

        assertTrue(log.bufferEntries().isEmpty())
        val text = log.fullText()
        assertFalse(text.contains("before clear"))
        assertTrue(text.contains("(log cleared)"))
      } finally {
        log.close()
      }
    }
  }

  @Test
  fun errorEntriesAreWrittenSynchronously() {
    withTempDirectory { directory ->
      val log = AppLog(directory, fixedClock)
      try {
        log.e("Crash", "fatal path", IllegalStateException("engine died"))

        val onDisk = File(directory, AppLog.CURRENT_FILE).readText()
        assertTrue(onDisk.contains("| ERROR | Crash | fatal path"))
        assertTrue(onDisk.contains("IllegalStateException: engine died"))
      } finally {
        log.close()
      }
    }
  }

  private fun withTempDirectory(block: (File) -> Unit) {
    val directory = Files.createTempDirectory("nous-log").toFile()
    try {
      block(directory)
    } finally {
      directory.deleteRecursively()
    }
  }
}
