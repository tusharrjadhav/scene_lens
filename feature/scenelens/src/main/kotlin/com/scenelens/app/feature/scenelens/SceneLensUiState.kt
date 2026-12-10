package com.scenelens.app.feature.scenelens

import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.ModelProvisioningState
import com.scenelens.app.domain.model.ModelSlot
import com.scenelens.app.domain.model.SceneAnalysis
import com.scenelens.app.domain.model.SceneAnalysisEngine
import com.scenelens.app.domain.model.SceneQuestionAnswer

data class SceneLensUiState(
  val isAnalyzing: Boolean = false,
  val isCameraOpen: Boolean = false,
  val analysis: SceneAnalysis? = null,
  val selectedItemId: String? = null,
  val selectedEngine: SceneAnalysisEngine = SceneAnalysisEngine.ML_KIT,
  val selectedBackend: AcceleratorBackend = AcceleratorBackend.GPU,
  val provisioning: ModelProvisioningState = ModelProvisioningState(),
  val isModelSheetOpen: Boolean = false,
  val importingSlot: ModelSlot? = null,
  val questionAnswer: SceneQuestionAnswer? = null,
  val errorMessage: String? = null,
)

