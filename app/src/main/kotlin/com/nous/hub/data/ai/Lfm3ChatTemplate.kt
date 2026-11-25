package com.nous.hub.data.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Minimal LFM3 text template. It avoids the richer Jinja expression set absent in MNN 3.6.2. */
internal object Lfm3ChatTemplate {
  internal data class Message(val role: Role, val content: String)

  internal enum class Role(val wireName: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
  }

  fun isModelConfig(llmConfigText: String): Boolean =
    runCatching {
      Json.parseToJsonElement(llmConfigText).jsonObject["model_type"]?.jsonPrimitive?.contentOrNull == "lfm3"
    }.getOrDefault(false)

  fun systemPrompt(vararg configJsonTexts: String): String = configJsonTexts
    .asSequence()
    .mapNotNull { raw ->
      runCatching {
        Json.parseToJsonElement(raw).jsonObject["system_prompt"]?.jsonPrimitive?.contentOrNull
      }.getOrNull()
    }
    .firstOrNull { it.isNotEmpty() }
    .orEmpty()

  fun render(messages: List<Message>, systemPrompt: String = ""): String = buildString {
    append(BOS)
    if (systemPrompt.isNotEmpty()) appendMessage(Role.SYSTEM, systemPrompt)
    messages.forEach { message -> appendMessage(message.role, message.content) }
    append("<|im_start|>assistant\n<think></think>")
  }

  /** Break only exact control-token spellings from untrusted content; preserve all other Unicode. */
  fun sanitizeContent(content: String): String = CONTROL_TOKENS.fold(content) { safe, token ->
    safe.replace(token, token.replace("<", "<\u200B"))
  }

  private fun StringBuilder.appendMessage(role: Role, rawContent: String) {
    append("<|im_start|>")
    append(role.wireName)
    append('\n')
    if (role == Role.ASSISTANT) append("<think></think>")
    append(sanitizeContent(rawContent))
    append("<|im_end|>\n")
  }

  private const val BOS = "<|startoftext|>"
  private val CONTROL_TOKENS = listOf(
    "<|startoftext|>",
    "<|im_start|>",
    "<|im_sep|>",
    "<|im_end|>",
    "<|fim_prefix|>",
    "<|fim_middle|>",
    "<|fim_suffix|>",
    "<|meta_sep|>",
    "<|meta_start|>",
    "<|ghissue|>",
    "<|ghreview|>",
    "<|ghcode|>",
    "<think>",
    "</think>",
  )
}
