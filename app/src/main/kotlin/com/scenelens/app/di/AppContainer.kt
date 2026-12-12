package com.scenelens.app.di

import android.content.Context
import com.scenelens.app.data.image.BitmapImageDecoder
import com.scenelens.app.data.litertlm.LiteRtLmModelInspector
import com.scenelens.app.data.litertlm.LiteRtLmRuntimeCompatibility
import com.scenelens.app.data.litertlm.LiteRtLmTextEngine
import com.scenelens.app.data.mirage.CactusMirageEngine
import com.scenelens.app.data.mlkit.MlKitSceneAnalyzer
import com.scenelens.app.data.models.CompositeSceneAnalyzer
import com.scenelens.app.data.models.LocalModelStore
import com.scenelens.app.data.models.SharedPrefsEnginePreferences
import com.scenelens.app.domain.AnalyzeSceneUseCase
import com.scenelens.app.domain.AskSceneQuestionUseCase
import com.scenelens.app.domain.EnginePreferencesRepository
import com.scenelens.app.domain.ModelRepository

interface AppContainer {
  val analyzeSceneUseCase: AnalyzeSceneUseCase
  val askSceneQuestionUseCase: AskSceneQuestionUseCase
  val modelRepository: ModelRepository
  val enginePreferencesRepository: EnginePreferencesRepository
}

class DefaultAppContainer(context: Context) : AppContainer {
  private val appContext = context.applicationContext
  private val imageDecoder = BitmapImageDecoder(appContext)
  private val mirageEngine = CactusMirageEngine()

  override val modelRepository: ModelRepository = LocalModelStore(
    context = appContext,
    isMirageNativeAvailable = { mirageEngine.isNativeAvailable },
    inspectLiteRtLmModel = LiteRtLmModelInspector::inspectMetadata,
    detectDeviceAccelerators = { LiteRtLmRuntimeCompatibility.detectDeviceCapabilities(appContext) },
  )

  override val enginePreferencesRepository: EnginePreferencesRepository =
    SharedPrefsEnginePreferences(appContext)

  override val askSceneQuestionUseCase: AskSceneQuestionUseCase = LiteRtLmTextEngine(
    context = appContext,
    modelRepository = modelRepository,
  )

  private val mlKitAnalyzer = MlKitSceneAnalyzer(imageDecoder)

  override val analyzeSceneUseCase: AnalyzeSceneUseCase = CompositeSceneAnalyzer(
    imageDecoder = imageDecoder,
    mlKitAnalyzer = mlKitAnalyzer,
    mirageEngine = mirageEngine,
    liteRtLmEngine = askSceneQuestionUseCase,
    modelRepository = modelRepository,
    enginePreferences = enginePreferencesRepository,
  )
}

