package com.scenelens.app.data.models

import com.scenelens.app.domain.model.ModelSlot
import java.io.File

internal object ModelFileValidator {
  private val LITERT_LM_MAGIC = "LITERTLM".encodeToByteArray()

  fun validateCopyIntegrity(
    slot: ModelSlot,
    file: File,
    copiedBytes: Long,
    expectedSizeBefore: Long?,
    expectedSizeAfter: Long?,
  ) {
    require(copiedBytes > 0L && file.length() > 0L) {
      "The selected model file is empty."
    }
    if (expectedSizeBefore != null && expectedSizeBefore > 0L && copiedBytes != expectedSizeBefore) {
      throw IllegalStateException(
        "Model import was interrupted before all bytes were copied " +
          "($copiedBytes of $expectedSizeBefore bytes). Please try importing again.",
      )
    }
    if (expectedSizeAfter != null && expectedSizeAfter > 0L && expectedSizeAfter != copiedBytes) {
      throw IllegalStateException(
        "The source model file is still changing (likely still downloading or transferring). " +
          "Wait for the download to finish, then import it again.",
      )
    }
    if (slot == ModelSlot.LITERT_LM_MODEL) {
      validateLiteRtLmMagic(file)
    }
  }

  private fun validateLiteRtLmMagic(file: File) {
    val header = ByteArray(LITERT_LM_MAGIC.size)
    val bytesRead = file.inputStream().use { it.read(header) }
    if (bytesRead < LITERT_LM_MAGIC.size || !header.contentEquals(LITERT_LM_MAGIC)) {
      throw IllegalArgumentException(
        "This file is not a valid .litertlm model archive. Download a .litertlm model from LiteRT Community and try again.",
      )
    }
  }
}
