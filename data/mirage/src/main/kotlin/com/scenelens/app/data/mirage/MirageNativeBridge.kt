package com.scenelens.app.data.mirage

internal object MirageNativeBridge {
  private val libraryLoaded: Boolean = try {
    System.loadLibrary("miragejni")
    true
  } catch (_: UnsatisfiedLinkError) {
    false
  }

  fun isAvailable(): Boolean = libraryLoaded && nativeIsCactusLinked()

  fun setThreads(threads: Int) {
    if (libraryLoaded) {
      nativeSetThreads(threads)
    }
  }

  fun load(weightsBytes: ByteArray): Int {
    check(libraryLoaded) { "libmiragejni.so could not be loaded on this device." }
    return nativeLoad(weightsBytes)
  }

  fun describe(
    rgb: ByteArray,
    width: Int,
    height: Int,
    optionsJson: String? = null,
    language: String = "en",
  ): String {
    check(libraryLoaded) { "libmiragejni.so could not be loaded on this device." }
    return nativeDescribe(rgb, width, height, optionsJson, language)
  }

  private external fun nativeIsCactusLinked(): Boolean

  private external fun nativeSetThreads(threads: Int)

  private external fun nativeLoad(cact: ByteArray): Int

  private external fun nativeDescribe(
    rgb: ByteArray,
    width: Int,
    height: Int,
    optionsJson: String?,
    language: String?,
  ): String
}
