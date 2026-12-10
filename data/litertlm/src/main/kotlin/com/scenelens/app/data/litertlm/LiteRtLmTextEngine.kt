package com.scenelens.app.data.litertlm

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.scenelens.app.domain.AskSceneQuestionUseCase
import com.scenelens.app.domain.ModelRepository
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.SceneSummaryResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

class LiteRtLmTextEngine(
  context: Context,
  private val modelRepository: ModelRepository,
) : AskSceneQuestionUseCase {
  private val appContext = context.applicationContext

  // LiteRT-LM requires a single owner thread for initialize, sendMessageAsync, cancelProcess, and close.
  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "scenelens-litertlm").apply { isDaemon = true }
  }
  private val dispatcher = executor.asCoroutineDispatcher()
  private val mutex = Mutex()

  private var engine: Engine? = null
  private var conversation: Conversation? = null
  private var loadedModelKey: String? = null
  private var activeSceneKey: String? = null
  private var activeBackend: AcceleratorBackend? = null
  private var activeVisionBackend: AcceleratorBackend? = null
  private var activeHasNativeVision: Boolean = false

  override suspend fun summarizeScene(
    sceneJson: String,
    backend: AcceleratorBackend,
    image: Bitmap?,
  ): SceneSummaryResult = mutex.withLock {
    withContext(dispatcher) {
      val loadedEngine = ensureEngineLoaded(backend)
      val useNativeVision = image != null && activeHasNativeVision
      var tempConversation: Conversation? = null
      try {
        tempConversation = loadedEngine.createConversation(createConversationConfig(useNativeVision))
        val response = if (useNativeVision) {
          val imageBytes = LiteRtLmImageEncoder.encodePng(checkNotNull(image))
          val contents = Contents.of(
            Content.ImageBytes(imageBytes),
            Content.Text(ScenePromptFormatter.buildVisionSummaryPrompt(sceneJson)),
          )
          tempConversation.sendMessage(contents).toString().trim()
        } else {
          val prompt = ScenePromptFormatter.buildSummaryPrompt(sceneJson)
          tempConversation.sendMessage(prompt).toString().trim()
        }
        SceneSummaryResult(
          summary = response,
          usedNativeVision = useNativeVision,
        )
      } finally {
        tempConversation?.close()
      }
    }
  }

  override fun ask(
    sceneJson: String,
    question: String,
    backend: AcceleratorBackend,
    image: Bitmap?,
  ): Flow<String> = callbackFlow {
    require(question.isNotBlank()) { "Please enter a question about the scene." }

    mutex.withLock {
      val loadedEngine = ensureEngineLoaded(backend)
      val useNativeVision = image != null && activeHasNativeVision
      val sceneKey = "${useNativeVision}:${image?.let(System::identityHashCode) ?: 0}:$sceneJson"
      val isSameScene = activeSceneKey == sceneKey && conversation != null
      val activeConversation = if (isSameScene) {
        checkNotNull(conversation)
      } else {
        closeConversationSafely()
        loadedEngine.createConversation(createConversationConfig(useNativeVision)).also {
          conversation = it
          activeSceneKey = sceneKey
        }
      }

      try {
        val stream = when {
          isSameScene && useNativeVision -> activeConversation.sendMessageAsync(
            ScenePromptFormatter.buildVisionFollowUpQuestionPrompt(question),
          )
          isSameScene -> activeConversation.sendMessageAsync(
            ScenePromptFormatter.buildFollowUpQuestionPrompt(question),
          )
          useNativeVision -> {
            val imageBytes = LiteRtLmImageEncoder.encodePng(checkNotNull(image))
            val contents = Contents.of(
              Content.ImageBytes(imageBytes),
              Content.Text(ScenePromptFormatter.buildVisionInitialQuestionPrompt(sceneJson, question)),
            )
            activeConversation.sendMessageAsync(contents)
          }
          else -> activeConversation.sendMessageAsync(
            ScenePromptFormatter.buildInitialQuestionPrompt(sceneJson, question),
          )
        }

        stream.collect { chunk ->
          val text = chunk.toString()
          if (text.isNotEmpty()) {
            trySend(text)
          }
        }
        close()
      } catch (cancelled: CancellationException) {
        runCatching { activeConversation.cancelProcess() }
        throw cancelled
      } catch (error: Exception) {
        close(error)
      }
    }

    awaitClose {
      executor.execute {
        runCatching { conversation?.cancelProcess() }
      }
    }
  }.flowOn(dispatcher)

  override suspend fun release() {
    mutex.withLock {
      withContext(dispatcher) {
        releaseInternal()
      }
    }
  }

  private fun ensureEngineLoaded(requestedBackend: AcceleratorBackend): Engine {
    val asset = modelRepository.provisioningState.value.liteRtLmModel
      ?: error("No .litertlm text model is imported. Import a .litertlm model in Models.")
    val modelFile = File(asset.absolutePath)
    require(modelFile.isFile && modelFile.length() > 0L) {
      "The selected .litertlm model file could not be read."
    }

    val desiredKey = "${modelFile.absolutePath}:${modelFile.length()}:${modelFile.lastModified()}:$requestedBackend"
    val existing = engine
    if (existing != null && loadedModelKey == desiredKey) {
      return existing
    }

    releaseInternal()

    val capabilities = LiteRtLmModelInspector.inspect(modelFile.absolutePath)
    val attempts = LiteRtLmModelInspector.buildInitPlan(requestedBackend, capabilities)
    val cachePath = File(appContext.cacheDir, "litertlm").apply { mkdirs() }.absolutePath

    var lastError: Exception? = null
    for (attempt in attempts) {
      try {
        val config = EngineConfig(
          modelPath = modelFile.absolutePath,
          backend = attempt.textBackend.toLiteRtBackend(),
          visionBackend = attempt.visionBackend?.toLiteRtBackend(),
          maxNumImages = if (attempt.visionBackend != null) 1 else null,
          cacheDir = cachePath,
        )
        // Store engine only after initialize() returns; calling close() after failed init throws.
        val initialized = Engine(config).also { it.initialize() }
        engine = initialized
        loadedModelKey = desiredKey
        activeBackend = attempt.textBackend
        activeVisionBackend = attempt.visionBackend
        activeHasNativeVision = attempt.visionBackend != null
        Log.i(
          TAG,
          "LiteRT-LM initialized ${modelFile.name} (text=${attempt.textBackend}, vision=${attempt.visionBackend ?: "OFF"})",
        )
        return initialized
      } catch (error: Exception) {
        Log.w(
          TAG,
          "LiteRT-LM init failed on text=${attempt.textBackend}, vision=${attempt.visionBackend} for ${modelFile.name}",
          error,
        )
        lastError = error
        if (LiteRtLmErrorFormatter.isTruncatedOrCorruptFileError(error)) {
          break
        }
      }
    }

    throw IllegalStateException(
      LiteRtLmErrorFormatter.formatInitializationError(modelFile.name, lastError),
      lastError,
    )
  }

  private fun createConversationConfig(useNativeVision: Boolean): ConversationConfig = ConversationConfig(
    systemInstruction = Contents.of(
      if (useNativeVision) {
        ScenePromptFormatter.VISION_SYSTEM_INSTRUCTION
      } else {
        ScenePromptFormatter.SYSTEM_INSTRUCTION
      },
    ),
    samplerConfig = SamplerConfig(
      topK = 20,
      topP = 0.9,
      temperature = 0.3,
    ),
  )

  private fun closeConversationSafely() {
    val active = conversation ?: return
    conversation = null
    activeSceneKey = null
    runCatching { active.cancelProcess() }
    runCatching { active.close() }
  }

  private fun releaseInternal() {
    closeConversationSafely()
    val currentEngine = engine ?: return
    engine = null
    loadedModelKey = null
    activeBackend = null
    activeVisionBackend = null
    activeHasNativeVision = false
    runCatching { currentEngine.close() }
  }

  private fun AcceleratorBackend.toLiteRtBackend(): Backend = when (this) {
    AcceleratorBackend.GPU -> Backend.GPU()
    AcceleratorBackend.CPU -> Backend.CPU()
  }

  private companion object {
    const val TAG = "SceneLensLiteRtLm"
  }
}
