package com.scenelens.app.data.litertlm

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.DeviceAcceleratorCapabilities
import java.io.File

object LiteRtLmRuntimeCompatibility {
  private const val SME_FEATURE_PREFIX = "sme"
  private const val MIN_OPENGLES_VERSION_3_1 = 0x00030001
  private const val LITERT_DISPATCH_LIB_PREFIX = "libLiteRtDispatch_"
  private val OPENCL_LIBRARY_PATHS = listOf(
    "/vendor/lib64/libOpenCL.so",
    "/vendor/lib64/libOpenCL-pixel.so",
    "/system/vendor/lib64/libOpenCL.so",
    "/vendor/lib64/libOpenCL-car.so",
    "/system/lib64/libOpenCL.so",
  )
  private val SYSTEM_NPU_DISPATCH_DIRS = listOf(
    "/vendor/lib64",
    "/system/vendor/lib64",
    "/odm/lib64",
  )

  fun detectDeviceCapabilities(context: Context): DeviceAcceleratorCapabilities {
    val appContext = context.applicationContext
    val isEmulator = isAndroidEmulator(
      fingerprint = Build.FINGERPRINT.orEmpty(),
      hardware = Build.HARDWARE.orEmpty(),
      product = Build.PRODUCT.orEmpty(),
      model = Build.MODEL.orEmpty(),
      device = Build.DEVICE.orEmpty(),
    )
    val cpuInfoText = runCatching { File("/proc/cpuinfo").readText() }.getOrDefault("")
    val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val glEsVersion = runCatching {
      activityManager?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
    }.getOrDefault(0)
    val hasOpenCl = OPENCL_LIBRARY_PATHS.any { path ->
      runCatching { File(path).exists() }.getOrDefault(false)
    }

    val dispatchLibraries = findNpuDispatchLibraries(appContext.applicationInfo?.nativeLibraryDir)
    val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      Build.SOC_MANUFACTURER.orEmpty()
    } else {
      ""
    }
    val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      Build.SOC_MODEL.orEmpty()
    } else {
      Build.HARDWARE.orEmpty()
    }

    return evaluateDeviceCapabilities(
      isEmulator = isEmulator,
      cpuInfoText = cpuInfoText,
      glEsVersion = glEsVersion,
      hasOpenClLibrary = hasOpenCl,
      npuDispatchLibraries = dispatchLibraries,
      socManufacturer = socManufacturer,
      socModel = socModel,
    )
  }

  fun cpuIncompatibilityReason(): String? {
    val isEmulator = isAndroidEmulator(
      fingerprint = Build.FINGERPRINT.orEmpty(),
      hardware = Build.HARDWARE.orEmpty(),
      product = Build.PRODUCT.orEmpty(),
      model = Build.MODEL.orEmpty(),
      device = Build.DEVICE.orEmpty(),
    )
    if (!isEmulator) return null

    val cpuInfo = runCatching { File("/proc/cpuinfo").readText() }.getOrNull() ?: return null
    return checkCpuCompatibility(isEmulator = true, cpuInfoText = cpuInfo)
  }

  internal fun evaluateDeviceCapabilities(
    isEmulator: Boolean,
    cpuInfoText: String,
    glEsVersion: Int,
    hasOpenClLibrary: Boolean,
    npuDispatchLibraries: List<String>,
    socManufacturer: String,
    socModel: String,
  ): DeviceAcceleratorCapabilities {
    val supported = linkedSetOf<AcceleratorBackend>()
    val reasons = linkedMapOf<AcceleratorBackend, String>()

    val cpuError = checkCpuCompatibility(isEmulator = isEmulator, cpuInfoText = cpuInfoText)
    if (cpuError == null) {
      supported += AcceleratorBackend.CPU
    } else {
      reasons[AcceleratorBackend.CPU] = cpuError
    }

    if (isEmulator) {
      reasons[AcceleratorBackend.GPU] =
        "LiteRT GPU acceleration is unavailable on Android emulators."
    } else if (hasOpenClLibrary || glEsVersion >= MIN_OPENGLES_VERSION_3_1) {
      supported += AcceleratorBackend.GPU
    } else {
      reasons[AcceleratorBackend.GPU] =
        "Requires OpenCL or OpenGL ES 3.1+ GPU support on this device."
    }

    val detectedVendor = detectNpuVendor(
      dispatchLibraries = npuDispatchLibraries,
      socManufacturer = socManufacturer,
      socModel = socModel,
    )
    val normalizedSoc = socModel.trim().ifEmpty { null }
    if (isEmulator) {
      reasons[AcceleratorBackend.NPU] =
        "NPU acceleration is unavailable on Android emulators."
    } else if (npuDispatchLibraries.isNotEmpty()) {
      supported += AcceleratorBackend.NPU
    } else {
      reasons[AcceleratorBackend.NPU] =
        "LiteRT NPU dispatch runtime is not available on this device."
    }

    return DeviceAcceleratorCapabilities(
      supportedBackends = supported,
      unsupportedReasons = reasons,
      npuVendor = detectedVendor,
      socName = normalizedSoc,
    )
  }

  internal fun isAndroidEmulator(
    fingerprint: String,
    hardware: String,
    product: String,
    model: String,
    device: String,
  ): Boolean {
    val lowerFingerprint = fingerprint.lowercase()
    val lowerHardware = hardware.lowercase()
    val lowerProduct = product.lowercase()
    val lowerModel = model.lowercase()
    val lowerDevice = device.lowercase()
    return lowerFingerprint.contains("generic") ||
      lowerFingerprint.contains("emulator") ||
      lowerHardware.contains("ranchu") ||
      lowerHardware.contains("goldfish") ||
      lowerProduct.contains("sdk_gphone") ||
      lowerProduct.contains("emulator") ||
      lowerModel.contains("emulator") ||
      lowerModel.contains("sdk_gphone") ||
      lowerDevice.startsWith("emu64")
  }

  internal fun checkCpuCompatibility(
    isEmulator: Boolean,
    cpuInfoText: String,
  ): String? {
    if (!isEmulator) return null
    if (!hasUnsupportedEmulatorSve2(cpuInfoText)) return null
    return "LiteRT-LM CPU inference is incompatible with this ARM64 emulator (advertises SVE2 without non-streaming SVE, which triggers a native LiteRT crash). Test LiteRT-LM on a physical Android device, or switch to ML Kit or Mirage (Cactus) on the emulator."
  }

  internal fun hasUnsupportedEmulatorSve2(cpuInfoText: String): Boolean {
    val featuresLine = cpuInfoText
      .lineSequence()
      .firstOrNull { it.trimStart().startsWith("Features", ignoreCase = true) }
      ?: return false
    val tokens = featuresLine
      .substringAfter(':', missingDelimiterValue = "")
      .trim()
      .split(Regex("\\s+"))
      .map { it.lowercase() }
      .toSet()

    val hasNonStreamingSve = "sve" in tokens
    val hasSve2 = "sve2" in tokens
    val hasSme = tokens.any { it.startsWith(SME_FEATURE_PREFIX) }
    // Apple Silicon M4 Hypervisor/QEMU Android emulators advertise sve2/sme* in HWCAP2 without
    // non-streaming SVE, causing XNNPACK in libLiteRt.so to crash with SIGILL on `ptrue`.
    return !hasNonStreamingSve && (hasSve2 || hasSme)
  }

  private fun findNpuDispatchLibraries(nativeLibraryDir: String?): List<String> {
    val searchDirs = buildList {
      if (!nativeLibraryDir.isNullOrBlank()) add(nativeLibraryDir)
      addAll(SYSTEM_NPU_DISPATCH_DIRS)
    }
    return searchDirs
      .flatMap { dir ->
        runCatching {
          File(dir)
            .listFiles()
            ?.map { it.name }
            ?.filter { it.startsWith(LITERT_DISPATCH_LIB_PREFIX) && it.endsWith(".so") }
            .orEmpty()
        }.getOrDefault(emptyList())
      }
      .distinct()
  }

  private fun detectNpuVendor(
    dispatchLibraries: List<String>,
    socManufacturer: String,
    socModel: String,
  ): String? {
    val combined = (dispatchLibraries + listOf(socManufacturer, socModel))
      .joinToString(" ")
      .lowercase()
    return when {
      combined.contains("qualcomm") || combined.contains("qcom") || combined.contains("snapdragon") -> "Qualcomm"
      combined.contains("googletensor") || combined.contains("google") || combined.contains("tensor") -> "Google Tensor"
      combined.contains("mediatek") || combined.contains("mtk") -> "MediaTek"
      combined.contains("samsung") || combined.contains("exynos") -> "Samsung"
      combined.contains("intel") -> "Intel"
      else -> null
    }
  }
}
