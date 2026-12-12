package com.scenelens.app.feature.scenelens

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.scenelens.app.domain.AnalyzeSceneUseCase
import com.scenelens.app.domain.AskSceneQuestionUseCase
import com.scenelens.app.domain.EnginePreferencesRepository
import com.scenelens.app.domain.ModelRepository
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.ModelSlot
import com.scenelens.app.domain.model.SceneAnalysisEngine
import com.scenelens.app.domain.model.SceneQuestionAnswer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class SceneLensViewModel(
  private val analyzeScene: AnalyzeSceneUseCase,
  private val askSceneQuestion: AskSceneQuestionUseCase,
  private val modelRepository: ModelRepository,
  private val enginePreferences: EnginePreferencesRepository,
) : ViewModel() {
  private val _uiState = MutableStateFlow(
    run {
      val provisioning = modelRepository.provisioningState.value
      SceneLensUiState(
        selectedEngine = enginePreferences.selectedEngine.value,
        selectedBackend = provisioning.resolveBackend(enginePreferences.selectedBackend.value),
        provisioning = provisioning,
      )
    },
  )
  val uiState: StateFlow<SceneLensUiState> = _uiState.asStateFlow()
  private var analysisJob: Job? = null
  private var questionJob: Job? = null

  init {
    viewModelScope.launch {
      enginePreferences.selectedEngine.collect { engine ->
        _uiState.update { it.copy(selectedEngine = engine) }
      }
    }
    viewModelScope.launch {
      enginePreferences.selectedBackend.collect { backend ->
        _uiState.update { state ->
          state.copy(selectedBackend = state.provisioning.resolveBackend(backend))
        }
      }
    }
    viewModelScope.launch {
      modelRepository.provisioningState.collect { provisioning ->
        val preferred = enginePreferences.selectedBackend.value
        val resolved = provisioning.resolveBackend(preferred)
        if (resolved != preferred) {
          enginePreferences.selectBackend(resolved)
        }
        _uiState.update {
          it.copy(
            provisioning = provisioning,
            selectedBackend = resolved,
          )
        }
      }
    }
  }

  fun openCamera() {
    _uiState.update { it.copy(isCameraOpen = true, errorMessage = null) }
  }

  fun closeCamera() {
    _uiState.update { it.copy(isCameraOpen = false) }
  }

  fun openModelSwitcher() {
    modelRepository.refresh()
    _uiState.update { it.copy(isModelSheetOpen = true) }
  }

  fun closeModelSwitcher() {
    _uiState.update { it.copy(isModelSheetOpen = false) }
  }

  fun selectEngine(engine: SceneAnalysisEngine) {
    enginePreferences.selectEngine(engine)
    if (!engine.usesLiteRtLm) {
      questionJob?.cancel()
    }
  }

  fun selectBackend(backend: AcceleratorBackend) {
    val available = _uiState.value.provisioning.availableBackends()
    if (available.isNotEmpty() && backend !in available) return
    enginePreferences.selectBackend(backend)
  }

  fun importModel(slot: ModelSlot, uri: Uri) {
    viewModelScope.launch {
      _uiState.update { it.copy(importingSlot = slot, errorMessage = null) }
      try {
        modelRepository.importModel(slot, uri)
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (error: Exception) {
        _uiState.update {
          it.copy(errorMessage = error.message ?: "Could not import model file.")
        }
      } finally {
        _uiState.update { it.copy(importingSlot = null) }
      }
    }
  }

  fun removeModel(slot: ModelSlot) {
    viewModelScope.launch {
      if (slot == ModelSlot.LITERT_LM_MODEL) {
        questionJob?.cancel()
        askSceneQuestion.release()
      }
      modelRepository.removeModel(slot)
    }
  }

  fun analyze(uri: Uri, deleteInputAfter: Boolean = false) {
    analysisJob?.cancel()
    questionJob?.cancel()
    val engine = _uiState.value.selectedEngine
    analysisJob = viewModelScope.launch {
      _uiState.update {
        it.copy(
          isAnalyzing = true,
          isCameraOpen = false,
          analysis = null,
          selectedItemId = null,
          questionAnswer = null,
          errorMessage = null,
        )
      }
      try {
        val result = analyzeScene(uri, engine)
        _uiState.update { it.copy(isAnalyzing = false, analysis = result) }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: OutOfMemoryError) {
        _uiState.update {
          it.copy(
            isAnalyzing = false,
            errorMessage = "Not enough device memory to run this model. Close other apps or choose a smaller model.",
          )
        }
      } catch (error: Exception) {
        _uiState.update {
          it.copy(
            isAnalyzing = false,
            errorMessage = error.message ?: "SceneLens could not analyze this image.",
          )
        }
      } finally {
        if (deleteInputAfter && uri.scheme == "file") {
          uri.path?.let(::File)?.delete()
        }
      }
    }
  }

  fun askQuestion(question: String) {
    val analysis = _uiState.value.analysis ?: return
    if (!analysis.supportsSceneQuestions) return
    val trimmed = question.trim()
    if (trimmed.isEmpty()) return

    questionJob?.cancel()
    val stateSnapshot = _uiState.value
    val backend = stateSnapshot.provisioning.resolveBackend(stateSnapshot.selectedBackend)
    questionJob = viewModelScope.launch {
      _uiState.update {
        it.copy(
          questionAnswer = SceneQuestionAnswer(
            question = trimmed,
            answer = "",
            isStreaming = true,
          ),
        )
      }
      try {
        val builder = StringBuilder()
        askSceneQuestion.ask(
          sceneJson = analysis.rawSceneJson,
          question = trimmed,
          backend = backend,
          image = analysis.image,
        ).collect { chunk ->
          builder.append(chunk)
          _uiState.update { state ->
            state.copy(
              questionAnswer = state.questionAnswer?.copy(
                answer = builder.toString(),
                isStreaming = true,
              ),
            )
          }
        }
        _uiState.update { state ->
          state.copy(
            questionAnswer = state.questionAnswer?.copy(
              answer = builder.toString().trim(),
              isStreaming = false,
            ),
          )
        }
      } catch (cancellation: CancellationException) {
        _uiState.update { state ->
          state.copy(
            questionAnswer = state.questionAnswer?.copy(isStreaming = false),
          )
        }
        throw cancellation
      } catch (_: OutOfMemoryError) {
        _uiState.update { state ->
          state.copy(
            questionAnswer = state.questionAnswer?.copy(
              isStreaming = false,
              errorMessage = "Not enough device memory to run this model. Close other apps or choose a smaller model.",
            ),
          )
        }
      } catch (error: Exception) {
        _uiState.update { state ->
          state.copy(
            questionAnswer = state.questionAnswer?.copy(
              isStreaming = false,
              errorMessage = error.message ?: "Could not generate an answer.",
            ),
          )
        }
      }
    }
  }

  fun cancelQuestion() {
    questionJob?.cancel()
  }

  fun selectItem(itemId: String) {
    _uiState.update { it.copy(selectedItemId = itemId) }
  }

  fun reset() {
    analysisJob?.cancel()
    questionJob?.cancel()
    _uiState.update { state ->
      state.copy(
        isAnalyzing = false,
        isCameraOpen = false,
        analysis = null,
        selectedItemId = null,
        questionAnswer = null,
        errorMessage = null,
      )
    }
  }

  fun showError(message: String) {
    _uiState.update { it.copy(errorMessage = message) }
  }

  fun clearError() {
    _uiState.update { it.copy(errorMessage = null) }
  }

  override fun onCleared() {
    analysisJob?.cancel()
    questionJob?.cancel()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
      askSceneQuestion.release()
    }
    super.onCleared()
  }

  class Factory(
    private val analyzeScene: AnalyzeSceneUseCase,
    private val askSceneQuestion: AskSceneQuestionUseCase,
    private val modelRepository: ModelRepository,
    private val enginePreferences: EnginePreferencesRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      require(modelClass.isAssignableFrom(SceneLensViewModel::class.java)) {
        "Unknown ViewModel class: ${modelClass.name}"
      }
      return SceneLensViewModel(
        analyzeScene = analyzeScene,
        askSceneQuestion = askSceneQuestion,
        modelRepository = modelRepository,
        enginePreferences = enginePreferences,
      ) as T
    }
  }
}

