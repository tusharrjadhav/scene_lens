package com.scenelens.app.domain

import android.net.Uri
import com.scenelens.app.domain.model.SceneAnalysis
import com.scenelens.app.domain.model.SceneAnalysisEngine

fun interface AnalyzeSceneUseCase {
  suspend operator fun invoke(
    uri: Uri,
    engine: SceneAnalysisEngine,
  ): SceneAnalysis
}

