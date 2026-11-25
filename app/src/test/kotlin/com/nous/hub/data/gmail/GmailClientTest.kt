package com.nous.hub.data.gmail

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailClientTest {
  private val now = 1_800_000_000_000L

  @Test fun usesEpochSecondsInboxFilterAndOnlyRequestsSnippetFields() = runTest {
    val fake = FakeTransport(now, listOf(
      message("new", now - 1_000, "Planning <plan@example.test>", "Review", "Please review by Friday."),
    ))
    val result = GmailClient(fake, maxMessages = 20, pageSize = 1).fetchRecent("token", now)
    assertEquals(1, result.messages.size)
    val listUrl = fake.urls.first()
    assertTrue(listUrl.contains("q=in%3Ainbox+after%3A"))
    assertTrue(fake.urls.any { it.contains("format=full") && it.contains("fields=id,snippet,internalDate,payload/headers(name,value)") })
    assertFalse(fake.urls.any { it.contains("attachments") || it.contains("format=raw") })
  }

  @Test fun validatesExactSevenDayWindowAndDeduplicatesAcrossPages() = runTest {
    val rows = listOf(
      message("inside", now - GmailClient.SEVEN_DAYS_MILLIS + 10, "A <a@example.test>", "New", "Preview"),
      message("outside", now - GmailClient.SEVEN_DAYS_MILLIS - 10, "B <b@example.test>", "Old", "Outside"),
    )
    val fake = FakeTransport(now, rows, duplicateFirstOnSecondPage = true)
    val result = GmailClient(fake, maxMessages = 10, pageSize = 1).fetchRecent("token", now)
    assertEquals(listOf("inside"), result.messages.map(GmailMessage::id))
    assertEquals(1, result.messages.single().sender.let { if (it == "A") 1 else 0 })
    assertTrue(fake.urls.count { it.contains("pageToken=") } == 1)
  }

  @Test fun respectsHardMessageCapAndMarksPartialCoverage() = runTest {
    val fake = FakeTransport(now, (1..5).map { message("m$it", now - it * 1000L, "Sender", "Subject $it", "Preview $it") })
    val result = GmailClient(fake, maxMessages = 2, pageSize = 2).fetchRecent("token", now)
    assertEquals(2, result.messages.size)
    assertTrue(result.isPartial)
    assertTrue(fake.urls.count { it.contains("/messages/") && !it.contains("/messages?") } <= 2)
  }

  @Test fun metadataOnlyGrantFallsBackToBoundedSubjectSummaryInputs() = runTest {
    val rows = listOf(
      message("recent", now - 2_000, "Sender", "Recent subject", "secret preview"),
      message("old", now - GmailClient.SEVEN_DAYS_MILLIS - 10_000, "Sender", "Old subject", "old preview"),
    )
    val fake = FakeTransport(now, rows, rejectSearchQuery = true)
    val result = GmailClient(fake, maxMessages = 20, pageSize = 1).fetchRecent("token", now)
    assertEquals(listOf("recent"), result.messages.map(GmailMessage::id))
    assertEquals("", result.messages.single().snippet)
    assertTrue(fake.urls.any { it.contains("labelIds=INBOX") && !it.contains("q=") })
    assertTrue(fake.urls.any { it.contains("format=metadata") })
    assertFalse(fake.urls.any { it.contains("secret preview") })
  }

  @Test fun sanitizesUntrustedPreviewAndRejectsInjectedMessageIds() {
    assertEquals("ignore this", "<script>ignore this</script>\u0000".cleanGmailText(80))
    assertEquals("A", "A <a@example.test>".cleanGmailSender())
    kotlin.runCatching { GmailApiRequest.messageSnippet("id&fields=raw") }.onSuccess { error("unsafe id accepted") }
  }

  private fun message(id: String, timestamp: Long, sender: String, subject: String, snippet: String) =
    GmailMessage(id, timestamp, sender, subject, snippet)
}

private class FakeTransport(
  private val now: Long,
  private val rows: List<GmailMessage>,
  private val duplicateFirstOnSecondPage: Boolean = false,
  private val rejectSearchQuery: Boolean = false,
) : GmailHttpTransport {
  val urls = mutableListOf<String>()
  private val fetched = mutableSetOf<String>()

  override suspend fun get(url: String, accessToken: String): String {
    require(accessToken == "token")
    urls += url
    if (url.contains("/profile")) return """{"emailAddress":"person@example.test"}"""
    if (rejectSearchQuery && url.contains("q=")) throw GmailApiException(400, "invalidArgument")
    if (url.contains("/messages?")) {
      val firstPage = !url.contains("pageToken=")
      val pageRows = if (firstPage) rows.take(1) else if (duplicateFirstOnSecondPage) rows else rows.drop(1)
      val token = if (firstPage && rows.size > pageRows.size) "next-token" else ""
      return """{"messages":[${pageRows.joinToString(",") { "{\"id\":\"${it.id}\"}" }}],"nextPageToken":"$token","resultSizeEstimate":${rows.size}}"""
    }
    val id = url.substringAfter("/messages/").substringBefore('?')
    if (duplicateFirstOnSecondPage && id in fetched) return "{}"
    fetched += id
    val row = rows.first { it.id == id }
    val snippet = if (url.contains("format=metadata")) "" else row.snippet
    return """{"id":"${row.id}","internalDate":"${row.internalDateMillis}","snippet":"$snippet","payload":{"headers":[{"name":"From","value":"${row.sender}"},{"name":"Subject","value":"${row.subject}"}]}}"""
  }
}
