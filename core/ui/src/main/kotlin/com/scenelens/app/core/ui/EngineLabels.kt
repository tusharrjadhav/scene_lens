package com.scenelens.app.core.ui

import androidx.annotation.StringRes
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.SceneAnalysisEngine

@StringRes
fun SceneAnalysisEngine.nameResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_name
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_name
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_name
}

@StringRes
fun SceneAnalysisEngine.shortNameResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_short
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_short
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_short
}

@StringRes
fun SceneAnalysisEngine.summaryResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_summary
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_summary
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_summary
}

@StringRes
fun SceneAnalysisEngine.badgeResource(): Int = when (this) {
  SceneAnalysisEngine.ML_KIT -> R.string.engine_mlkit_badge
  SceneAnalysisEngine.MIRAGE_CACTUS -> R.string.engine_mirage_badge
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> R.string.engine_mirage_llm_badge
}

@StringRes
fun AcceleratorBackend.labelResource(): Int = when (this) {
  AcceleratorBackend.GPU -> R.string.backend_gpu_label
  AcceleratorBackend.CPU -> R.string.backend_cpu_label
}
