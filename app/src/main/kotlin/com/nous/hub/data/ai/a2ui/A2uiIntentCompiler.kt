package com.nous.hub.data.ai.a2ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Compiles a tiny model-authored intent payload into the app's safe A2UI v1.0 catalog. */
object A2uiIntentCompiler {
  private val json = Json { isLenient = false }

  fun compile(userRequest: String, modelOutput: String, surfaceId: String): A2uiSurfaceState {
    val specification = parseSpecification(modelOutput)
    val title = safeText(specification?.get("title")?.stringOrNull())
      .ifBlank { fallbackTitle(userRequest) }
    val modelItems = (specification?.get("items") as? JsonArray)
      ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { primitive -> primitive.isString }?.content }
      .orEmpty()
    val items = (modelItems.ifEmpty { listOf(fallbackItem(userRequest)) })
      .asSequence()
      .map(::safeText)
      .filter(String::isNotBlank)
      .distinct()
      .take(MAX_ITEMS)
      .toList()
      .ifEmpty { listOf("Nova tarefa") }
    val inputPlaceholder = safeText(specification?.get("inputPlaceholder")?.stringOrNull())
      .ifBlank { "Nova tarefa" }
    val buttonLabel = safeText(specification?.get("buttonLabel")?.stringOrNull())
      .ifBlank { "Adicionar" }

    val componentMap = linkedMapOf<String, A2uiComponent>()
    val childIds = buildList {
      add("title")
      items.indices.forEach { add("task_$it") }
      add("new_task")
      add("add_task")
    }
    componentMap[A2UI_ROOT_COMPONENT_ID] = component(
      A2UI_ROOT_COMPONENT_ID,
      "Column",
      buildJsonObject { put("children", JsonArray(childIds.map { JsonPrimitive(it) })) },
    )
    componentMap["title"] = component("title", "Text", buildJsonObject { put("text", title) })
    items.forEachIndexed { index, item ->
      componentMap["task_$index"] = component(
        "task_$index",
        "CheckBox",
        buildJsonObject {
          put("label", item)
          put("value", buildJsonObject { put("@path", "/checked/$index") })
        },
      )
    }
    componentMap["new_task"] = component(
      "new_task",
      "TextField",
      buildJsonObject {
        put("value", buildJsonObject { put("@path", "/newTask") })
        put("placeholder", inputPlaceholder)
      },
    )
    componentMap["add_task"] = component(
      "add_task",
      "Button",
      buildJsonObject {
        put("label", buttonLabel)
        put("action", buildJsonObject {
          put("event", buildJsonObject {
            put("name", "add_task")
            put("userMessage", "Adicionar tarefa")
            put("context", buildJsonObject {
              put("task", buildJsonObject { put("@path", "/newTask") })
            })
          })
        })
      },
    )

    val data = buildJsonObject {
      put("newTask", "")
      put("checked", buildJsonArray { items.forEach { add(JsonPrimitive(false)) } })
    }
    return A2uiSurfaceState(surfaceId, components = componentMap, dataModel = data)
  }

  private fun parseSpecification(output: String): JsonObject? {
    val starts = output.indices.filter { output[it] == '{' }
    for (start in starts) {
      val end = balancedObjectEnd(output, start) ?: continue
      val candidate = runCatching { json.parseToJsonElement(output.substring(start, end + 1)) as? JsonObject }.getOrNull()
        ?: continue
      if (candidate.keys.any { it in SPEC_KEYS }) return candidate
    }
    return null
  }

  private fun balancedObjectEnd(text: String, start: Int): Int? {
    var depth = 0
    var inString = false
    var escaped = false
    for (index in start until text.length) {
      val char = text[index]
      if (inString) {
        when {
          escaped -> escaped = false
          char == '\\' -> escaped = true
          char == '"' -> inString = false
        }
      } else {
        when (char) {
          '"' -> inString = true
          '{' -> depth++
          '}' -> {
            depth--
            if (depth == 0) return index
          }
        }
      }
    }
    return null
  }

  private fun fallbackTitle(request: String): String {
    val explicit = Regex("(?iu)\\b(?:t[ií]tulo|nome)\\s*[:=]?\\s*[\\\"']?([^,.;\\n\\\"']+)")
      .find(request)?.groupValues?.getOrNull(1)
      ?.let(::safeText)
      ?.takeIf(String::isNotBlank)
    if (explicit != null) return explicit
    return when {
      request.contains("tarefa", ignoreCase = true) -> "Tarefas"
      request.contains("contato", ignoreCase = true) -> "Contatos"
      request.contains("compra", ignoreCase = true) -> "Lista de compras"
      request.contains("evento", ignoreCase = true) -> "Eventos"
      else -> "Minha lista"
    }
  }

  private fun fallbackItem(request: String): String = when {
    request.contains("compra", ignoreCase = true) -> "Adicionar um item à lista"
    request.contains("contato", ignoreCase = true) -> "Adicionar um contato"
    else -> "Adicionar uma tarefa"
  }

  private fun safeText(value: String?): String = value.orEmpty()
    .replace(Regex("[\\p{Cc}\\p{Cf}]+"), " ")
    .replace(Regex("\\s+"), " ")
    .trim()
    .take(MAX_TEXT_CHARS)

  private fun JsonElement?.stringOrNull(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content

  private fun component(id: String, type: String, properties: JsonObject) =
    A2uiComponent(id = id, type = type, properties = properties)

  private val SPEC_KEYS = setOf("title", "items", "inputPlaceholder", "buttonLabel")
  private const val MAX_ITEMS = 4
  private const val MAX_TEXT_CHARS = 100
}
