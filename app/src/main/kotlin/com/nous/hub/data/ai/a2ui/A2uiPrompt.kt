package com.nous.hub.data.ai.a2ui

/** Prompt adapter for explicit UI requests; ordinary chat stays in plain text. */
object A2uiPrompt {
  private val explicitUiCommand = Regex("(?iu)^\\s*/(?:ui|a2ui)\\b")
  private val uiIntent = Regex(
    "(?iu)\\b(crie|criar|monte|montar|desenhe|desenhar|gere|gerar|construa|construir|" +
      "faça|faca|build|create|design|generate|make)\\b.{0,96}\\b(" +
      "interface|tela|formul[aá]rio|painel|dashboard|card|ui|a2ui)\\b|" +
      "\\b(a2ui|/ui)\\b",
  )

  fun isUiRequest(prompt: String): Boolean = explicitUiCommand.containsMatchIn(prompt) || uiIntent.containsMatchIn(prompt)

  fun visibleRequest(prompt: String): String = prompt.trim().replace(Regex("(?iu)^/(?:ui|a2ui)\\b"), "").trim()

  fun forUiRequest(prompt: String, surfaceId: String): String = buildString {
    append(visibleRequest(prompt))
    append("\n\nReturn exactly one compact JSON object with this schema: {\"title\":string,\"items\":[string],\"inputPlaceholder\":string,\"buttonLabel\":string}. No Markdown, no A2UI envelope, no CSS, no layout code, no extra keys. Use Portuguese. Make the title and up to four short list items match the user's request. If no items are needed, use an empty array. Example: {\"title\":\"Tarefas\",\"items\":[\"Comprar pão\",\"Ligar para Ana\"],\"inputPlaceholder\":\"Nova tarefa\",\"buttonLabel\":\"Adicionar\"}. The app converts this data into a safe native A2UI v1.0 surface. The surface ID is ")
    append(surfaceId)
    append(". Do not answer with prose or fabricated CSS.")
  }

  fun forAction(actionMessage: String, surfaceId: String): String =
    "A2UI renderer event for surface $surfaceId: $actionMessage\n" +
      "Continue this local conversation. If an interface update is useful, return only compact A2UI v1.0 JSONL updateComponents/updateDataModel messages for the existing surfaceId $surfaceId; use only Text, Row, Column, Card, Button, CheckBox, TextField, Divider and no functions or URLs. Otherwise reply with normal text."
}
