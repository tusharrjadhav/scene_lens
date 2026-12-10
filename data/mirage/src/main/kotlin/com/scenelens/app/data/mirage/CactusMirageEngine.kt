package com.scenelens.app.data.mirage

import android.graphics.Bitmap
import com.scenelens.app.domain.model.SceneAnalysis
import com.scenelens.app.domain.model.SceneAnalysisEngine
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

interface MirageVisionEngine {
  val isNativeAvailable: Boolean

  suspend fun analyze(
    bitmap: Bitmap,
    weightsPath: String,
    engineTag: SceneAnalysisEngine = SceneAnalysisEngine.MIRAGE_CACTUS,
  ): SceneAnalysis

  fun close()
}

class CactusMirageEngine(
  private val parser: MirageJsonParser = MirageJsonParser(),
) : MirageVisionEngine {
  // Cactus C API holds process-global state; serialize all native calls on one dedicated thread.
  private val executor = Executors.newSingleThreadExecutor { runnable ->
    Thread(runnable, "scenelens-cactus-mirage").apply { isDaemon = true }
  }
  private val dispatcher = executor.asCoroutineDispatcher()
  private val mutex = Mutex()

  private var loadedSignature: String? = null

  override val isNativeAvailable: Boolean
    get() = MirageNativeBridge.isAvailable()

  override suspend fun analyze(
    bitmap: Bitmap,
    weightsPath: String,
    engineTag: SceneAnalysisEngine,
  ): SceneAnalysis = mutex.withLock {
    withContext(dispatcher) {
      require(isNativeAvailable) {
        "Cactus native engine is unavailable on this device architecture (arm64-v8a required)."
      }

      val weightsFile = File(weightsPath)
      require(weightsFile.isFile && weightsFile.length() > 0L) {
        "Mirage weights file (mirage.cact) was not found. Import it in Models."
      }

      val signature = "${weightsFile.absolutePath}:${weightsFile.length()}:${weightsFile.lastModified()}"
      if (loadedSignature != signature) {
        val threadCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        MirageNativeBridge.setThreads(threadCount)
        MirageNativeBridge.load(weightsFile.readBytes())
        loadedSignature = signature
      }

      val rgbFrame = BitmapRgbConverter.fromBitmap(bitmap)
      val language = resolveSupportedLanguage(Locale.getDefault().language)
      val rawJson = MirageNativeBridge.describe(
        rgb = rgbFrame.bytes,
        width = rgbFrame.width,
        height = rgbFrame.height,
        optionsJson = DEFAULT_OPTIONS_JSON,
        language = language,
      )
      parser.parse(
        image = bitmap,
        rawJson = rawJson,
        engineUsed = engineTag,
      )
    }
  }

  override fun close() {
    executor.shutdown()
  }

  private fun resolveSupportedLanguage(isoCode: String): String =
    if (isoCode in SUPPORTED_LANGUAGES) isoCode else "en"

  private companion object {
    val SUPPORTED_LANGUAGES = setOf("en", "de", "fr", "es", "it", "nl", "pl")

    // Omit masks (saves buffer & latency) and reasoning trace (improves downstream LLM VQA accuracy).
    // Include position and description so Mirage surfaces colors, materials, states, and placement.
    // Use conf=0.4 to drop low-confidence split boxes while preserving real partially occluded objects.
    const val DEFAULT_OPTIONS_JSON =
      """{"sections":["scene","objects","regions","text","relations","events"],"fields":["bbox","score","position","description"],"conf":0.4}"""
  }
}
