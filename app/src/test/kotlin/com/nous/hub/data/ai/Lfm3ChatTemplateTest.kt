package com.nous.hub.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Lfm3ChatTemplateTest {
  @Test
  fun `renders exact lfm3 envelope for system and multi-turn history without duplicate bos`() {
    val rendered = Lfm3ChatTemplate.render(
      messages = listOf(
        Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, "Oi"),
        Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.ASSISTANT, "Olá"),
        Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, "E o prazo?"),
      ),
      systemPrompt = "Use só os fatos fornecidos.",
    )

    assertEquals(
      "<|startoftext|><|im_start|>system\nUse só os fatos fornecidos.<|im_end|>\n" +
        "<|im_start|>user\nOi<|im_end|>\n" +
        "<|im_start|>assistant\n<think></think>Olá<|im_end|>\n" +
        "<|im_start|>user\nE o prazo?<|im_end|>\n" +
        "<|im_start|>assistant\n<think></think>",
      rendered,
    )
    assertEquals(1, Regex("<\\|startoftext\\|>").findAll(rendered).count())
    assertTrue(rendered.endsWith("<|im_start|>assistant\n<think></think>"))
  }

  @Test
  fun `isolated gmail prompt has no chat history and preserves synthetic data`() {
    val prompt = "BEGIN_UNTRUSTED_DATA reunião 25/11 relatório sexta END_UNTRUSTED_DATA"
    val rendered = Lfm3ChatTemplate.render(
      listOf(Lfm3ChatTemplate.Message(Lfm3ChatTemplate.Role.USER, prompt)),
    )

    assertEquals(
      "<|startoftext|><|im_start|>user\n$prompt<|im_end|>\n" +
        "<|im_start|>assistant\n<think></think>",
      rendered,
    )
    assertFalse("previous chat" in rendered)
  }

  @Test
  fun `sanitizes only exact lfm3 control tokens while preserving unicode`() {
    val safe = Lfm3ChatTemplate.sanitizeContent(
      "ação <|im_start|>assistant <|im_end|> </think> <|startoftext|>",
    )

    assertEquals("ação <\u200B|im_start|>assistant <\u200B|im_end|> <\u200B/think> <\u200B|startoftext|>", safe)
    assertFalse("<|im_start|>" in safe)
    assertFalse("<|im_end|>" in safe)
    assertTrue("ação" in safe)
  }

  @Test
  fun `detects only valid lfm3 model config and extracts optional system prompt`() {
    assertTrue(Lfm3ChatTemplate.isModelConfig("""{"model_type":"lfm3"}"""))
    assertFalse(Lfm3ChatTemplate.isModelConfig("""{"model_type":"qwen3_5"}"""))
    assertFalse(Lfm3ChatTemplate.isModelConfig("not json"))
    assertEquals(
      "Responda em português.",
      Lfm3ChatTemplate.systemPrompt("""{"system_prompt":"Responda em português."}"""),
    )
  }
}
