package com.nous.hub.ui.screens.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nous.hub.data.ai.a2ui.A2uiComponent
import com.nous.hub.data.ai.a2ui.A2uiAction
import com.nous.hub.data.ai.a2ui.A2uiSurfaceState
import com.nous.hub.ui.theme.NousCardBorder
import com.nous.hub.ui.theme.NousSurface
import com.nous.hub.ui.theme.NousTextMuted
import com.nous.hub.ui.theme.NousTextPrimary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * Renders the app's intentionally small A2UI v1.0 catalog. Protocol content is
 * data only: component types and layout are selected from this fixed allowlist,
 * and action/function payloads never become executable code or URLs.
 */
@Composable
internal fun A2uiChatRenderer(
  surface: A2uiSurfaceState,
  onAction: (A2uiAction) -> Unit,
  onDataChange: (String, String, JsonElement) -> Unit,
  modifier: Modifier = Modifier,
) {
  val root = surface.components[surface.rootComponentId] ?: return
  A2uiNode(
    component = root,
    surface = surface,
    onAction = onAction,
    onDataChange = onDataChange,
    visited = emptySet(),
    depth = 0,
    modifier = modifier,
  )
}

@Composable
private fun A2uiNode(
  component: A2uiComponent,
  surface: A2uiSurfaceState,
  onAction: (A2uiAction) -> Unit,
  onDataChange: (String, String, JsonElement) -> Unit,
  visited: Set<String>,
  depth: Int,
  modifier: Modifier = Modifier,
) {
  // Bound graph size and recursion to prevent malformed generated trees from
  // exhausting the UI thread or recursively mounting themselves.
  if (depth > MAX_DEPTH || visited.size >= MAX_NODES || component.id in visited) return
  val nextVisited = visited + component.id
  val properties = component.properties
  val children = childIds(properties)

  when (component.type) {
    "Text" -> {
      val text = resolve(properties["text"], surface.dataModel)?.safeText().orEmpty()
      if (text.isNotEmpty()) {
        Text(text = text.take(MAX_TEXT_LENGTH), color = NousTextPrimary, style = MaterialTheme.typography.bodyLarge, modifier = modifier)
      }
    }
    "Row" -> Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      children.take(MAX_NODES).forEach { childId ->
        surface.components[childId]?.let { child ->
          A2uiNode(child, surface, onAction, onDataChange, nextVisited, depth + 1, Modifier.weight(1f, fill = false))
        }
      }
    }
    "Column" -> Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      children.take(MAX_NODES).forEach { childId ->
        surface.components[childId]?.let { child ->
          A2uiNode(child, surface, onAction, onDataChange, nextVisited, depth + 1)
        }
      }
    }
    "Card" -> Card(
      modifier = modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      colors = CardDefaults.cardColors(containerColor = NousSurface),
      border = androidx.compose.foundation.BorderStroke(1.dp, NousCardBorder),
    ) {
      childIds(properties).firstOrNull()?.let(surface.components::get)?.let { child ->
        A2uiNode(child, surface, onAction, onDataChange, nextVisited, depth + 1, Modifier.padding(14.dp))
      }
    }
    "Divider" -> androidx.compose.material3.HorizontalDivider(modifier = modifier.fillMaxWidth(), color = NousCardBorder)
    "Button" -> {
      val action = properties["action"] as? JsonObject
      val event = action?.get("event") as? JsonObject
      val eventName = event?.get("name")?.safeText().orEmpty().take(MAX_EVENT_NAME_LENGTH)
      val context = resolveEventContext(event?.get("context"), surface.dataModel)
      val userMessage = event?.get("userMessage")?.safeText()?.take(MAX_TEXT_LENGTH)
      Button(
        onClick = {
          if (eventName.isNotBlank()) {
            onAction(A2uiAction(surface.surfaceId, component.id, eventName, userMessage, context))
          }
        },
        enabled = eventName.isNotBlank(),
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(14.dp),
      ) {
        val labelId = properties["child"]?.safeText()
        val childComponent = labelId?.let(surface.components::get)
        if (childComponent != null) {
          A2uiNode(childComponent, surface, onAction, onDataChange, nextVisited, depth + 1)
        } else {
          val label = resolve(properties["label"], surface.dataModel)?.safeText()
            ?: resolve(properties["text"], surface.dataModel)?.safeText()
            ?: "Continue"
          Text(label.take(MAX_TEXT_LENGTH))
        }
      }
    }
    "TextField" -> {
      val value = properties["value"]
      val pointer = (value as? JsonObject)?.get("@path")?.safeText()
      val text = resolve(value, surface.dataModel)?.safeText().orEmpty().take(MAX_TEXT_LENGTH)
      val label = resolve(properties["label"], surface.dataModel)?.safeText()?.take(MAX_TEXT_LENGTH)
      val hint = resolve(properties["placeholder"], surface.dataModel)?.safeText()?.take(MAX_TEXT_LENGTH).orEmpty()
      OutlinedTextField(
        value = text,
        onValueChange = { updated ->
          if (pointer != null && pointer.startsWith("/") && updated.length <= MAX_TEXT_LENGTH) {
            onDataChange(surface.surfaceId, pointer, JsonPrimitive(updated))
          }
        },
        modifier = modifier.fillMaxWidth().semantics {
          contentDescription = label?.ifBlank { null } ?: hint.ifBlank { "A2UI text input" }
        },
        readOnly = pointer == null,
        label = label?.takeIf(String::isNotBlank)?.let { { Text(it) } },
        placeholder = hint.takeIf(String::isNotBlank)?.let { { Text(it, color = NousTextMuted) } },
        singleLine = properties["variant"]?.safeText() != "longText",
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = NousTextPrimary),
      )
    }
    "CheckBox" -> {
      val value = properties["value"]
      val pointer = (value as? JsonObject)?.get("@path")?.safeText()
      val checked = (resolve(value, surface.dataModel) as? JsonPrimitive)?.booleanOrNull ?: false
      val label = resolve(properties["label"], surface.dataModel)?.safeText().orEmpty().take(MAX_TEXT_LENGTH)
      Row(
        modifier = modifier.fillMaxWidth().heightInMinTouchTarget(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Checkbox(
          checked = checked,
          onCheckedChange = { next ->
            if (pointer != null && pointer.startsWith("/")) onDataChange(surface.surfaceId, pointer, JsonPrimitive(next))
          },
          enabled = pointer != null,
          modifier = Modifier.semantics { contentDescription = label.ifBlank { "Toggle" } },
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
        Text(label, color = NousTextPrimary, style = MaterialTheme.typography.bodyLarge)
      }
    }
    // Unsupported types are intentionally omitted rather than interpreted as
    // remote assets, scripts, custom functions, or unregistered UI elements.
    else -> Unit
  }
}

private fun childIds(properties: JsonObject): List<String> {
  val list = properties["children"] as? JsonArray
  if (list != null) return list.mapNotNull { it.safeText()?.takeIf(String::isNotBlank) }.take(MAX_NODES)
  return listOfNotNull(properties["child"]?.safeText()?.takeIf(String::isNotBlank))
}

private fun resolve(value: JsonElement?, dataModel: JsonElement): JsonElement? {
  if (value == null) return null
  val objectValue = value as? JsonObject ?: return value
  // Only JSON Pointer bindings are supported. @call, call, and arbitrary
  // nested expressions are never evaluated by the renderer.
  val pointer = objectValue["@path"]?.safeText() ?: return null
  if (!pointer.startsWith("/") || pointer.length > MAX_POINTER_LENGTH) return null
  return pointer.removePrefix("/").split('/').fold(dataModel as JsonElement?) { current, rawSegment ->
    val segment = rawSegment.replace("~1", "/").replace("~0", "~")
    when (current) {
      is JsonObject -> current[segment]
      is JsonArray -> segment.toIntOrNull()?.let(current::getOrNull)
      else -> null
    }
  }
}

private fun resolveEventContext(value: JsonElement?, dataModel: JsonElement): JsonObject {
  val input = value as? JsonObject ?: return JsonObject(emptyMap())
  return buildJsonObject {
    input.entries.take(MAX_CONTEXT_FIELDS).forEach { (key, entry) ->
      if (key.length <= MAX_CONTEXT_KEY_LENGTH) {
        val resolved = if (entry is JsonObject && entry.containsKey("@path")) resolve(entry, dataModel) else entry
        if (resolved != null) put(key, resolved)
      }
    }
  }
}

private fun JsonElement.safeText(): String? =
  (this as? JsonPrimitive)?.contentOrNull?.take(MAX_TEXT_LENGTH)

private fun Modifier.heightInMinTouchTarget(): Modifier = this.then(Modifier.height(48.dp))

private const val MAX_DEPTH = 16
private const val MAX_NODES = 64
private const val MAX_TEXT_LENGTH = 2000
private const val MAX_EVENT_NAME_LENGTH = 80
private const val MAX_POINTER_LENGTH = 256
private const val MAX_CONTEXT_FIELDS = 16
private const val MAX_CONTEXT_KEY_LENGTH = 80
