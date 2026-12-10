package com.scenelens.app.domain

import android.net.Uri
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.LocalModelAsset
import com.scenelens.app.domain.model.ModelProvisioningState
import com.scenelens.app.domain.model.ModelSlot
import com.scenelens.app.domain.model.SceneAnalysisEngine
import kotlinx.coroutines.flow.StateFlow

interface ModelRepository {
  val provisioningState: StateFlow<ModelProvisioningState>

  suspend fun importModel(
    slot: ModelSlot,
    sourceUri: Uri,
  ): LocalModelAsset

  suspend fun removeModel(slot: ModelSlot)

  fun refresh()
}

interface EnginePreferencesRepository {
  val selectedEngine: StateFlow<SceneAnalysisEngine>
  val selectedBackend: StateFlow<AcceleratorBackend>

  fun selectEngine(engine: SceneAnalysisEngine)

  fun selectBackend(backend: AcceleratorBackend)
}
