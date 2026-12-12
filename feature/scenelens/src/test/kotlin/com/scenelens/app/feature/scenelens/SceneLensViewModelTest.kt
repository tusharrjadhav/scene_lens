package com.scenelens.app.feature.scenelens

import android.graphics.Bitmap
import android.net.Uri
import com.scenelens.app.domain.AnalyzeSceneUseCase
import com.scenelens.app.domain.AskSceneQuestionUseCase
import com.scenelens.app.domain.EnginePreferencesRepository
import com.scenelens.app.domain.ModelRepository
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.LocalModelAsset
import com.scenelens.app.domain.model.ModelProvisioningState
import com.scenelens.app.domain.model.ModelSlot
import com.scenelens.app.domain.model.SceneAnalysis
import com.scenelens.app.domain.model.SceneAnalysisEngine
import com.scenelens.app.domain.model.SceneSummaryResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SceneLensViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun initialState_isReadyForAnImage() {
    val viewModel = createViewModel()

    assertFalse(viewModel.uiState.value.isAnalyzing)
    assertFalse(viewModel.uiState.value.isCameraOpen)
    assertNull(viewModel.uiState.value.analysis)
    assertEquals(SceneAnalysisEngine.ML_KIT, viewModel.uiState.value.selectedEngine)
  }

  @Test
  fun openCamera_setsCameraStateAndClearsErrors() {
    val viewModel = createViewModel()
    viewModel.showError("Camera unavailable")

    viewModel.openCamera()

    assertTrue(viewModel.uiState.value.isCameraOpen)
    assertNull(viewModel.uiState.value.errorMessage)
  }

  @Test
  fun reset_clearsAnalysisWhilePreservingSelectedEngine() = runTest(dispatcher) {
    val prefs = FakeEnginePreferences()
    val viewModel = createViewModel(prefs = prefs)
    viewModel.selectEngine(SceneAnalysisEngine.MIRAGE_LITERT_LM)
    advanceUntilIdle()
    viewModel.showError("Camera unavailable")
    viewModel.selectItem("object-1")

    viewModel.reset()

    assertNull(viewModel.uiState.value.errorMessage)
    assertNull(viewModel.uiState.value.selectedItemId)
    assertEquals(SceneAnalysisEngine.MIRAGE_LITERT_LM, viewModel.uiState.value.selectedEngine)
  }

  @Test
  fun modelSwitcherAndBackendSelection_updatesUiStateAndPersistsPreferences() = runTest(dispatcher) {
    val prefs = FakeEnginePreferences()
    val viewModel = createViewModel(prefs = prefs)

    viewModel.openModelSwitcher()
    assertTrue(viewModel.uiState.value.isModelSheetOpen)

    viewModel.selectEngine(SceneAnalysisEngine.MIRAGE_CACTUS)
    viewModel.selectBackend(AcceleratorBackend.CPU)
    advanceUntilIdle()

    assertEquals(SceneAnalysisEngine.MIRAGE_CACTUS, viewModel.uiState.value.selectedEngine)
    assertEquals(AcceleratorBackend.CPU, viewModel.uiState.value.selectedBackend)
    assertEquals(SceneAnalysisEngine.MIRAGE_CACTUS, prefs.selectedEngine.value)
    assertEquals(AcceleratorBackend.CPU, prefs.selectedBackend.value)

    viewModel.closeModelSwitcher()
    assertFalse(viewModel.uiState.value.isModelSheetOpen)
  }

  @Test
  fun removeLiteRtLmModel_releasesTextEngineAndRemovesSlot() = runTest(dispatcher) {
    val fakeQa = FakeAskSceneQuestion()
    val repo = FakeModelRepository()
    val viewModel = createViewModel(askQuestion = fakeQa, modelRepo = repo)

    viewModel.removeModel(ModelSlot.LITERT_LM_MODEL)
    advanceUntilIdle()

    assertTrue(fakeQa.released)
    assertEquals(listOf(ModelSlot.LITERT_LM_MODEL), repo.removedSlots)
  }

  @Test
  fun selectLiteRtLmOnlyEngine_persistsEngineSelection() = runTest(dispatcher) {
    val prefs = FakeEnginePreferences()
    val viewModel = createViewModel(prefs = prefs)

    viewModel.selectEngine(SceneAnalysisEngine.LITERT_LM)
    advanceUntilIdle()

    assertEquals(SceneAnalysisEngine.LITERT_LM, viewModel.uiState.value.selectedEngine)
    assertEquals(SceneAnalysisEngine.LITERT_LM, prefs.selectedEngine.value)
  }

  @Test
  fun selectBackend_ignoresUnavailableBackendAndKeepsSupportedSelection() = runTest(dispatcher) {
    val prefs = FakeEnginePreferences()
    val viewModel = createViewModel(prefs = prefs)

    viewModel.selectBackend(AcceleratorBackend.NPU)
    advanceUntilIdle()

    assertEquals(AcceleratorBackend.GPU, viewModel.uiState.value.selectedBackend)
    assertEquals(AcceleratorBackend.GPU, prefs.selectedBackend.value)
  }

  private fun createViewModel(
    analyzer: AnalyzeSceneUseCase = FailingAnalyzer,
    askQuestion: AskSceneQuestionUseCase = FakeAskSceneQuestion(),
    modelRepo: ModelRepository = FakeModelRepository(),
    prefs: EnginePreferencesRepository = FakeEnginePreferences(),
  ): SceneLensViewModel = SceneLensViewModel(
    analyzeScene = analyzer,
    askSceneQuestion = askQuestion,
    modelRepository = modelRepo,
    enginePreferences = prefs,
  )
}

private object FailingAnalyzer : AnalyzeSceneUseCase {
  override suspend fun invoke(uri: Uri, engine: SceneAnalysisEngine): SceneAnalysis =
    throw IllegalArgumentException("Unreadable image")
}

private class FakeAskSceneQuestion(
  private val chunks: List<String> = listOf("Answer"),
) : AskSceneQuestionUseCase {
  var lastBackend: AcceleratorBackend? = null
  var lastSceneJson: String? = null
  var released: Boolean = false

  override fun ask(
    sceneJson: String?,
    question: String,
    backend: AcceleratorBackend,
    image: Bitmap?,
  ): Flow<String> {
    lastBackend = backend
    lastSceneJson = sceneJson
    return flowOf(*chunks.toTypedArray())
  }

  override suspend fun summarizeScene(
    sceneJson: String?,
    backend: AcceleratorBackend,
    image: Bitmap?,
  ): SceneSummaryResult = SceneSummaryResult(
    summary = chunks.joinToString(""),
    usedNativeVision = image != null,
  )

  override suspend fun release() {
    released = true
  }
}

private class FakeModelRepository : ModelRepository {
  private val state = MutableStateFlow(ModelProvisioningState(isMirageNativeAvailable = true))
  val removedSlots = mutableListOf<ModelSlot>()
  override val provisioningState: StateFlow<ModelProvisioningState> = state.asStateFlow()
  override fun refresh() = Unit
  override suspend fun importModel(slot: ModelSlot, sourceUri: Uri): LocalModelAsset =
    LocalModelAsset(slot, "model.bin", "/tmp/model.bin", 128L)

  override suspend fun removeModel(slot: ModelSlot) {
    removedSlots += slot
  }
}

private class FakeEnginePreferences : EnginePreferencesRepository {
  private val engine = MutableStateFlow(SceneAnalysisEngine.ML_KIT)
  private val backend = MutableStateFlow(AcceleratorBackend.GPU)
  override val selectedEngine: StateFlow<SceneAnalysisEngine> = engine.asStateFlow()
  override val selectedBackend: StateFlow<AcceleratorBackend> = backend.asStateFlow()

  override fun selectEngine(engine: SceneAnalysisEngine) {
    this.engine.value = engine
  }

  override fun selectBackend(backend: AcceleratorBackend) {
    this.backend.value = backend
  }
}

