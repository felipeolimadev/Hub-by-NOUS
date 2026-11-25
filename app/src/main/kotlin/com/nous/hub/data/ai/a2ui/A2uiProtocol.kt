package com.nous.hub.data.ai.a2ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

const val A2UI_ROOT_COMPONENT_ID = "root"

/** Immutable, validated subset of an A2UI v1.0 surface supported by NOUS Chat. */
data class A2uiSurfaceState(
  val surfaceId: String,
  val rootComponentId: String = A2UI_ROOT_COMPONENT_ID,
  val components: Map<String, A2uiComponent> = emptyMap(),
  val dataModel: JsonElement = JsonObject(emptyMap()),
)

/** [properties] preserves A2UI property names while excluding structural id/component keys. */
data class A2uiComponent(
  val id: String,
  val type: String,
  val properties: JsonObject,
)

/** Resolved event data sent by the native renderer back to the local model. */
data class A2uiAction(
  val surfaceId: String,
  val componentId: String,
  val name: String,
  val userMessage: String? = null,
  val context: JsonObject = JsonObject(emptyMap()),
)

sealed interface A2uiStreamEvent {
  data class PlainText(val text: String) : A2uiStreamEvent
  data class SurfaceUpdated(val surface: A2uiSurfaceState) : A2uiStreamEvent
  data class SurfaceDeleted(val surfaceId: String) : A2uiStreamEvent
  data class Rejected(val reason: String) : A2uiStreamEvent
}

/**
 * Decodes one A2UI v1.0 JSONL stream. It intentionally supports a bounded,
 * non-executable subset: no remote function calls, renderer functions, or dynamic
 * function evaluation are accepted.
 */
class A2uiStreamDecoder(
  private val maxLineChars: Int = MAX_LINE_CHARS,
  private val maxComponents: Int = MAX_COMPONENTS,
  initialSurface: A2uiSurfaceState? = null,
) {
  private val json = Json { isLenient = false; ignoreUnknownKeys = true }
  private val lineBuffer = StringBuilder()
  private val components = linkedMapOf<String, A2uiComponent>().apply {
    putAll(initialSurface?.components.orEmpty())
  }
  private var activeSurfaceId: String? = initialSurface?.surfaceId
  private var dataModel: JsonElement = initialSurface?.dataModel ?: JsonObject(emptyMap())
  private var protocolDetected = false
  private var rejected = false
  private var insideFence = false

  fun append(chunk: String): List<A2uiStreamEvent> {
    if (rejected || chunk.isEmpty()) return emptyList()
    val events = mutableListOf<A2uiStreamEvent>()
    chunk.forEach { character ->
      if (character == '\n') {
        processLine(lineBuffer.toString().trimEnd('\r'), events)
        lineBuffer.clear()
      } else if (lineBuffer.length < maxLineChars) {
        lineBuffer.append(character)
      } else {
        lineBuffer.append(character)
        reject("A2UI message exceeded the ${maxLineChars}-character line limit.", events)
      }
    }
    return events
  }

  fun finish(): List<A2uiStreamEvent> {
    if (rejected) return emptyList()
    val events = mutableListOf<A2uiStreamEvent>()
    if (lineBuffer.isNotEmpty()) {
      processLine(lineBuffer.toString().trimEnd('\r'), events)
      lineBuffer.clear()
    }
    if (protocolDetected && !rejected && activeSurfaceId != null && ROOT_COMPONENT_ID !in components) {
      reject("A2UI surface is missing its required root component.", events)
    }
    return events
  }

  val isProtocolDetected: Boolean get() = protocolDetected

  private fun processLine(rawLine: String, events: MutableList<A2uiStreamEvent>) {
    val line = rawLine.trim()
    if (line.isEmpty()) return
    if (line.startsWith("```") && line.length <= 16) {
      insideFence = !insideFence
      return
    }
    if (insideFence && line == "```") {
      insideFence = false
      return
    }

    val root = try {
      json.parseToJsonElement(line) as? JsonObject
    } catch (_: Exception) {
      null
    }
    if (root == null) {
      if (protocolDetected) reject("A2UI JSONL contains an invalid JSON message.", events)
      else events += A2uiStreamEvent.PlainText(rawLine + "\n")
      return
    }

    val messageKey = MESSAGE_KEYS.singleOrNull { root.containsKey(it) }
    if (messageKey == null) {
      val looksLikeA2ui = root["version"] != null || MESSAGE_KEYS.any(root::containsKey)
      if (protocolDetected || looksLikeA2ui) reject("Unsupported or malformed A2UI v1.0 message envelope.", events)
      else events += A2uiStreamEvent.PlainText(rawLine + "\n")
      return
    }
    protocolDetected = true
    if (root["version"]?.let { version -> (version as? JsonPrimitive)?.takeIf { it.isString }?.content } != A2UI_VERSION) {
      reject("Only A2UI protocol version 1.0 is supported.", events)
      return
    }
    if (root.keys.any { it != "version" && it != messageKey }) {
      reject("A2UI messages must contain exactly one protocol envelope.", events)
      return
    }

    val payload = root[messageKey] as? JsonObject
    if (payload == null) {
      reject("A2UI $messageKey payload must be an object.", events)
      return
    }
    try {
      when (messageKey) {
        "createSurface" -> createSurface(payload, events)
        "updateComponents" -> updateComponents(payload, events)
        "updateDataModel" -> updateDataModel(payload, events)
        "deleteSurface" -> deleteSurface(payload, events)
        else -> reject("A2UI message $messageKey is not in the NOUS safe subset.", events)
      }
    } catch (error: A2uiValidationException) {
      reject(error.message ?: "A2UI message failed validation.", events)
    } catch (error: IllegalArgumentException) {
      reject(error.message ?: "A2UI message failed validation.", events)
    }
  }

  private fun createSurface(payload: JsonObject, events: MutableList<A2uiStreamEvent>) {
    val surfaceId = payload.requiredString("surfaceId").also(::requireIdentifier)
    if (surfaceId == activeSurfaceId) {
      throw A2uiValidationException("A2UI surface IDs must be unique within the response stream.")
    }
    activeSurfaceId = surfaceId
    components.clear()
    dataModel = payload["dataModel"] ?: JsonObject(emptyMap())
    validateDataModel(dataModel)
    payload["components"]?.let(::mergeComponents)
    publish(events)
  }

  private fun updateComponents(payload: JsonObject, events: MutableList<A2uiStreamEvent>) {
    requireActiveSurface(payload.requiredString("surfaceId"))
    payload["components"]?.let(::mergeComponents)
      ?: throw A2uiValidationException("updateComponents requires a components array.")
    publish(events)
  }

  private fun updateDataModel(payload: JsonObject, events: MutableList<A2uiStreamEvent>) {
    requireActiveSurface(payload.requiredString("surfaceId"))
    val value = payload["value"] ?: throw A2uiValidationException("updateDataModel requires value.")
    val path = (payload["path"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: "/"
    dataModel = updateJsonPointer(dataModel, path, value)
    validateDataModel(dataModel)
    publish(events)
  }

  private fun deleteSurface(payload: JsonObject, events: MutableList<A2uiStreamEvent>) {
    val surfaceId = payload.requiredString("surfaceId")
    requireActiveSurface(surfaceId)
    activeSurfaceId = null
    components.clear()
    dataModel = JsonObject(emptyMap())
    events += A2uiStreamEvent.SurfaceDeleted(surfaceId)
  }

  private fun mergeComponents(value: JsonElement) {
    val items = value as? JsonArray ?: throw A2uiValidationException("components must be an array.")
    if (items.size > maxComponents) throw A2uiValidationException("A2UI may define at most $maxComponents components per update.")
    val staged = items.map { item -> parseComponent(item as? JsonObject ?: throw A2uiValidationException("Every component must be an object.")) }
    if (staged.map(A2uiComponent::id).toSet().size != staged.size) {
      throw A2uiValidationException("Component IDs must be unique within each update.")
    }
    staged.forEach { component -> components[component.id] = component }
    if (components.size > maxComponents) throw A2uiValidationException("A2UI surface exceeds the $maxComponents-component limit.")
    validateComponentTree()
  }

  private fun parseComponent(component: JsonObject): A2uiComponent {
    val id = component.requiredString("id").also(::requireIdentifier)
    val type = component.requiredString("component")
    if (type !in SUPPORTED_COMPONENTS) throw A2uiValidationException("Component '$type' is not supported by NOUS Chat.")
    if (component.keys.any { it.startsWith("@") && it !in ALLOWED_COMPONENT_META }) {
      throw A2uiValidationException("Unsupported executable or extension component metadata.")
    }
    if (component.containsKey("action")) validateAction(component["action"])
    component.forEach { (key, value) ->
      if (key !in STRUCTURAL_COMPONENT_KEYS) validateSafeExpressions(value)
    }
    component["children"]?.let(::validateChildren)
    component["child"]?.let {
      if ((it as? JsonPrimitive)?.isString != true) throw A2uiValidationException("child must be a component ID string.")
    }
    val properties = JsonObject(component.filterKeys { it !in STRUCTURAL_COMPONENT_KEYS })
    return A2uiComponent(id, type, properties)
  }

  private fun validateAction(value: JsonElement?) {
    val action = value as? JsonObject ?: throw A2uiValidationException("Only action.event is supported.")
    if (action.keys != setOf("event")) throw A2uiValidationException("Only agent event actions are supported; renderer functions are disabled.")
    val event = action["event"] as? JsonObject ?: throw A2uiValidationException("action.event must be an object.")
    event.requiredString("name").also { if (it.length > MAX_IDENTIFIER_LENGTH) throw A2uiValidationException("Action name is too long.") }
    event["context"]?.let {
      if (it !is JsonObject) throw A2uiValidationException("Action context must be an object.")
      validateActionContext(it)
    }
    event["userMessage"]?.let {
      if ((it as? JsonPrimitive)?.isString != true) throw A2uiValidationException("Action userMessage must be a string.")
    }
  }

  private fun validateActionContext(context: JsonObject) {
    if (context.size > MAX_CONTEXT_FIELDS) throw A2uiValidationException("Action context has too many fields.")
    context.values.forEach { value ->
      if (value is JsonObject && (value.keys != setOf("@path") || (value["@path"] as? JsonPrimitive)?.isString != true)) {
        throw A2uiValidationException("Action context may contain literals or simple @path bindings only.")
      }
      if (value is JsonArray || (value is JsonObject && value.keys != setOf("@path"))) {
        throw A2uiValidationException("Action context supports scalar values and simple @path bindings only.")
      }
    }
  }

  private fun validateSafeExpressions(value: JsonElement) {
    when (value) {
      is JsonObject -> {
        if ("@call" in value) throw A2uiValidationException("Dynamic function calls are disabled in NOUS Chat.")
        if (value.keys.any { it.startsWith("@") && it != "@path" && it !in ALLOWED_COMPONENT_META }) {
          throw A2uiValidationException("Only simple @path bindings are supported.")
        }
        if ("@path" in value && (value.keys != setOf("@path") || (value["@path"] as? JsonPrimitive)?.isString != true)) {
          throw A2uiValidationException("Data bindings must use a single @path string.")
        }
        value.values.forEach(::validateSafeExpressions)
      }
      is JsonArray -> value.forEach(::validateSafeExpressions)
      else -> Unit
    }
  }

  private fun validateChildren(value: JsonElement) {
    val childIds = value as? JsonArray ?: throw A2uiValidationException("Dynamic list templates are not supported; children must be an ID array.")
    if (childIds.size > MAX_CHILDREN) throw A2uiValidationException("A component may have at most $MAX_CHILDREN children.")
    childIds.forEach { child ->
      if ((child as? JsonPrimitive)?.isString != true) throw A2uiValidationException("Child references must be strings.")
    }
  }

  private fun validateComponentTree() {
    val visiting = mutableSetOf<String>()
    val visited = mutableSetOf<String>()
    fun visit(id: String, depth: Int) {
      if (depth > MAX_TREE_DEPTH) throw A2uiValidationException("A2UI component tree exceeds the maximum depth.")
      if (id in visiting) throw A2uiValidationException("A2UI component references contain a cycle.")
      if (!visited.add(id)) return
      val node = components[id] ?: return // Progressive component delivery may reference a not-yet-arrived node.
      visiting += id
      node.childReferences().forEach { child -> visit(child, depth + 1) }
      visiting -= id
    }
    visit(ROOT_COMPONENT_ID, 0)
  }

  private fun publish(events: MutableList<A2uiStreamEvent>) {
    val surfaceId = activeSurfaceId ?: return
    events += A2uiStreamEvent.SurfaceUpdated(
      A2uiSurfaceState(surfaceId = surfaceId, components = components.toMap(), dataModel = dataModel),
    )
  }

  private fun requireActiveSurface(surfaceId: String) {
    if (activeSurfaceId == null || surfaceId != activeSurfaceId) {
      throw A2uiValidationException("A2UI update targets a surface that has not been created.")
    }
  }

  private fun reject(reason: String, events: MutableList<A2uiStreamEvent>) {
    rejected = true
    lineBuffer.clear()
    events += A2uiStreamEvent.Rejected(reason)
  }

  private fun validateDataModel(value: JsonElement) {
    if (value !is JsonObject) throw A2uiValidationException("Surface dataModel must be a JSON object.")
    if (value.toString().length > MAX_DATA_MODEL_CHARS) throw A2uiValidationException("A2UI data model is too large.")
    validateSafeExpressions(value)
  }

  private fun JsonObject.requiredString(name: String): String =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf(String::isNotBlank)
      ?: throw A2uiValidationException("A2UI field '$name' must be a non-empty string.")

  private fun requireIdentifier(value: String) {
    if (value.length > MAX_IDENTIFIER_LENGTH || !IDENTIFIER.matches(value)) {
      throw A2uiValidationException("A2UI identifiers must use 1–64 safe ASCII characters.")
    }
  }

  private class A2uiValidationException(message: String) : IllegalArgumentException(message)

  private companion object {
    val MESSAGE_KEYS = setOf("createSurface", "updateComponents", "updateDataModel", "deleteSurface", "callRendererFunction", "agentFunctionResponse")
    val SUPPORTED_COMPONENTS = setOf("Text", "Row", "Column", "Card", "Button", "CheckBox", "TextField", "Divider")
    val STRUCTURAL_COMPONENT_KEYS = setOf("id", "component")
    val ALLOWED_COMPONENT_META = setOf("@accessibility", "@metadata", "@catalogId")
    val IDENTIFIER = Regex("[A-Za-z0-9_.:-]{1,64}")
    const val A2UI_VERSION = "1.0"
    const val ROOT_COMPONENT_ID = A2UI_ROOT_COMPONENT_ID
    const val MAX_LINE_CHARS = 16_384
    const val MAX_DATA_MODEL_CHARS = 32_768
    const val MAX_COMPONENTS = 64
    const val MAX_CHILDREN = 32
    const val MAX_CONTEXT_FIELDS = 32
    const val MAX_IDENTIFIER_LENGTH = 64
    const val MAX_TREE_DEPTH = 16
  }
}

private fun A2uiComponent.childReferences(): List<String> = buildList {
  (properties["child"] as? JsonPrimitive)?.contentOrNull?.let(::add)
  (properties["children"] as? JsonArray)?.mapNotNullTo(this) { (it as? JsonPrimitive)?.contentOrNull }
}

/** Applies one absolute JSON Pointer update using immutable JSON nodes. */
fun updateJsonPointer(root: JsonElement, path: String, value: JsonElement): JsonElement {
    if (path.isEmpty() || path == "/") return value
  require(path.startsWith('/')) { "A2UI data paths must be absolute JSON Pointers." }
  val segments = path.drop(1).split('/').map { segment ->
    require(!Regex("~(?![01])").containsMatchIn(segment)) { "Invalid JSON Pointer escape." }
    segment.replace("~1", "/").replace("~0", "~")
  }
  require(segments.size <= 16) { "JSON Pointer is too deep." }
  fun update(node: JsonElement, index: Int): JsonElement {
    if (index == segments.size) return value
    val segment = segments[index]
    return when (node) {
      is JsonObject -> {
        require(segment.isNotEmpty()) { "JSON object paths require a property name." }
        val updated = node.toMutableMap()
        updated[segment] = update(node[segment] ?: JsonObject(emptyMap()), index + 1)
        JsonObject(updated)
      }
      is JsonArray -> {
        val itemIndex = segment.toIntOrNull()
        require(itemIndex != null && itemIndex in node.indices) { "JSON array paths require an existing index." }
        JsonArray(node.mapIndexed { item, child -> if (item == itemIndex) update(child, index + 1) else child })
      }
      else -> throw IllegalArgumentException("JSON Pointer traverses a scalar value.")
    }
  }
  return update(root, 0)
}

/** Encodes a renderer action as a standard A2UI v1.0 renderer-to-agent message. */
fun A2uiAction.toProtocolMessage(timestamp: String): JsonObject = buildJsonObject {
  put("version", "1.0")
  put("action", buildJsonObject {
    put("name", name)
    put("surfaceId", surfaceId)
    put("sourceComponentId", componentId)
    put("timestamp", timestamp)
    userMessage?.let { put("userMessage", it) }
    put("context", context)
  })
}
