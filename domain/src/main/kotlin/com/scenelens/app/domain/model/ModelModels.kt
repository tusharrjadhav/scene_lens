package com.scenelens.app.domain.model

enum class SceneAnalysisEngine {
  ML_KIT,
  MIRAGE_CACTUS,
  MIRAGE_LITERT_LM,
  LITERT_LM,
  ;

  val usesLiteRtLm: Boolean
    get() = this == MIRAGE_LITERT_LM || this == LITERT_LM

  val requiresMirageNative: Boolean
    get() = this == MIRAGE_CACTUS || this == MIRAGE_LITERT_LM
}

enum class EngineReadiness {
  READY,
  MISSING_ABI,
  VISION_MODEL_REQUIRED,
  SETUP_NEEDED,
}

enum class AcceleratorBackend {
  CPU,
  GPU,
  NPU,
}

enum class AcceleratorUnavailableReason {
  DEVICE_UNSUPPORTED,
  MODEL_UNSUPPORTED,
  SOC_MISMATCH,
}

data class AcceleratorOptionState(
  val backend: AcceleratorBackend,
  val isDeviceSupported: Boolean,
  val isModelSupported: Boolean,
  val unavailableReason: AcceleratorUnavailableReason? = null,
  val detail: String? = null,
) {
  val isAvailable: Boolean
    get() = isDeviceSupported && isModelSupported && unavailableReason == null
}

data class DeviceAcceleratorCapabilities(
  val supportedBackends: Set<AcceleratorBackend> = setOf(
    AcceleratorBackend.CPU,
    AcceleratorBackend.GPU,
  ),
  val unsupportedReasons: Map<AcceleratorBackend, String> = emptyMap(),
  val npuVendor: String? = null,
  val socName: String? = null,
)

data class LiteRtLmModelMetadata(
  val supportsNativeVision: Boolean = false,
  val supportedBackends: Set<AcceleratorBackend> = setOf(
    AcceleratorBackend.CPU,
    AcceleratorBackend.GPU,
  ),
  val npuVendor: String? = null,
  val npuSocName: String? = null,
)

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
  val supportedBackends: Set<AcceleratorBackend> = setOf(
    AcceleratorBackend.CPU,
    AcceleratorBackend.GPU,
  ),
  val npuVendor: String? = null,
  val npuSocName: String? = null,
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
  val deviceAccelerators: DeviceAcceleratorCapabilities = DeviceAcceleratorCapabilities(),
) {
  fun readiness(engine: SceneAnalysisEngine): EngineReadiness = when (engine) {
    SceneAnalysisEngine.ML_KIT -> EngineReadiness.READY
    SceneAnalysisEngine.MIRAGE_CACTUS -> when {
      !isMirageNativeAvailable -> EngineReadiness.MISSING_ABI
      mirageWeights == null -> EngineReadiness.SETUP_NEEDED
      else -> EngineReadiness.READY
    }
    SceneAnalysisEngine.MIRAGE_LITERT_LM -> when {
      !isMirageNativeAvailable -> EngineReadiness.MISSING_ABI
      mirageWeights == null || liteRtLmModel == null -> EngineReadiness.SETUP_NEEDED
      else -> EngineReadiness.READY
    }
    SceneAnalysisEngine.LITERT_LM -> when {
      liteRtLmModel == null -> EngineReadiness.SETUP_NEEDED
      !liteRtLmModel.supportsNativeVision -> EngineReadiness.VISION_MODEL_REQUIRED
      else -> EngineReadiness.READY
    }
  }

  fun isEngineReady(engine: SceneAnalysisEngine): Boolean =
    readiness(engine) == EngineReadiness.READY

  fun acceleratorOptions(): List<AcceleratorOptionState> = AcceleratorBackend.entries.map { backend ->
    val isDeviceSupported = backend in deviceAccelerators.supportedBackends
    val model = liteRtLmModel
    val isModelSupported = model == null || backend in model.supportedBackends

    if (!isDeviceSupported) {
      return@map AcceleratorOptionState(
        backend = backend,
        isDeviceSupported = false,
        isModelSupported = isModelSupported,
        unavailableReason = AcceleratorUnavailableReason.DEVICE_UNSUPPORTED,
        detail = deviceAccelerators.unsupportedReasons[backend],
      )
    }

    if (!isModelSupported) {
      return@map AcceleratorOptionState(
        backend = backend,
        isDeviceSupported = true,
        isModelSupported = false,
        unavailableReason = AcceleratorUnavailableReason.MODEL_UNSUPPORTED,
        detail = model?.fileName,
      )
    }

    if (backend == AcceleratorBackend.NPU && model != null && hasNpuHardwareMismatch(model)) {
      val requiredTarget = model.npuSocName?.takeIf { it.isNotBlank() } ?: model.npuVendor
      return@map AcceleratorOptionState(
        backend = backend,
        isDeviceSupported = true,
        isModelSupported = true,
        unavailableReason = AcceleratorUnavailableReason.SOC_MISMATCH,
        detail = requiredTarget,
      )
    }

    AcceleratorOptionState(
      backend = backend,
      isDeviceSupported = true,
      isModelSupported = true,
    )
  }

  fun availableBackends(): Set<AcceleratorBackend> =
    acceleratorOptions()
      .filter { it.isAvailable }
      .mapTo(linkedSetOf()) { it.backend }

  fun resolveBackend(preferred: AcceleratorBackend): AcceleratorBackend {
    val available = availableBackends()
    if (preferred in available) return preferred
    return FALLBACK_BACKEND_PRIORITY.firstOrNull { it in available } ?: preferred
  }

  private fun hasNpuHardwareMismatch(model: LocalModelAsset): Boolean {
    val modelVendor = model.npuVendor?.trim()?.takeIf { it.isNotEmpty() }
    val deviceVendor = deviceAccelerators.npuVendor?.trim()?.takeIf { it.isNotEmpty() }
    if (modelVendor != null && deviceVendor != null && !modelVendor.equals(deviceVendor, ignoreCase = true)) {
      return true
    }

    val modelSoc = normalizeSocToken(model.npuSocName)
    val deviceSoc = normalizeSocToken(deviceAccelerators.socName)
    if (modelSoc != null && deviceSoc != null && !deviceSoc.contains(modelSoc) && !modelSoc.contains(deviceSoc)) {
      return true
    }
    return false
  }

  private fun normalizeSocToken(raw: String?): String? =
    raw?.lowercase()?.replace(Regex("[^a-z0-9]"), "")?.takeIf { it.isNotEmpty() }

  private companion object {
    val FALLBACK_BACKEND_PRIORITY = listOf(
      AcceleratorBackend.NPU,
      AcceleratorBackend.GPU,
      AcceleratorBackend.CPU,
    )
  }
}

data class SceneQuestionAnswer(
  val question: String,
  val answer: String,
  val isStreaming: Boolean = false,
  val errorMessage: String? = null,
)
