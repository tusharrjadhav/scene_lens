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
  private var loadedModelFileKey: String? = null
  private var loadedModelFileName: String? = null
  private var activeSceneKey: String? = null
  private var activeAttempt: LiteRtLmBackendAttempt? = null
  private var activeHasNativeVision: Boolean = false
  // Remembers backend pairs that passed Engine.initialize() but failed lazily on the first image.
  private val failedRuntimeAttempts = mutableMapOf<String, MutableSet<LiteRtLmBackendAttempt>>()

  override suspend fun summarizeScene(
    sceneJson: String?,
    backend: AcceleratorBackend,
    image: Bitmap?,
  ): SceneSummaryResult = mutex.withLock {
    withContext(dispatcher) {
      val requireVision = image != null && sceneJson.isNullOrBlank()
      var encodedImageBytes: ByteArray? = null

      while (true) {
        val loadedEngine = ensureEngineLoaded(backend, requireVision = requireVision)
        val useNativeVision = image != null && activeHasNativeVision
        val currentAttempt = activeAttempt
        val currentFileKey = loadedModelFileKey
        val currentFileName = loadedModelFileName ?: "model"
        var tempConversation: Conversation? = null
        try {
          tempConversation = loadedEngine.createConversation(createConversationConfig(useNativeVision))
          val response = if (useNativeVision) {
            val imageBytes = encodedImageBytes
              ?: LiteRtLmImageEncoder.encodePng(checkNotNull(image)).also { encodedImageBytes = it }
            val contents = Contents.of(
              Content.ImageBytes(imageBytes),
              Content.Text(ScenePromptFormatter.buildVisionSummaryPrompt(sceneJson)),
            )
            tempConversation.sendMessage(contents).toString().trim()
          } else {
            val json = requireSceneJsonForTextOnly(sceneJson, hadImage = image != null)
            val prompt = ScenePromptFormatter.buildSummaryPrompt(json)
            tempConversation.sendMessage(prompt).toString().trim()
          }
          return@withContext SceneSummaryResult(
            summary = response,
            usedNativeVision = useNativeVision,
          )
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (error: Exception) {
          Log.w(
            TAG,
            "LiteRT-LM summarizeScene failed on $currentAttempt for $currentFileName",
            error,
          )
          if (shouldRetryWithFallback(useNativeVision, currentFileKey, currentAttempt, backend, requireVision, error)) {
            continue
          }
          throw IllegalStateException(
            LiteRtLmErrorFormatter.formatInferenceError(currentFileName, error),
            error,
          )
        } finally {
          tempConversation?.close()
        }
      }
      @Suppress("UNREACHABLE_CODE")
      error("Unreachable")
    }
  }

  override fun ask(
    sceneJson: String?,
    question: String,
    backend: AcceleratorBackend,
    image: Bitmap?,
  ): Flow<String> = callbackFlow {
    require(question.isNotBlank()) { "Please enter a question about the scene." }

    mutex.withLock {
      val requireVision = image != null && sceneJson.isNullOrBlank()
      var encodedImageBytes: ByteArray? = null

      while (true) {
        val loadedEngine = try {
          ensureEngineLoaded(backend, requireVision = requireVision)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (error: Exception) {
          close(error)
          break
        }

        val useNativeVision = image != null && activeHasNativeVision
        val currentAttempt = activeAttempt
        val currentFileKey = loadedModelFileKey
        val currentFileName = loadedModelFileName ?: "model"
        val sceneKey = "${useNativeVision}:${image?.let(System::identityHashCode) ?: 0}:${sceneJson.orEmpty()}"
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

        var emittedAnyChunk = false
        try {
          val stream = when {
            isSameScene && useNativeVision -> activeConversation.sendMessageAsync(
              ScenePromptFormatter.buildVisionFollowUpQuestionPrompt(question),
            )
            isSameScene -> activeConversation.sendMessageAsync(
              ScenePromptFormatter.buildFollowUpQuestionPrompt(question),
            )
            useNativeVision -> {
              val imageBytes = encodedImageBytes
                ?: LiteRtLmImageEncoder.encodePng(checkNotNull(image)).also { encodedImageBytes = it }
              val contents = Contents.of(
                Content.ImageBytes(imageBytes),
                Content.Text(ScenePromptFormatter.buildVisionInitialQuestionPrompt(sceneJson, question)),
              )
              activeConversation.sendMessageAsync(contents)
            }
            else -> {
              val json = requireSceneJsonForTextOnly(sceneJson, hadImage = image != null)
              activeConversation.sendMessageAsync(
                ScenePromptFormatter.buildInitialQuestionPrompt(json, question),
              )
            }
          }

          stream.collect { chunk ->
            val text = chunk.toString()
            if (text.isNotEmpty()) {
              emittedAnyChunk = true
              trySend(text)
            }
          }
          close()
          break
        } catch (cancelled: CancellationException) {
          runCatching { activeConversation.cancelProcess() }
          throw cancelled
        } catch (error: Exception) {
          Log.w(
            TAG,
            "LiteRT-LM ask failed on $currentAttempt for $currentFileName",
            error,
          )
          if (
            !emittedAnyChunk &&
            !isSameScene &&
            shouldRetryWithFallback(useNativeVision, currentFileKey, currentAttempt, backend, requireVision, error)
          ) {
            continue
          }
          close(
            IllegalStateException(
              LiteRtLmErrorFormatter.formatInferenceError(currentFileName, error),
              error,
            ),
          )
          break
        }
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

  private fun shouldRetryWithFallback(
    useNativeVision: Boolean,
    fileKey: String?,
    attempt: LiteRtLmBackendAttempt?,
    requestedBackend: AcceleratorBackend,
    requireVision: Boolean,
    error: Exception,
  ): Boolean {
    if (!useNativeVision || fileKey == null || attempt == null) return false
    if (LiteRtLmErrorFormatter.isTruncatedOrCorruptFileError(error)) return false

    val excluded = failedRuntimeAttempts.getOrPut(fileKey) { mutableSetOf() }
    excluded += attempt
    releaseInternal()

    val modelPath = modelRepository.provisioningState.value.liteRtLmModel?.absolutePath ?: return false
    val capabilities = LiteRtLmModelInspector.inspect(modelPath)
    val remaining = LiteRtLmModelInspector.buildInitPlan(
      requestedBackend = requestedBackend,
      capabilities = capabilities,
      excludedAttempts = excluded,
      includeTextOnlyFallback = !requireVision,
    )
    if (remaining.isNotEmpty()) {
      Log.i(
        TAG,
        "Retrying LiteRT-LM with fallback backend ${remaining.first()} after vision failure on $attempt",
      )
      return true
    }
    return false
  }

  private fun ensureEngineLoaded(
    requestedBackend: AcceleratorBackend,
    requireVision: Boolean,
  ): Engine {
    val asset = modelRepository.provisioningState.value.liteRtLmModel
      ?: error("No .litertlm model is imported. Import a .litertlm model in Models.")
    val modelFile = File(asset.absolutePath)
    require(modelFile.isFile && modelFile.length() > 0L) {
      "The selected .litertlm model file could not be read."
    }

    val fileKey = "${modelFile.absolutePath}:${modelFile.length()}:${modelFile.lastModified()}"
    val desiredKey = "$fileKey:$requestedBackend"
    val existing = engine
    if (existing != null && loadedModelKey == desiredKey && (!requireVision || activeHasNativeVision)) {
      return existing
    }

    releaseInternal()

    val capabilities = LiteRtLmModelInspector.inspect(modelFile.absolutePath)
    val excluded = failedRuntimeAttempts[fileKey].orEmpty()
    val attempts = LiteRtLmModelInspector.buildInitPlan(
      requestedBackend = requestedBackend,
      capabilities = capabilities,
      excludedAttempts = excluded,
      includeTextOnlyFallback = !requireVision,
    )
    val cachePath = File(appContext.cacheDir, "litertlm").apply { mkdirs() }.absolutePath
    val deviceCapabilities = LiteRtLmRuntimeCompatibility.detectDeviceCapabilities(appContext)
    val cpuCompatibilityError = deviceCapabilities.unsupportedReasons[AcceleratorBackend.CPU]

    var lastError: Exception? = null
    var lastCompatibilitySkipReason: String? = null
    for (attempt in attempts) {
      val usesCpu = attempt.textBackend == AcceleratorBackend.CPU ||
        attempt.visionBackend == AcceleratorBackend.CPU
      if (usesCpu && cpuCompatibilityError != null) {
        lastCompatibilitySkipReason = cpuCompatibilityError
        Log.w(
          TAG,
          "Skipping LiteRT-LM attempt text=${attempt.textBackend}, vision=${attempt.visionBackend}: $cpuCompatibilityError",
        )
        continue
      }
      val usesNpu = attempt.textBackend == AcceleratorBackend.NPU ||
        attempt.visionBackend == AcceleratorBackend.NPU
      val npuUnsupportedReason = deviceCapabilities.unsupportedReasons[AcceleratorBackend.NPU]
      if (usesNpu && npuUnsupportedReason != null) {
        lastCompatibilitySkipReason = npuUnsupportedReason
        Log.w(
          TAG,
          "Skipping LiteRT-LM attempt text=${attempt.textBackend}, vision=${attempt.visionBackend}: $npuUnsupportedReason",
        )
        continue
      }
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
        loadedModelFileKey = fileKey
        loadedModelFileName = modelFile.name
        activeAttempt = attempt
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

    if (lastCompatibilitySkipReason != null) {
      throw IllegalStateException(lastCompatibilitySkipReason, lastError)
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
    loadedModelFileKey = null
    loadedModelFileName = null
    activeAttempt = null
    activeHasNativeVision = false
    runCatching { currentEngine.close() }
  }

  private fun requireSceneJsonForTextOnly(
    sceneJson: String?,
    hadImage: Boolean,
  ): String {
    if (!sceneJson.isNullOrBlank()) return sceneJson
    error(
      if (hadImage) {
        "Native vision could not be initialized for the imported .litertlm model. Import a native vision model (such as Gemma 4 E2B) or switch to Mirage + LiteRT-LM."
      } else {
        "No structured scene JSON is available for text-only LiteRT-LM."
      },
    )
  }

  private fun AcceleratorBackend.toLiteRtBackend(): Backend = when (this) {
    AcceleratorBackend.CPU -> Backend.CPU()
    AcceleratorBackend.GPU -> Backend.GPU()
    AcceleratorBackend.NPU -> Backend.NPU(appContext.applicationInfo?.nativeLibraryDir.orEmpty())
  }

  private companion object {
    const val TAG = "SceneLensLiteRtLm"
  }
}
