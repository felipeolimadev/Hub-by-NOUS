package com.nous.hub.data.ai.a2ui

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A2uiIntentCompilerTest {
  @Test
  fun `compiles model generated list content to bounded safe surface`() {
    val surface = A2uiIntentCompiler.compile(
      userRequest = "crie uma lista de tarefas",
      modelOutput = """{"title":"Meu dia","items":["Comprar pão","Ler"],"inputPlaceholder":"Nova tarefa","buttonLabel":"Adicionar"}""",
      surfaceId = "ui_test",
    )

    assertEquals("Column", surface.components.getValue("root").type)
    assertEquals("Meu dia", surface.components.getValue("title").properties.getValue("text").jsonPrimitive.content)
    assertEquals("Comprar pão", surface.components.getValue("task_0").properties.getValue("label").jsonPrimitive.content)
    assertEquals("Ler", surface.components.getValue("task_1").properties.getValue("label").jsonPrimitive.content)
    assertEquals(2, surface.dataModel.jsonObject.getValue("checked").jsonArray.size)
    assertTrue(surface.components.size <= 8)
    assertTrue(surface.components.getValue("add_task").properties.getValue("action") is JsonObject)
  }

  @Test
  fun `malformed model output never leaks as prose and produces prompt based safe fallback`() {
    val junk = """```json
      {"version":"1.0","createSurface":{"surfaceId":"bad","dataModel":{}}}
      body { display: flex; color: red; }
      ...
    """.trimIndent()

    val surface = A2uiIntentCompiler.compile("crie uma lista de tarefas", junk, "ui_fallback")

    assertEquals("Tarefas", surface.components.getValue("title").properties.getValue("text").jsonPrimitive.content)
    assertEquals("Adicionar uma tarefa", surface.components.getValue("task_0").properties.getValue("label").jsonPrimitive.content)
    assertFalse(surface.components.values.any { component ->
      component.properties.toString().contains("display: flex") || component.properties.toString().contains("color: red")
    })
  }

  @Test
  fun `generated add button includes resolved input context for action round trip`() {
    val surface = A2uiIntentCompiler.compile("crie uma lista de tarefas", "{}", "ui_actions")
    val button = surface.components.getValue("add_task")
    val event = button.properties.getValue("action").jsonObject.getValue("event").jsonObject
    val context = event.getValue("context").jsonObject
    assertEquals("add_task", event.getValue("name").jsonPrimitive.content)
    assertEquals("/newTask", context.getValue("task").jsonObject.getValue("@path").jsonPrimitive.content)

    val action = A2uiAction(surface.surfaceId, button.id, "add_task", context = JsonObject(mapOf("task" to JsonPrimitive("Enviar relatório"))))
    assertEquals("Enviar relatório", action.toProtocolMessage("now").jsonObject.getValue("action").jsonObject
      .getValue("context").jsonObject.getValue("task").jsonPrimitive.content)
  }
}
