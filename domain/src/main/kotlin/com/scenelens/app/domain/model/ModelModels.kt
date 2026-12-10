package com.scenelens.app.domain.model

enum class SceneAnalysisEngine {
  ML_KIT,
  MIRAGE_CACTUS,
  MIRAGE_LITERT_LM,
}

enum class AcceleratorBackend {
  GPU,
  CPU,
}

enum class ModelSlot {
  MIRAGE_WEIGHTS,
  LITERT_LM_MODEL,
}

data class LocalModelAsset(
  val slot: ModelSlot,
  val fileName: String,
  val absolutePath: String,
  val sizeBytes: Long,
  val supportsNativeVision: Boolean = false,
)

data class SceneSummaryResult(
  val summary: String,
  val usedNativeVision: Boolean = false,
)

data class ModelProvisioningState(
  val isMirageNativeAvailable: Boolean = false,
  val supportedAbiHint: String = "arm64-v8a",
  val mirageWeights: LocalModelAsset? = null,
  val liteRtLmModel: LocalModelAsset? = null,
) {
  fun isEngineReady(engine: SceneAnalysisEngine): Boolean = when (engine) {
    SceneAnalysisEngine.ML_KIT -> true
    SceneAnalysisEngine.MIRAGE_CACTUS ->
      isMirageNativeAvailable && mirageWeights != null
    SceneAnalysisEngine.MIRAGE_LITERT_LM ->
      isMirageNativeAvailable && mirageWeights != null && liteRtLmModel != null
  }
}

data class SceneQuestionAnswer(
  val question: String,
  val answer: String,
  val isStreaming: Boolean = false,
  val errorMessage: String? = null,
)
