package com.scenelens.app.data.litertlm

internal object LiteRtLmErrorFormatter {
  fun isTruncatedOrCorruptFileError(error: Throwable?): Boolean {
    val message = error?.message.orEmpty().lowercase()
    return message.contains("offset <= file_size") ||
      message.contains("is greater than file size") ||
      message.contains("unexpected eof") ||
      message.contains("invalid magic") ||
      message.contains("corrupt")
  }

  fun formatInitializationError(fileName: String, error: Throwable?): String {
    val rawMessage = error?.message.orEmpty()
    val lower = rawMessage.lowercase()
    return when {
      isTruncatedOrCorruptFileError(error) ->
        "The imported model ($fileName) is incomplete or corrupted. Wait for the download to finish, then re-import it in Models."

      isOutOfMemoryError(lower) ->
        "Not enough memory to load $fileName. Try switching to CPU or importing a smaller .litertlm model in Models."

      rawMessage.isNotBlank() ->
        "Could not initialize LiteRT-LM ($fileName): ${extractConciseDetail(rawMessage)}"

      else -> "Could not initialize LiteRT-LM ($fileName)."
    }
  }

  fun formatInferenceError(fileName: String, error: Throwable?): String {
    val rawMessage = error?.message.orEmpty()
    val lower = rawMessage.lowercase()
    return when {
      isTruncatedOrCorruptFileError(error) ->
        "The imported model ($fileName) is incomplete or corrupted. Re-import it in Models."

      isOutOfMemoryError(lower) ->
        "Not enough memory to run $fileName on this image. Try switching to CPU or using a smaller .litertlm model in Models."

      isNpuDelegateError(lower) ->
        "NPU acceleration is not supported for $fileName on this device. Switch LiteRT-LM backend to GPU or CPU in Models."

      isGpuDelegateError(lower) ->
        "GPU acceleration is not supported for $fileName on this device. Switch LiteRT-LM backend to CPU in Models."

      rawMessage.isNotBlank() ->
        "LiteRT-LM failed while analyzing the image ($fileName): ${extractConciseDetail(rawMessage)}"

      else -> "LiteRT-LM failed while analyzing the image ($fileName)."
    }
  }

  private fun isOutOfMemoryError(lowerMessage: String): Boolean =
    lowerMessage.contains("out of memory") ||
      lowerMessage.contains("bad_alloc") ||
      lowerMessage.contains("failed to allocate") ||
      lowerMessage.contains("enomem")

  private fun isGpuDelegateError(lowerMessage: String): Boolean =
    lowerMessage.contains("createsharedmemorymanager") ||
      lowerMessage.contains("delegate_opengl") ||
      lowerMessage.contains("gpu_backend") ||
      lowerMessage.contains("litert_opengl") ||
      lowerMessage.contains("opencl") ||
      lowerMessage.contains("delegate application failure")

  private fun isNpuDelegateError(lowerMessage: String): Boolean =
    lowerMessage.contains("dispatch runtime") ||
      lowerMessage.contains("litertdispatch") ||
      lowerMessage.contains("npu_backend") ||
      lowerMessage.contains("hexagon") ||
      lowerMessage.contains("qnn")

  private fun extractConciseDetail(rawMessage: String): String =
    rawMessage
      .lineSequence()
      .map { it.trim().removePrefix("└").trim() }
      .lastOrNull { it.isNotBlank() && !it.startsWith("ERROR: [third_party/") }
      ?: rawMessage.lines().first().trim()
}
