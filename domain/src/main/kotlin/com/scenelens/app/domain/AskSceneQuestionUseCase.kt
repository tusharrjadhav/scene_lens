package com.scenelens.app.domain

import com.scenelens.app.domain.model.AcceleratorBackend
import kotlinx.coroutines.flow.Flow

interface AskSceneQuestionUseCase {
  fun ask(
    sceneJson: String,
    question: String,
    backend: AcceleratorBackend,
  ): Flow<String>

  suspend fun summarizeScene(
    sceneJson: String,
    backend: AcceleratorBackend,
  ): String

  suspend fun release()
}
