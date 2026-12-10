package com.scenelens.app.data.models

import android.content.Context
import androidx.core.content.edit
import com.scenelens.app.domain.EnginePreferencesRepository
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.SceneAnalysisEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SharedPrefsEnginePreferences(
  context: Context,
) : EnginePreferencesRepository {
  private val prefs = context.applicationContext.getSharedPreferences(
    PREFS_NAME,
    Context.MODE_PRIVATE,
  )

  private val _selectedEngine = MutableStateFlow(readEngine())
  override val selectedEngine: StateFlow<SceneAnalysisEngine> = _selectedEngine.asStateFlow()

  private val _selectedBackend = MutableStateFlow(readBackend())
  override val selectedBackend: StateFlow<AcceleratorBackend> = _selectedBackend.asStateFlow()

  override fun selectEngine(engine: SceneAnalysisEngine) {
    _selectedEngine.value = engine
    prefs.edit { putString(KEY_ENGINE, engine.name) }
  }

  override fun selectBackend(backend: AcceleratorBackend) {
    _selectedBackend.value = backend
    prefs.edit { putString(KEY_BACKEND, backend.name) }
  }

  private fun readEngine(): SceneAnalysisEngine {
    val saved = prefs.getString(KEY_ENGINE, null) ?: return SceneAnalysisEngine.ML_KIT
    return SceneAnalysisEngine.entries.firstOrNull { it.name == saved }
      ?: SceneAnalysisEngine.ML_KIT
  }

  private fun readBackend(): AcceleratorBackend {
    val saved = prefs.getString(KEY_BACKEND, null) ?: return AcceleratorBackend.GPU
    return AcceleratorBackend.entries.firstOrNull { it.name == saved }
      ?: AcceleratorBackend.GPU
  }

  private companion object {
    const val PREFS_NAME = "scenelens_engine_prefs"
    const val KEY_ENGINE = "selected_engine"
    const val KEY_BACKEND = "selected_backend"
  }
}
