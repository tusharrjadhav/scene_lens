package com.scenelens.app.domain

import android.graphics.Bitmap
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.SceneSummaryResult
import kotlinx.coroutines.flow.Flow

interface AskSceneQuestionUseCase {
  fun ask(
    sceneJson: String?,
    question: String,
    backend: AcceleratorBackend,
    image: Bitmap? = null,
  ): Flow<String>

  suspend fun summarizeScene(
    sceneJson: String?,
    backend: AcceleratorBackend,
    image: Bitmap? = null,
  ): SceneSummaryResult

  suspend fun release()
}
