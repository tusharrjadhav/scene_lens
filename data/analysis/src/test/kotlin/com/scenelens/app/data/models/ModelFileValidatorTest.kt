package com.scenelens.app.data.models

import com.scenelens.app.domain.model.ModelSlot
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelFileValidatorTest {
  @get:Rule
  val tempFolder = TemporaryFolder()

  @Test
  fun validateCopyIntegrity_acceptsCompleteLiteRtLmArchive() {
    val file = tempFolder.newFile("gemma.litertlm").apply {
      writeBytes("LITERTLM\u0001\u0000\u0000\u0000payload".encodeToByteArray())
    }

    ModelFileValidator.validateCopyIntegrity(
      slot = ModelSlot.LITERT_LM_MODEL,
      file = file,
      copiedBytes = file.length(),
      expectedSizeBefore = file.length(),
      expectedSizeAfter = file.length(),
    )
  }

  @Test
  fun validateCopyIntegrity_rejectsTruncatedCopy() {
    val file = tempFolder.newFile("gemma.litertlm").apply {
      writeBytes("LITERTLMpayload".encodeToByteArray())
    }

    assertThrows(IllegalStateException::class.java) {
      ModelFileValidator.validateCopyIntegrity(
        slot = ModelSlot.LITERT_LM_MODEL,
        file = file,
        copiedBytes = file.length(),
        expectedSizeBefore = file.length() + 1024L,
        expectedSizeAfter = file.length() + 1024L,
      )
    }
  }

  @Test
  fun validateCopyIntegrity_rejectsGrowingInProgressDownload() {
    val file = tempFolder.newFile("gemma.litertlm").apply {
      writeBytes("LITERTLMpayload".encodeToByteArray())
    }

    assertThrows(IllegalStateException::class.java) {
      ModelFileValidator.validateCopyIntegrity(
        slot = ModelSlot.LITERT_LM_MODEL,
        file = file,
        copiedBytes = file.length(),
        expectedSizeBefore = file.length(),
        expectedSizeAfter = file.length() + 4096L,
      )
    }
  }

  @Test
  fun validateCopyIntegrity_rejectsInvalidLiteRtLmMagicHeader() {
    val file = tempFolder.newFile("not-a-model.litertlm").apply {
      writeBytes("NOTMAGICpayload".encodeToByteArray())
    }

    assertThrows(IllegalArgumentException::class.java) {
      ModelFileValidator.validateCopyIntegrity(
        slot = ModelSlot.LITERT_LM_MODEL,
        file = file,
        copiedBytes = file.length(),
        expectedSizeBefore = file.length(),
        expectedSizeAfter = file.length(),
      )
    }
  }
}
