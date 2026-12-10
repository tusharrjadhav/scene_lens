package com.scenelens.app.data.litertlm

import android.util.Log
import com.google.ai.edge.litertlm.BackendType
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import com.scenelens.app.domain.model.AcceleratorBackend
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class LiteRtLmModelCapabilities(
  val supportsNativeVision: Boolean,
  val supportedVisionBackends: Set<AcceleratorBackend> = emptySet(),
)

internal data class LiteRtLmBackendAttempt(
  val textBackend: AcceleratorBackend,
  val visionBackend: AcceleratorBackend?,
)

object LiteRtLmModelInspector {
  private const val HEADER_SCAN_BYTES = 64 * 1024
  private const val LITERTLM_MAGIC = "LITERTLM"
  private val VISION_HEADER_MARKERS = listOf(
    "tf_lite_vision_encoder",
    "tf_lite_vision_adapter",
    "vision_encoder",
  )

  private val cache = ConcurrentHashMap<String, LiteRtLmModelCapabilities>()

  fun supportsNativeVision(modelPath: String): Boolean =
    inspect(modelPath).supportsNativeVision

  fun inspect(modelPath: String): LiteRtLmModelCapabilities {
    val file = File(modelPath)
    if (!file.isFile || file.length() <= 0L) {
      return LiteRtLmModelCapabilities(supportsNativeVision = false)
    }

    val cacheKey = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
    cache[cacheKey]?.let { return it }

    val detected = SdkModelInfoReader.inspect(file) ?: inspectHeaderBytes(file)
    cache[cacheKey] = detected
    return detected
  }

  internal fun inspectHeaderBytes(file: File): LiteRtLmModelCapabilities {
    val headerBytes = runCatching {
      val toRead = minOf(file.length(), HEADER_SCAN_BYTES.toLong()).toInt()
      if (toRead < LITERTLM_MAGIC.length) return LiteRtLmModelCapabilities(supportsNativeVision = false)
      ByteArray(toRead).also { buffer ->
        file.inputStream().use { input ->
          var offset = 0
          while (offset < toRead) {
            val read = input.read(buffer, offset, toRead - offset)
            if (read <= 0) break
            offset += read
          }
        }
      }
    }.getOrNull() ?: return LiteRtLmModelCapabilities(supportsNativeVision = false)

    val ascii = String(headerBytes, Charsets.ISO_8859_1)
    if (!ascii.startsWith(LITERTLM_MAGIC)) {
      return LiteRtLmModelCapabilities(supportsNativeVision = false)
    }

    val hasVisionSection = VISION_HEADER_MARKERS.any { marker ->
      ascii.contains(marker, ignoreCase = true)
    }
    return LiteRtLmModelCapabilities(
      supportsNativeVision = hasVisionSection,
      supportedVisionBackends = if (hasVisionSection) {
        setOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU)
      } else {
        emptySet()
      },
    )
  }

  internal fun buildInitPlan(
    requestedBackend: AcceleratorBackend,
    capabilities: LiteRtLmModelCapabilities,
  ): List<LiteRtLmBackendAttempt> {
    val attempts = LinkedHashSet<LiteRtLmBackendAttempt>()
    val textBackends = when (requestedBackend) {
      AcceleratorBackend.GPU -> listOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU)
      AcceleratorBackend.CPU -> listOf(AcceleratorBackend.CPU)
    }

    if (capabilities.supportsNativeVision) {
      val allowedVision = capabilities.supportedVisionBackends.ifEmpty {
        setOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU)
      }
      val preferredVisionOrder = when (requestedBackend) {
        AcceleratorBackend.GPU -> listOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU)
        AcceleratorBackend.CPU -> listOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU)
      }.filter { it in allowedVision }

      for (textBackend in textBackends) {
        for (visionBackend in preferredVisionOrder) {
          attempts += LiteRtLmBackendAttempt(
            textBackend = textBackend,
            visionBackend = visionBackend,
          )
        }
      }
    }

    // Always include text-only fallback so an unsupported vision backend never blocks Q&A.
    for (textBackend in textBackends) {
      attempts += LiteRtLmBackendAttempt(
        textBackend = textBackend,
        visionBackend = null,
      )
    }
    return attempts.toList()
  }
}

private object SdkModelInfoReader {
  private const val TAG = "SceneLensLiteRtLm"

  fun inspect(file: File): LiteRtLmModelCapabilities? = try {
    ModelInfo.from(file.absolutePath).use { info ->
      val supportsVision = info.inputModalities().vision
      val visionBackends = if (supportsVision) {
        mapSupportedBackends(info.supportedBackends(Modality.VISION))
      } else {
        emptySet()
      }
      runCatching {
        Log.d(
          TAG,
          "ModelInfo(${file.name}): vision=$supportsVision, visionBackends=$visionBackends",
        )
      }
      LiteRtLmModelCapabilities(
        supportsNativeVision = supportsVision,
        supportedVisionBackends = visionBackends,
      )
    }
  } catch (error: Throwable) {
    runCatching {
      Log.w(TAG, "ModelInfo inspection unavailable for ${file.name}; using header check", error)
    }
    null
  }

  private fun mapSupportedBackends(backends: List<BackendType>): Set<AcceleratorBackend> {
    val mapped = linkedSetOf<AcceleratorBackend>()
    for (backend in backends) {
      when (backend) {
        BackendType.GPU -> mapped += AcceleratorBackend.GPU
        BackendType.CPU -> mapped += AcceleratorBackend.CPU
        else -> Unit
      }
    }
    return mapped.ifEmpty { setOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU) }
  }
}
