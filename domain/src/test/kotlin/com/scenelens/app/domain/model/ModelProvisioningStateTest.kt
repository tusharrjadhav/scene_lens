package com.scenelens.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelProvisioningStateTest {
  private val mirageAsset = LocalModelAsset(
    slot = ModelSlot.MIRAGE_WEIGHTS,
    fileName = "mirage.cact",
    absolutePath = "/files/models/mirage/mirage.cact",
    sizeBytes = 21_611_043L,
  )
  private val liteRtTextOnlyAsset = LocalModelAsset(
    slot = ModelSlot.LITERT_LM_MODEL,
    fileName = "gemma3-1b-it.litertlm",
    absolutePath = "/files/models/litertlm/gemma3-1b-it.litertlm",
    sizeBytes = 550_000_000L,
    supportsNativeVision = false,
  )
  private val liteRtVisionAsset = LocalModelAsset(
    slot = ModelSlot.LITERT_LM_MODEL,
    fileName = "gemma-4-E2B-it.litertlm",
    absolutePath = "/files/models/litertlm/gemma-4-E2B-it.litertlm",
    sizeBytes = 2_590_000_000L,
    supportsNativeVision = true,
  )

  @Test
  fun mlKit_isAlwaysReadyEvenWithoutNativeCactusOrLocalWeights() {
    val state = ModelProvisioningState(isMirageNativeAvailable = false)

    assertTrue(state.isEngineReady(SceneAnalysisEngine.ML_KIT))
    assertFalse(state.isEngineReady(SceneAnalysisEngine.MIRAGE_CACTUS))
    assertFalse(state.isEngineReady(SceneAnalysisEngine.MIRAGE_LITERT_LM))
    assertFalse(state.isEngineReady(SceneAnalysisEngine.LITERT_LM))
    assertEquals(EngineReadiness.SETUP_NEEDED, state.readiness(SceneAnalysisEngine.LITERT_LM))
  }

  @Test
  fun mirageCactus_requiresNativeBinaryAndWeights() {
    val missingNative = ModelProvisioningState(
      isMirageNativeAvailable = false,
      mirageWeights = mirageAsset,
    )
    val missingWeights = ModelProvisioningState(
      isMirageNativeAvailable = true,
      mirageWeights = null,
    )
    val ready = ModelProvisioningState(
      isMirageNativeAvailable = true,
      mirageWeights = mirageAsset,
    )

    assertFalse(missingNative.isEngineReady(SceneAnalysisEngine.MIRAGE_CACTUS))
    assertEquals(EngineReadiness.MISSING_ABI, missingNative.readiness(SceneAnalysisEngine.MIRAGE_CACTUS))
    assertFalse(missingWeights.isEngineReady(SceneAnalysisEngine.MIRAGE_CACTUS))
    assertTrue(ready.isEngineReady(SceneAnalysisEngine.MIRAGE_CACTUS))
  }

  @Test
  fun miragePlusLiteRtLm_requiresMirageAndLiteRtLmWeights() {
    val mirageOnly = ModelProvisioningState(
      isMirageNativeAvailable = true,
      mirageWeights = mirageAsset,
      liteRtLmModel = null,
    )
    val bothReady = mirageOnly.copy(liteRtLmModel = liteRtTextOnlyAsset)

    assertFalse(mirageOnly.isEngineReady(SceneAnalysisEngine.MIRAGE_LITERT_LM))
    assertTrue(bothReady.isEngineReady(SceneAnalysisEngine.MIRAGE_LITERT_LM))
  }

  @Test
  fun liteRtLmOnly_requiresNativeVisionModelAndDoesNotRequireMirage() {
    val textOnly = ModelProvisioningState(
      isMirageNativeAvailable = false,
      mirageWeights = null,
      liteRtLmModel = liteRtTextOnlyAsset,
    )
    val visionReady = textOnly.copy(liteRtLmModel = liteRtVisionAsset)

    assertFalse(textOnly.isEngineReady(SceneAnalysisEngine.LITERT_LM))
    assertEquals(EngineReadiness.VISION_MODEL_REQUIRED, textOnly.readiness(SceneAnalysisEngine.LITERT_LM))
    assertTrue(visionReady.isEngineReady(SceneAnalysisEngine.LITERT_LM))
    assertEquals(EngineReadiness.READY, visionReady.readiness(SceneAnalysisEngine.LITERT_LM))
  }

  @Test
  fun acceleratorOptions_enablesOnlyBackendsSupportedByBothDeviceAndModel() {
    val npuAsset = liteRtVisionAsset.copy(
      supportedBackends = setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU, AcceleratorBackend.NPU),
      npuVendor = "Qualcomm",
      npuSocName = "SM8750",
    )
    val matchingDevice = DeviceAcceleratorCapabilities(
      supportedBackends = setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU, AcceleratorBackend.NPU),
      npuVendor = "Qualcomm",
      socName = "SM8750",
    )
    val state = ModelProvisioningState(
      liteRtLmModel = npuAsset,
      deviceAccelerators = matchingDevice,
    )

    assertEquals(
      setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU, AcceleratorBackend.NPU),
      state.availableBackends(),
    )
    assertEquals(AcceleratorBackend.NPU, state.resolveBackend(AcceleratorBackend.NPU))
  }

  @Test
  fun acceleratorOptions_disablesNpuOnModelOrSocMismatchAndResolvesFallback() {
    val cpuGpuModel = liteRtVisionAsset.copy(
      supportedBackends = setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU),
    )
    val deviceWithNpu = DeviceAcceleratorCapabilities(
      supportedBackends = setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU, AcceleratorBackend.NPU),
      npuVendor = "Google Tensor",
      socName = "Tensor G5",
    )
    val modelMissingNpuState = ModelProvisioningState(
      liteRtLmModel = cpuGpuModel,
      deviceAccelerators = deviceWithNpu,
    )
    val npuOption = modelMissingNpuState.acceleratorOptions().first { it.backend == AcceleratorBackend.NPU }
    assertFalse(npuOption.isAvailable)
    assertEquals(AcceleratorUnavailableReason.MODEL_UNSUPPORTED, npuOption.unavailableReason)
    assertEquals(AcceleratorBackend.GPU, modelMissingNpuState.resolveBackend(AcceleratorBackend.NPU))

    val qualcommNpuModel = liteRtVisionAsset.copy(
      supportedBackends = setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU, AcceleratorBackend.NPU),
      npuVendor = "Qualcomm",
      npuSocName = "SM8750",
    )
    val socMismatchState = ModelProvisioningState(
      liteRtLmModel = qualcommNpuModel,
      deviceAccelerators = deviceWithNpu,
    )
    val mismatchOption = socMismatchState.acceleratorOptions().first { it.backend == AcceleratorBackend.NPU }
    assertFalse(mismatchOption.isAvailable)
    assertEquals(AcceleratorUnavailableReason.SOC_MISMATCH, mismatchOption.unavailableReason)
    assertEquals(AcceleratorBackend.GPU, socMismatchState.resolveBackend(AcceleratorBackend.NPU))
  }
}
