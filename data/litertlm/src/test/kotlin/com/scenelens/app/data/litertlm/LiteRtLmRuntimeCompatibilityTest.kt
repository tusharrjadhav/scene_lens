package com.scenelens.app.data.litertlm

import com.scenelens.app.domain.model.AcceleratorBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteRtLmRuntimeCompatibilityTest {
  @Test
  fun checkCpuCompatibility_flagsAppleM4EmulatorAdvertisingSve2WithoutSve() {
    val appleM4EmulatorCpuInfo = """
      processor	: 0
      BogoMIPS	: 48.00
      Features	: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics sve2 flagm2 frint svei8mm svebf16 smei8i32
    """.trimIndent()

    val reason = LiteRtLmRuntimeCompatibility.checkCpuCompatibility(
      isEmulator = true,
      cpuInfoText = appleM4EmulatorCpuInfo,
    )

    assertNotNull(reason)
    assertTrue(reason!!.contains("physical Android device"))
  }

  @Test
  fun checkCpuCompatibility_allowsPhysicalDeviceEvenWithSve2() {
    val cpuInfo = "Features\t: fp asimd sve2 smei8i32"

    assertNull(
      LiteRtLmRuntimeCompatibility.checkCpuCompatibility(
        isEmulator = false,
        cpuInfoText = cpuInfo,
      ),
    )
  }

  @Test
  fun checkCpuCompatibility_allowsEmulatorWithStandardArm64OrFullSve() {
    val baselineEmulatorCpuInfo = "Features\t: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics"
    val fullSveEmulatorCpuInfo = "Features\t: fp asimd sve sve2"

    assertNull(
      LiteRtLmRuntimeCompatibility.checkCpuCompatibility(
        isEmulator = true,
        cpuInfoText = baselineEmulatorCpuInfo,
      ),
    )
    assertNull(
      LiteRtLmRuntimeCompatibility.checkCpuCompatibility(
        isEmulator = true,
        cpuInfoText = fullSveEmulatorCpuInfo,
      ),
    )
  }

  @Test
  fun isAndroidEmulator_distinguishesEmulatorFromPhysicalPixel() {
    assertTrue(
      LiteRtLmRuntimeCompatibility.isAndroidEmulator(
        fingerprint = "google/sdk_gphone64_arm64/emu64a:14/UE1A.230829.036.A4/12096271:user/release-keys",
        hardware = "ranchu",
        product = "sdk_gphone64_arm64",
        model = "sdk_gphone64_arm64",
        device = "emu64a",
      ),
    )
    assertFalse(
      LiteRtLmRuntimeCompatibility.isAndroidEmulator(
        fingerprint = "google/shiba/shiba:15/AP3A.241105.007/12470370:user/release-keys",
        hardware = "shiba",
        product = "shiba",
        model = "Pixel 8",
        device = "shiba",
      ),
    )
  }

  @Test
  fun evaluateDeviceCapabilities_reportsCpuGpuAndNpuWhenDispatchLibPresent() {
    val capabilities = LiteRtLmRuntimeCompatibility.evaluateDeviceCapabilities(
      isEmulator = false,
      cpuInfoText = "Features\t: fp asimd",
      glEsVersion = 0x00030002,
      hasOpenClLibrary = true,
      npuDispatchLibraries = listOf("libLiteRtDispatch_Qualcomm.so"),
      socManufacturer = "QTI",
      socModel = "SM8750",
    )

    assertEquals(
      setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU, AcceleratorBackend.NPU),
      capabilities.supportedBackends,
    )
    assertEquals("Qualcomm", capabilities.npuVendor)
    assertEquals("SM8750", capabilities.socName)
  }

  @Test
  fun evaluateDeviceCapabilities_disablesNpuWhenDispatchRuntimeAbsentOnPhysicalDevice() {
    val capabilities = LiteRtLmRuntimeCompatibility.evaluateDeviceCapabilities(
      isEmulator = false,
      cpuInfoText = "Features\t: fp asimd",
      glEsVersion = 0x00030002,
      hasOpenClLibrary = true,
      npuDispatchLibraries = emptyList(),
      socManufacturer = "Google",
      socModel = "Tensor",
    )

    assertEquals(
      setOf(AcceleratorBackend.CPU, AcceleratorBackend.GPU),
      capabilities.supportedBackends,
    )
    assertNotNull(capabilities.unsupportedReasons[AcceleratorBackend.NPU])
    assertEquals("Google Tensor", capabilities.npuVendor)
  }

  @Test
  fun evaluateDeviceCapabilities_disablesGpuAndNpuOnEmulator() {
    val capabilities = LiteRtLmRuntimeCompatibility.evaluateDeviceCapabilities(
      isEmulator = true,
      cpuInfoText = "Features\t: fp asimd",
      glEsVersion = 0x00030002,
      hasOpenClLibrary = false,
      npuDispatchLibraries = emptyList(),
      socManufacturer = "",
      socModel = "emu64a",
    )

    assertEquals(setOf(AcceleratorBackend.CPU), capabilities.supportedBackends)
    assertNotNull(capabilities.unsupportedReasons[AcceleratorBackend.GPU])
    assertNotNull(capabilities.unsupportedReasons[AcceleratorBackend.NPU])
  }
}
