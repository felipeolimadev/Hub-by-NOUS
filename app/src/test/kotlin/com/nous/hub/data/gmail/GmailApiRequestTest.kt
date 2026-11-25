package com.nous.hub.data.gmail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailApiRequestTest {
  @Test fun inboxQueryUsesInboxAndUtcEpochSecondsWithPagination() {
    val url = GmailApiRequest.inboxPage(afterEpochSeconds = 1_800_000_000, pageSize = 20, pageToken = "next/page")
    assertTrue(url.contains("q=in%3Ainbox+after%3A1800000000"))
    assertTrue(url.contains("maxResults=20"))
    assertTrue(url.contains("pageToken=next%2Fpage"))
    assertTrue(GMAIL_READONLY_SCOPE.endsWith("gmail.readonly"))
  }

  @Test fun detailsRequestUsesPartialResponseForSnippetAndSelectedHeadersOnly() {
    val request = GmailApiRequest.messageSnippet("id_123")
    assertTrue(request.contains("format=full"))
    assertTrue(request.contains("fields=id,snippet,internalDate,payload/headers(name,value)"))
    assertFalse(request.contains("fields=*") || request.contains("attachments"))
  }

  @Test fun senderAddressIsReducedToDisplayNameWhenAvailable() {
    assertTrue("Alex Doe <alex@example.com>".cleanGmailSender() == "Alex Doe")
    assertTrue("alex@example.com".cleanGmailSender() == "alex@example.com")
  }

  @Test(expected = IllegalArgumentException::class)
  fun messageIdCannotInjectUrlParameters() {
    GmailApiRequest.messageSnippet("id?format=raw")
  }
}
