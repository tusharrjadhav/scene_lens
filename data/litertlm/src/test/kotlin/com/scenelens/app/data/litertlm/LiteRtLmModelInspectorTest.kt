package com.scenelens.app.data.litertlm

import com.scenelens.app.domain.model.AcceleratorBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LiteRtLmModelInspectorTest {
  @get:Rule
  val tempFolder = TemporaryFolder()

  @Test
  fun inspectHeaderBytes_detectsNativeVisionEncoderInLiteRtLmArchive() {
    val file = tempFolder.newFile("gemma-4-E2B-it.litertlm").apply {
      writeBytes(
        "LITERTLM\u0001\u0000tf_lite_prefill_decode\u0000tf_lite_vision_encoder\u0000tf_lite_vision_adapter"
          .encodeToByteArray(),
      )
    }

    val capabilities = LiteRtLmModelInspector.inspectHeaderBytes(file)

    assertTrue(capabilities.supportsNativeVision)
    assertTrue(AcceleratorBackend.GPU in capabilities.supportedVisionBackends)
  }

  @Test
  fun inspectHeaderBytes_returnsFalseForTextOnlyLiteRtLmArchive() {
    val file = tempFolder.newFile("gemma3-1b-it.litertlm").apply {
      writeBytes(
        "LITERTLM\u0001\u0000tf_lite_prefill_decode\u0000tf_lite_embedder"
          .encodeToByteArray(),
      )
    }

    val capabilities = LiteRtLmModelInspector.inspectHeaderBytes(file)

    assertFalse(capabilities.supportsNativeVision)
    assertTrue(capabilities.supportedVisionBackends.isEmpty())
  }

  @Test
  fun inspectHeaderBytes_returnsFalseForNonLiteRtLmFile() {
    val file = tempFolder.newFile("fake.litertlm").apply {
      writeBytes("NOTMAGIC tf_lite_vision_encoder".encodeToByteArray())
    }

    assertFalse(LiteRtLmModelInspector.inspectHeaderBytes(file).supportsNativeVision)
  }

  @Test
  fun buildInitPlan_includesVisionBackendsAndTextFallbackForNativeVisionModel() {
    val capabilities = LiteRtLmModelCapabilities(
      supportsNativeVision = true,
      supportedVisionBackends = setOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU),
    )

    val plan = LiteRtLmModelInspector.buildInitPlan(AcceleratorBackend.GPU, capabilities)

    assertEquals(
      LiteRtLmBackendAttempt(AcceleratorBackend.GPU, AcceleratorBackend.GPU),
      plan.first(),
    )
    assertTrue(plan.contains(LiteRtLmBackendAttempt(AcceleratorBackend.GPU, AcceleratorBackend.CPU)))
    assertTrue(plan.contains(LiteRtLmBackendAttempt(AcceleratorBackend.CPU, AcceleratorBackend.CPU)))
    assertEquals(
      LiteRtLmBackendAttempt(AcceleratorBackend.CPU, null),
      plan.last(),
    )
  }

  @Test
  fun buildInitPlan_omitsVisionBackendForTextOnlyModel() {
    val capabilities = LiteRtLmModelCapabilities(supportsNativeVision = false)

    val gpuPlan = LiteRtLmModelInspector.buildInitPlan(AcceleratorBackend.GPU, capabilities)
    val cpuPlan = LiteRtLmModelInspector.buildInitPlan(AcceleratorBackend.CPU, capabilities)

    assertEquals(
      listOf(
        LiteRtLmBackendAttempt(AcceleratorBackend.GPU, null),
        LiteRtLmBackendAttempt(AcceleratorBackend.CPU, null),
      ),
      gpuPlan,
    )
    assertEquals(
      listOf(LiteRtLmBackendAttempt(AcceleratorBackend.CPU, null)),
      cpuPlan,
    )
    assertTrue(gpuPlan.all { it.visionBackend == null })
    assertNull(cpuPlan.first().visionBackend)
  }
}
