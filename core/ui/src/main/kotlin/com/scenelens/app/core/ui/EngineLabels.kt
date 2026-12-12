package com.scenelens.app.core.ui

import androidx.annotation.StringRes
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.EngineReadiness
import com.scenelens.app.domain.model.SceneAnalysisEngine

@StringRes
fun SceneAnalysisEngine.nameResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_name
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_name
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_name
  SceneAnalysisEngine.LITERT_LM -> R.string.engine_litertlm_name
}

@StringRes
fun SceneAnalysisEngine.shortNameResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_short
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_short
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_short
  SceneAnalysisEngine.LITERT_LM -> R.string.engine_litertlm_short
}

@StringRes
fun SceneAnalysisEngine.summaryResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_summary
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_summary
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_summary
  SceneAnalysisEngine.LITERT_LM -> R.string.engine_litertlm_summary
}

@StringRes
fun SceneAnalysisEngine.badgeResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_badge
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_badge
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_badge
  SceneAnalysisEngine.LITERT_LM -> R.string.engine_litertlm_badge
}

@StringRes
fun EngineReadiness.statusLabelResource(): Int = when (this) {
  EngineReadiness.READY -> R.string.engine_status_ready
  EngineReadiness.MISSING_ABI -> R.string.engine_status_abi_unsupported
  EngineReadiness.VISION_MODEL_REQUIRED -> R.string.engine_status_vision_required
  EngineReadiness.SETUP_NEEDED -> R.string.engine_status_setup_needed
}

@StringRes
fun AcceleratorBackend.labelResource(): Int = when (this) {
  AcceleratorBackend.CPU -> R.string.backend_cpu_label
  AcceleratorBackend.GPU -> R.string.backend_gpu_label
  AcceleratorBackend.NPU -> R.string.backend_npu_label
}
