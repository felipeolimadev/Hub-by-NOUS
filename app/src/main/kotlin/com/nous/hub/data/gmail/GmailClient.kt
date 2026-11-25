package com.nous.hub.data.gmail

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.coroutines.coroutineContext

const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"

data class GmailMessage(
  val id: String,
  val internalDateMillis: Long,
  val sender: String,
  val subject: String,
  val snippet: String,
)

data class GmailWindowResult(
  val messages: List<GmailMessage>,
  val windowStartMillis: Long,
  val windowEndMillis: Long,
  val isPartial: Boolean,
  val estimatedTotal: Int,
)

enum class GmailReadMode { SNIPPETS, SUBJECTS_ONLY }

fun interface GmailHttpTransport {
  suspend fun get(url: String, accessToken: String): String
}

/**
 * Fetches only a bounded set of inbox snippets, headers, and internal timestamps.
 * `full` is paired with an API `fields` projection, so message bodies and attachments
 * are not returned over the wire. Gmail data is never logged or persisted here.
 */
class GmailClient(
  private val transport: GmailHttpTransport = UrlConnectionGmailTransport(),
  private val maxMessages: Int = DEFAULT_MAX_MESSAGES,
  private val pageSize: Int = DEFAULT_PAGE_SIZE,
) {
  init {
    require(maxMessages in 1..MAX_ALLOWED_MESSAGES)
    require(pageSize in 1..MAX_PAGE_SIZE)
  }

  suspend fun primaryAccountEmail(accessToken: String): String {
    require(accessToken.isNotBlank())
    val profile = Json.parseToJsonElement(transport.get(GmailApiRequest.profile, accessToken)).jsonObject
    val email = profile["emailAddress"]?.jsonPrimitive?.contentOrNull
      ?.trim()?.lowercase()?.takeIf { it.length <= MAX_ACCOUNT_ID_CHARS && EMAIL_SHAPE.matches(it) }
      ?: throw GmailResponseException("The authorized Gmail account could not be confirmed.")
    return email
  }

  suspend fun fetchRecent(
    accessToken: String,
    nowMillis: Long,
    windowMillis: Long = SEVEN_DAYS_MILLIS,
  ): GmailWindowResult {
    require(accessToken.isNotBlank())
    require(windowMillis in 1..SEVEN_DAYS_MILLIS)
    val start = (nowMillis - windowMillis).coerceAtLeast(0L)
    // Search uses whole epoch seconds. Move its bound back one second and validate the exact
    // millisecond window below to avoid timezone/PST date parsing and boundary loss.
    val queryAfterSeconds = (start / 1_000L - 1L).coerceAtLeast(0L)
    val messages = LinkedHashMap<String, GmailMessage>()
    var pageToken: String? = null
    var estimatedTotal = 0
    var listHasMore = false
    var readMode = GmailReadMode.SNIPPETS
    var scanned = 0
    val maxScanned = maxMessages * 2
    var reachedOlderThanWindow = false

    while (messages.size < maxMessages && scanned < maxScanned && !reachedOlderThanWindow) {
      coroutineContext.ensureActive()
      val page = try {
        parseObject(transport.get(
          if (readMode == GmailReadMode.SNIPPETS) GmailApiRequest.inboxPage(queryAfterSeconds, pageSize, pageToken)
          else GmailApiRequest.inboxPageMetadata(pageSize, pageToken),
          accessToken,
        ))
      } catch (failure: GmailApiException) {
        // Existing gmail.metadata grants cannot use `q`. Retry a valid metadata-only
        // inbox listing (no snippets) rather than leaving the card stuck at a generic error.
        if (readMode == GmailReadMode.SNIPPETS &&
          (failure.statusCode == 400 || failure.statusCode == 403 && failure.reason.equals("insufficientPermissions", true))) {
          readMode = GmailReadMode.SUBJECTS_ONLY
          pageToken = null
          continue
        }
        throw failure
      }
      estimatedTotal = maxOf(estimatedTotal, page.intValue("resultSizeEstimate"))
      val rows = page.arrayValue("messages")
      for (row in rows) {
        coroutineContext.ensureActive()
        if (messages.size >= maxMessages || scanned >= maxScanned) {
          listHasMore = true
          break
        }
        val id = row.objectOrNull()?.stringValue("id")?.takeIf(GMAIL_ID_SHAPE::matches) ?: continue
        if (id in messages) continue
        scanned++
        val detail = parseObject(transport.get(
          if (readMode == GmailReadMode.SNIPPETS) GmailApiRequest.messageSnippet(id)
          else GmailApiRequest.messageMetadata(id),
          accessToken,
        ))
        val internalDate = detail.longValue("internalDate") ?: continue
        if (internalDate < start) {
          if (readMode == GmailReadMode.SUBJECTS_ONLY) reachedOlderThanWindow = true
          continue
        }
        if (internalDate > nowMillis) continue
        val headers = detail.objectValue("payload")?.arrayValue("headers").orEmpty()
        fun header(name: String) = headers.firstNotNullOfOrNull { item ->
          val header = item.objectOrNull() ?: return@firstNotNullOfOrNull null
          if (header.stringValue("name").equals(name, ignoreCase = true)) header.stringValue("value") else null
        }.orEmpty()
        messages[id] = GmailMessage(
          id = id,
          internalDateMillis = internalDate,
          sender = header("From").cleanGmailText(MAX_HEADER_CHARS).cleanGmailSender(),
          subject = header("Subject").cleanGmailText(MAX_HEADER_CHARS).ifBlank { "(No subject)" },
          snippet = if (readMode == GmailReadMode.SNIPPETS) (detail.stringValue("snippet") ?: "").cleanGmailText(MAX_SNIPPET_CHARS) else "",
        )
        yield()
      }

      val next = page.stringValue("nextPageToken")?.takeIf(String::isNotBlank)
      if (next == null || reachedOlderThanWindow) break
      if (messages.size >= maxMessages) {
        listHasMore = true
        break
      }
      pageToken = next
    }

    val result = messages.values.sortedByDescending(GmailMessage::internalDateMillis)
    val partial = listHasMore || (estimatedTotal > result.size && !reachedOlderThanWindow) ||
      scanned >= maxScanned && !reachedOlderThanWindow
    return GmailWindowResult(result, start, nowMillis, partial, estimatedTotal)
  }

  private fun parseObject(raw: String): JsonObject = try {
    Json.parseToJsonElement(raw).jsonObject
  } catch (_: Exception) {
    throw GmailResponseException("Gmail returned an unreadable response.")
  }

  companion object {
    const val DEFAULT_MAX_MESSAGES = 40
    const val MAX_ALLOWED_MESSAGES = 80
    const val DEFAULT_PAGE_SIZE = 20
    const val MAX_PAGE_SIZE = 100
    const val SEVEN_DAYS_MILLIS = 7L * 24 * 60 * 60 * 1_000
    const val MAX_SNIPPET_CHARS = 600
    const val MAX_HEADER_CHARS = 300
    const val MAX_ACCOUNT_ID_CHARS = 254
    private val EMAIL_SHAPE = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val GMAIL_ID_SHAPE = Regex("[A-Za-z0-9_-]{1,200}")
  }
}

object GmailApiRequest {
  const val profile = "https://gmail.googleapis.com/gmail/v1/users/me/profile?fields=emailAddress"

  fun inboxPage(afterEpochSeconds: Long, pageSize: Int, pageToken: String? = null): String {
    require(afterEpochSeconds >= 0)
    require(pageSize in 1..GmailClient.MAX_PAGE_SIZE)
    val query = "in:inbox after:$afterEpochSeconds"
    return buildString {
      append("https://gmail.googleapis.com/gmail/v1/users/me/messages?q=")
      append(query.urlEncode())
      append("&maxResults=")
      append(pageSize)
      pageToken?.takeIf(String::isNotBlank)?.let { append("&pageToken=").append(it.urlEncode()) }
      append("&fields=messages(id),nextPageToken,resultSizeEstimate")
    }
  }

  fun messageSnippet(id: String): String {
    require(id.matches(Regex("[A-Za-z0-9_-]{1,200}"))) { "Invalid Gmail message id" }
    return "https://gmail.googleapis.com/gmail/v1/users/me/messages/$id" +
      "?format=full&fields=id,snippet,internalDate,payload/headers(name,value)"
  }

  fun inboxPageMetadata(pageSize: Int, pageToken: String? = null): String {
    require(pageSize in 1..GmailClient.MAX_PAGE_SIZE)
    return buildString {
      append("https://gmail.googleapis.com/gmail/v1/users/me/messages?labelIds=INBOX&maxResults=")
      append(pageSize)
      pageToken?.takeIf(String::isNotBlank)?.let { append("&pageToken=").append(it.urlEncode()) }
      append("&fields=messages(id),nextPageToken,resultSizeEstimate")
    }
  }

  fun messageMetadata(id: String): String {
    require(id.matches(Regex("[A-Za-z0-9_-]{1,200}"))) { "Invalid Gmail message id" }
    return "https://gmail.googleapis.com/gmail/v1/users/me/messages/$id" +
      "?format=metadata&metadataHeaders=From&metadataHeaders=Subject&fields=id,internalDate,payload/headers(name,value)"
  }

  private fun String.urlEncode(): String = URLEncoder.encode(this, StandardCharsets.UTF_8.name())
}

/** Plain text only: normalize controls/whitespace and cap untrusted source lengths. */
fun String.cleanGmailText(maxChars: Int): String =
  replace(Regex("<[^>]{0,500}>"), " ")
    .replace(Regex("[\\p{Cc}\\p{Cf}&&[^\\n\\t]]"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()
    .take(maxChars)

fun String.cleanGmailSender(): String =
  replace(Regex("<[^>]*>"), "").trim().removeSurrounding("\"").take(GmailClient.MAX_HEADER_CHARS)

class GmailApiException(val statusCode: Int, val reason: String? = null) : Exception("Gmail request failed ($statusCode)")
class GmailResponseException(message: String) : Exception(message)

private class UrlConnectionGmailTransport : GmailHttpTransport {
  override suspend fun get(url: String, accessToken: String): String = withContext(Dispatchers.IO) {
    coroutineContext.ensureActive()
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.requestMethod = "GET"
      connection.instanceFollowRedirects = false
      connection.connectTimeout = 8_000
      connection.readTimeout = 8_000
      connection.setRequestProperty("Authorization", "Bearer $accessToken")
      connection.setRequestProperty("Accept", "application/json")
      val code = connection.responseCode
      if (code !in 200..299) {
        val reason = runCatching {
          connection.errorStream?.bufferedReader()?.use { reader ->
            val body = readBounded(reader, MAX_ERROR_CHARS)
            val root = Json.parseToJsonElement(body).jsonObject
            val error = root["error"]?.jsonObject
            error?.get("errors")?.jsonArray?.firstOrNull()?.jsonObject?.get("reason")?.jsonPrimitive?.contentOrNull
              ?: error?.get("status")?.jsonPrimitive?.contentOrNull
          }
        }.getOrNull()
        throw GmailApiException(code, reason)
      }
      if (connection.contentLengthLong > MAX_RESPONSE_CHARS) {
        throw GmailResponseException("Gmail response exceeded its size limit.")
      }
      connection.inputStream.bufferedReader().use { reader ->
        val output = StringBuilder()
        val buffer = CharArray(4_096)
        while (true) {
          coroutineContext.ensureActive()
          val count = reader.read(buffer)
          if (count < 0) break
          if (output.length + count > MAX_RESPONSE_CHARS) {
            throw GmailResponseException("Gmail response exceeded its size limit.")
          }
          output.append(buffer, 0, count)
        }
        output.toString()
      }
    } finally {
      connection.disconnect()
    }
  }

  private companion object {
    const val MAX_RESPONSE_CHARS = 64_000
    const val MAX_ERROR_CHARS = 8_192
  }
}

private fun readBounded(reader: java.io.Reader, maxChars: Int): String {
  val buffer = CharArray(1_024)
  val output = StringBuilder()
  while (output.length < maxChars) {
    val count = reader.read(buffer, 0, minOf(buffer.size, maxChars - output.length))
    if (count < 0) break
    output.append(buffer, 0, count)
  }
  return output.toString()
}

private fun JsonObject.stringValue(key: String): String? =
  (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull

private fun JsonObject.intValue(key: String): Int = stringValue(key)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
private fun JsonObject.longValue(key: String): Long? = stringValue(key)?.toLongOrNull()?.takeIf { it >= 0L }
private fun JsonObject.objectValue(key: String): JsonObject? = (this[key] as? JsonObject)
private fun JsonObject.arrayValue(key: String): List<kotlinx.serialization.json.JsonElement> =
  (this[key] as? JsonArray)?.toList().orEmpty()
private fun kotlinx.serialization.json.JsonElement.objectOrNull(): JsonObject? = this as? JsonObject
