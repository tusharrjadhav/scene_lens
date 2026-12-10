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

      lower.contains("out of memory") ||
        lower.contains("bad_alloc") ||
        lower.contains("failed to allocate") ||
        lower.contains("enomem") ->
        "Not enough memory to load $fileName. Try switching to CPU or importing a smaller .litertlm model in Models."

      rawMessage.isNotBlank() -> {
        val conciseDetail = rawMessage
          .lineSequence()
          .map { it.trim().removePrefix("└").trim() }
          .lastOrNull { it.isNotBlank() && !it.startsWith("ERROR: [third_party/") }
          ?: rawMessage.lines().first().trim()
        "Could not initialize LiteRT-LM ($fileName): $conciseDetail"
      }

      else -> "Could not initialize LiteRT-LM ($fileName)."
    }
  }
}
