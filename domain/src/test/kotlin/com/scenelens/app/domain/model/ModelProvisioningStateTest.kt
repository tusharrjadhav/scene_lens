package com.scenelens.app.domain.model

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
  private val liteRtAsset = LocalModelAsset(
    slot = ModelSlot.LITERT_LM_MODEL,
    fileName = "gemma3-1b-it.litertlm",
    absolutePath = "/files/models/litertlm/gemma3-1b-it.litertlm",
    sizeBytes = 550_000_000L,
  )

  @Test
  fun mlKit_isAlwaysReadyEvenWithoutNativeCactusOrLocalWeights() {
    val state = ModelProvisioningState(isMirageNativeAvailable = false)

    assertTrue(state.isEngineReady(SceneAnalysisEngine.ML_KIT))
    assertFalse(state.isEngineReady(SceneAnalysisEngine.MIRAGE_CACTUS))
    assertFalse(state.isEngineReady(SceneAnalysisEngine.MIRAGE_LITERT_LM))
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
    val bothReady = mirageOnly.copy(liteRtLmModel = liteRtAsset)

    assertFalse(mirageOnly.isEngineReady(SceneAnalysisEngine.MIRAGE_LITERT_LM))
    assertTrue(bothReady.isEngineReady(SceneAnalysisEngine.MIRAGE_LITERT_LM))
  }
}
