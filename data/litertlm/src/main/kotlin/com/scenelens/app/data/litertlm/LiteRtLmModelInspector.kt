package com.scenelens.app.data.litertlm

import android.util.Log
import com.google.ai.edge.litertlm.BackendType
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.NpuBrand
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.LiteRtLmModelMetadata
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class LiteRtLmModelCapabilities(
  val supportsNativeVision: Boolean,
  val supportedTextBackends: Set<AcceleratorBackend> = setOf(
    AcceleratorBackend.CPU,
    AcceleratorBackend.GPU,
  ),
  val supportedVisionBackends: Set<AcceleratorBackend> = emptySet(),
  val npuVendor: String? = null,
  val npuSocName: String? = null,
) {
  fun toDomainMetadata(): LiteRtLmModelMetadata = LiteRtLmModelMetadata(
    supportsNativeVision = supportsNativeVision,
    supportedBackends = supportedTextBackends,
    npuVendor = npuVendor,
    npuSocName = npuSocName,
  )
}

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
  private val NPU_HEADER_MARKERS = listOf(
    "tf_lite_npu",
    "litert_npu",
    "dispatch_graph",
    "qnn_context",
    "google_tensor",
    "mediatek",
  )

  private val cache = ConcurrentHashMap<String, LiteRtLmModelCapabilities>()

  fun supportsNativeVision(modelPath: String): Boolean =
    inspect(modelPath).supportsNativeVision

  fun inspectMetadata(modelPath: String): LiteRtLmModelMetadata =
    inspect(modelPath).toDomainMetadata()

  fun inspect(modelPath: String): LiteRtLmModelCapabilities {
    val file = File(modelPath)
    if (!file.isFile || file.length() <= 0L) {
      return LiteRtLmModelCapabilities(
        supportsNativeVision = false,
        supportedTextBackends = emptySet(),
      )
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
      if (toRead < LITERTLM_MAGIC.length) {
        return LiteRtLmModelCapabilities(
          supportsNativeVision = false,
          supportedTextBackends = emptySet(),
        )
      }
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
    }.getOrNull() ?: return LiteRtLmModelCapabilities(
      supportsNativeVision = false,
      supportedTextBackends = emptySet(),
    )

    val ascii = String(headerBytes, Charsets.ISO_8859_1)
    if (!ascii.startsWith(LITERTLM_MAGIC)) {
      return LiteRtLmModelCapabilities(
        supportsNativeVision = false,
        supportedTextBackends = emptySet(),
      )
    }

    val hasVisionSection = VISION_HEADER_MARKERS.any { marker ->
      ascii.contains(marker, ignoreCase = true)
    }
    val hasNpuHint = NPU_HEADER_MARKERS.any { marker ->
      ascii.contains(marker, ignoreCase = true) || file.name.contains(marker, ignoreCase = true)
    }
    val textBackends = linkedSetOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU).apply {
      if (hasNpuHint) add(AcceleratorBackend.NPU)
    }
    return LiteRtLmModelCapabilities(
      supportsNativeVision = hasVisionSection,
      supportedTextBackends = textBackends,
      supportedVisionBackends = if (hasVisionSection) {
        linkedSetOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU).apply {
          if (hasNpuHint) add(AcceleratorBackend.NPU)
        }
      } else {
        emptySet()
      },
    )
  }

  internal fun buildInitPlan(
    requestedBackend: AcceleratorBackend,
    capabilities: LiteRtLmModelCapabilities,
    excludedAttempts: Set<LiteRtLmBackendAttempt> = emptySet(),
    includeTextOnlyFallback: Boolean = true,
  ): List<LiteRtLmBackendAttempt> {
    val attempts = LinkedHashSet<LiteRtLmBackendAttempt>()
    val allowedText = capabilities.supportedTextBackends.ifEmpty {
      setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU)
    }
    val rawTextOrder = when (requestedBackend) {
      AcceleratorBackend.NPU -> listOf(
        AcceleratorBackend.NPU,
        AcceleratorBackend.GPU,
        AcceleratorBackend.CPU,
      )
      AcceleratorBackend.GPU -> listOf(
        AcceleratorBackend.GPU,
        AcceleratorBackend.CPU,
      )
      AcceleratorBackend.CPU -> listOf(AcceleratorBackend.CPU)
    }
    val textBackends = rawTextOrder.filter { it in allowedText }.ifEmpty {
      listOf(requestedBackend)
    }

    if (capabilities.supportsNativeVision) {
      val allowedVision = capabilities.supportedVisionBackends.ifEmpty {
        setOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU)
      }
      for (textBackend in textBackends) {
        // Match the text backend first so a device where GPU/NPU text init already failed does not
        // initialize a mismatched vision backend and fail lazily on the first image frame.
        val visionOrder = when (textBackend) {
          AcceleratorBackend.NPU -> listOf(
            AcceleratorBackend.NPU,
            AcceleratorBackend.GPU,
            AcceleratorBackend.CPU,
          )
          AcceleratorBackend.GPU -> listOf(
            AcceleratorBackend.GPU,
            AcceleratorBackend.CPU,
          )
          AcceleratorBackend.CPU -> if (requestedBackend == AcceleratorBackend.CPU) {
            listOf(AcceleratorBackend.CPU)
          } else {
            listOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU)
          }
        }.filter { it in allowedVision }

        for (visionBackend in visionOrder) {
          val candidate = LiteRtLmBackendAttempt(
            textBackend = textBackend,
            visionBackend = visionBackend,
          )
          if (candidate !in excludedAttempts) {
            attempts += candidate
          }
        }
      }
    }

    if (includeTextOnlyFallback) {
      // Keep text-only fallback so an unsupported vision backend never blocks Mirage + LiteRT-LM Q&A.
      for (textBackend in textBackends) {
        val candidate = LiteRtLmBackendAttempt(
          textBackend = textBackend,
          visionBackend = null,
        )
        if (candidate !in excludedAttempts) {
          attempts += candidate
        }
      }
    }
    return attempts.toList()
  }
}

private object SdkModelInfoReader {
  private const val TAG = "SceneLensLiteRtLm"

  fun inspect(file: File): LiteRtLmModelCapabilities? = try {
    ModelInfo.from(file.absolutePath).use { info ->
      val supportsVision = info.inputModalities().vision
      val textBackends = mapSupportedBackends(
        backends = info.supportedBackends(Modality.TEXT),
        defaultFallback = setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU),
      )
      val visionBackends = if (supportsVision) {
        mapSupportedBackends(
          backends = info.supportedBackends(Modality.VISION),
          defaultFallback = setOf(AcceleratorBackend.GPU, AcceleratorBackend.CPU),
        )
      } else {
        emptySet()
      }
      val npuVendor = mapNpuBrand(info.npuBrand(Modality.TEXT))
        ?: if (supportsVision) mapNpuBrand(info.npuBrand(Modality.VISION)) else null
      val socName = info.socName(Modality.TEXT)?.trim().orEmpty().ifEmpty {
        if (supportsVision) info.socName(Modality.VISION)?.trim().orEmpty() else ""
      }.ifEmpty { null }

      runCatching {
        Log.i(
          TAG,
          "ModelInfo(${file.name}): vision=$supportsVision, textBackends=$textBackends, visionBackends=$visionBackends, npuVendor=$npuVendor, socName=$socName",
        )
      }
      LiteRtLmModelCapabilities(
        supportsNativeVision = supportsVision,
        supportedTextBackends = textBackends,
        supportedVisionBackends = visionBackends,
        npuVendor = npuVendor,
        npuSocName = socName,
      )
    }
  } catch (error: Throwable) {
    runCatching {
      Log.w(TAG, "ModelInfo inspection unavailable for ${file.name}; using header check", error)
    }
    null
  }

  private fun mapSupportedBackends(
    backends: List<BackendType>,
    defaultFallback: Set<AcceleratorBackend>,
  ): Set<AcceleratorBackend> {
    val mapped = linkedSetOf<AcceleratorBackend>()
    for (backend in backends) {
      when (backend) {
        BackendType.CPU -> mapped += AcceleratorBackend.CPU
        BackendType.GPU -> mapped += AcceleratorBackend.GPU
        BackendType.NPU -> mapped += AcceleratorBackend.NPU
      }
    }
    return mapped.ifEmpty { defaultFallback }
  }

  private fun mapNpuBrand(brand: NpuBrand): String? = when (brand) {
    NpuBrand.QUALCOMM -> "Qualcomm"
    NpuBrand.GOOGLE_TENSOR -> "Google Tensor"
    NpuBrand.MEDIATEK -> "MediaTek"
    NpuBrand.SAMSUNG -> "Samsung"
    NpuBrand.INTEL -> "Intel"
    NpuBrand.UNKNOWN -> null
  }
}
