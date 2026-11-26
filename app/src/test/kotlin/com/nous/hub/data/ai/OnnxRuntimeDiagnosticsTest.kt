package com.nous.hub.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnnxRuntimeDiagnosticsTest {
  @Test
  fun parsesTheNativeBridgeJsonShape() {
    val raw = """
      {"ortVersion":"1.26.0","providerLoaded":true,"envCreated":true,"epDeviceCount":1,
       "epDeviceNames":["NeuropilotExecutionProvider"],"epDeviceVendors":["MediaTek"],
       "epDeviceTypes":["NPU"],"sessionCreated":true,"providerNames":["CPUExecutionProvider"],
       "epAppended":true,"sessionEpInputCount":3,"epRegistrationName":"neuropilot",
       "generationSupported":false,"lastError":""}
    """.trimIndent()

    val diagnostics = OnnxRuntimeDiagnostics.parse(raw)!!

    assertEquals("1.26.0", diagnostics.ortVersion)
    assertTrue(diagnostics.providerLoaded)
    assertTrue(diagnostics.envCreated)
    assertEquals(1, diagnostics.epDeviceCount)
    assertEquals(listOf("NeuropilotExecutionProvider"), diagnostics.epDeviceNames)
    assertEquals(listOf("NPU"), diagnostics.epDeviceTypes)
    assertTrue(diagnostics.sessionCreated)
    assertTrue(diagnostics.epAppended)
    assertEquals(3, diagnostics.sessionEpInputCount)
    assertEquals("neuropilot", diagnostics.epRegistrationName)
    assertFalse(diagnostics.generationSupported)
    assertTrue(diagnostics.neuroPilotAttached)
  }

  @Test
  fun aLoadedProviderWithoutADeviceIsNotEvidenceOfNpuExecution() {
    val diagnostics = OnnxRuntimeDiagnostics(
      ortVersion = "1.26.0",
      providerLoaded = true,
      envCreated = true,
      epDeviceCount = 0,
      sessionCreated = false,
      lastError = "The NeuroPilot plugin EP loaded but reported no usable EP device.",
    )

    assertFalse(diagnostics.neuroPilotAttached)
    val summary = diagnostics.summary()
    assertTrue(summary.contains("not registered") || summary.contains("no session"))
    assertFalse(summary.contains("NPU accelerated"))
  }

  @Test
  fun unknownOrMalformedPayloadsAreIgnored() {
    assertNull(OnnxRuntimeDiagnostics.parse(null))
    assertNull(OnnxRuntimeDiagnostics.parse("  "))
    assertNull(OnnxRuntimeDiagnostics.parse("not json"))
  }
}
