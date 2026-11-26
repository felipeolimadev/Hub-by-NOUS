package com.nous.hub.data.log

/**
 * Scrubs credentials and personal identifiers before anything reaches the ring buffer or disk.
 *
 * The app log must never carry Hugging Face tokens, OAuth bearer tokens, Google access tokens
 * or e-mail addresses. Prompts, model responses and mail bodies are excluded by policy at the
 * call sites (metadata only) and, as a second line of defence, by
 * [AppLog.event]'s blocked-key list.
 */
object LogRedaction {

  private val HF_TOKEN = Regex("hf_[A-Za-z0-9]{10,}")
  private val GOOGLE_OAUTH = Regex("ya29\\.[A-Za-z0-9._-]{10,}")
  private val BEARER = Regex("(?i)bearer\\s+[A-Za-z0-9._~+/=-]{8,}")
  private val AUTHORIZATION = Regex("(?i)(authorization\\s*[:=]\\s*)(?:bearer\\s+)?\\S+")
  private val EMAIL = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
  private val SECRET_QUERY = Regex(
    "(?i)([?&](?:access_token|token|api_key|apikey|client_secret|secret|password)=)[^&\\s]+",
  )

  fun apply(text: String): String {
    if (text.isEmpty()) return text
    var output = text
    output = BEARER.replace(output, "Bearer [REDACTED]")
    output = AUTHORIZATION.replace(output) { match -> "${match.groupValues[1]}[REDACTED]" }
    output = HF_TOKEN.replace(output, "[REDACTED_HF_TOKEN]")
    output = GOOGLE_OAUTH.replace(output, "[REDACTED_GOOGLE_TOKEN]")
    output = SECRET_QUERY.replace(output) { match -> "${match.groupValues[1]}[REDACTED]" }
    output = EMAIL.replace(output, "[REDACTED_EMAIL]")
    return output
  }
}

/** Redacts credentials and e-mail addresses from [text]; safe for empty input. */
fun redact(text: String): String = LogRedaction.apply(text)
