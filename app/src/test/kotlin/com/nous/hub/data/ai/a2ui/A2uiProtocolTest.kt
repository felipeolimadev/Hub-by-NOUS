package com.nous.hub.data.ai.a2ui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A2uiProtocolTest {
  @Test
  fun `decodes v1 create update and delete messages across token boundaries`() {
    val decoder = A2uiStreamDecoder()
    val create = """{"version":"1.0","createSurface":{"surfaceId":"main","dataModel":{"name":"Ada"},"components":[{"id":"root","component":"Column","children":["title"]},{"id":"title","component":"Text","text":{"@path":"/name"}}]}}"""
    val first = decoder.append(create.substring(0, 44))
    val second = decoder.append(create.substring(44) + "\n")
    assertTrue(first.isEmpty())
    val created = second.filterIsInstance<A2uiStreamEvent.SurfaceUpdated>().single().surface
    assertEquals("main", created.surfaceId)
    assertEquals("Column", created.components.getValue("root").type)
    assertEquals(JsonPrimitive("Ada"), created.dataModel.jsonObject.getValue("name"))

    val update = """{"version":"1.0","updateDataModel":{"surfaceId":"main","path":"/name","value":"Grace"}}""" + "\n"
    val updated = decoder.append(update).filterIsInstance<A2uiStreamEvent.SurfaceUpdated>().single().surface
    assertEquals(JsonPrimitive("Grace"), updated.dataModel.jsonObject.getValue("name"))

    val deleted = decoder.append("""{"version":"1.0","deleteSurface":{"surfaceId":"main"}}""" + "\n")
    assertEquals(A2uiStreamEvent.SurfaceDeleted("main"), deleted.single())
    assertTrue(decoder.finish().isEmpty())
  }

  @Test
  fun `preserves ordinary prose and rejects executable or unsupported components`() {
    val prose = A2uiStreamDecoder()
    assertEquals(listOf(A2uiStreamEvent.PlainText("A resposta normal.\n")), prose.append("A resposta normal.\n"))
    assertFalse(prose.isProtocolDetected)

    val unsafe = A2uiStreamDecoder()
    val events = unsafe.append(
      """{"version":"1.0","createSurface":{"surfaceId":"s","components":[{"id":"root","component":"Text","text":{"@call":"openUrl","args":{"url":"https://example.com"}}}]}}""" + "\n",
    )
    assertEquals("Dynamic function calls are disabled in NOUS Chat.", events.filterIsInstance<A2uiStreamEvent.Rejected>().single().reason)

    val unsupported = A2uiStreamDecoder().append(
      """{"version":"1.0","createSurface":{"surfaceId":"s","components":[{"id":"root","component":"Image","url":"https://example.com"}]}}""" + "\n",
    )
    assertTrue(unsupported.single() is A2uiStreamEvent.Rejected)
  }

  @Test
  fun `data model pointer updates escape keys and validate paths`() {
    val original = buildJsonObject { put("profile", buildJsonObject { put("name", "A") }) }
    val updated = updateJsonPointer(original, "/profile/name", JsonPrimitive("B"))
    assertEquals("B", updated.jsonObject.getValue("profile").jsonObject.getValue("name").jsonPrimitive.content)
    val escaped = updateJsonPointer(original, "/profile/first~1last", JsonPrimitive("Ada"))
    assertEquals("Ada", escaped.jsonObject.getValue("profile").jsonObject.getValue("first/last").jsonPrimitive.content)
    val nested = updateJsonPointer(JsonObject(emptyMap()), "/form/value", JsonPrimitive("text"))
    assertEquals("text", nested.jsonObject.getValue("form").jsonObject.getValue("value").jsonPrimitive.content)
  }

  @Test
  fun `action serializes as v1 renderer to agent envelope`() {
    val action = A2uiAction(
      surfaceId = "main",
      componentId = "submit",
      name = "submit_form",
      userMessage = "Enviado",
      context = buildJsonObject { put("email", "ada@example.test") },
    )
    val protocol = action.toProtocolMessage("2026-11-23T12:00:00Z")
    assertEquals("1.0", protocol.getValue("version").jsonPrimitive.content)
    val actionJson = protocol.getValue("action").jsonObject
    assertEquals("submit", actionJson.getValue("sourceComponentId").jsonPrimitive.content)
    assertEquals("submit_form", actionJson.getValue("name").jsonPrimitive.content)
    assertEquals("ada@example.test", actionJson.getValue("context").jsonObject.getValue("email").jsonPrimitive.content)
  }

  @Test
  fun `renderer event continuation may update the existing surface`() {
    val existing = A2uiSurfaceState(
      surfaceId = "main",
      components = mapOf("root" to A2uiComponent("root", "Text", JsonObject(mapOf("text" to JsonPrimitive("Before"))))),
    )
    val decoder = A2uiStreamDecoder(initialSurface = existing)
    val update = """{"version":"1.0","updateComponents":{"surfaceId":"main","components":[{"id":"root","component":"Text","text":"After"}]}}"""
    val surface = decoder.append(update + "\n").filterIsInstance<A2uiStreamEvent.SurfaceUpdated>().single().surface
    assertEquals("After", surface.components.getValue("root").properties.getValue("text").jsonPrimitive.content)
  }

  @Test
  fun `explicit and natural interface intents select protocol without affecting ordinary chat`() {
    assertTrue(A2uiPrompt.isUiRequest("/ui crie uma tela de tarefas"))
    assertTrue(A2uiPrompt.isUiRequest("Crie um formulário para cadastrar contatos"))
    assertFalse(A2uiPrompt.isUiRequest("Explique como funciona uma interface de rede"))
    assertFalse(A2uiPrompt.isUiRequest("Quanto é 2 + 2?"))
    assertEquals("crie uma tela de tarefas", A2uiPrompt.visibleRequest("/ui crie uma tela de tarefas"))
  }
}
