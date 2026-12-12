package com.scenelens.app.data.litertlm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiteRtLmErrorFormatterTest {
  @Test
  fun formatInitializationError_explainsTruncatedModelOffsetFailure() {
    val nativeError = RuntimeException(
      "Failed to create engine: UNKNOWN: ERROR: [third_party/odml/litert_lm/runtime/executor/llm_litert_compiled_model_executor_factory.cc:278]\n" +
        "└ RET_CHECK failure (third_party/odml/litert_lm/support/util/memory_mapped_file_posix.cc:109) " +
        "offset <= file_size (1725530112 vs. 959526504) Offset (1725530112) is greater than file size (959526504).",
    )

    assertTrue(LiteRtLmErrorFormatter.isTruncatedOrCorruptFileError(nativeError))
    val formatted = LiteRtLmErrorFormatter.formatInitializationError(
      fileName = "gemma-4-E2B-it.litertlm",
      error = nativeError,
    )
    assertTrue(formatted.contains("incomplete or corrupted"))
    assertTrue(formatted.contains("re-import"))
    assertFalse(formatted.contains("third_party/odml"))
  }

  @Test
  fun formatInitializationError_explainsOutOfMemoryFailure() {
    val oomError = RuntimeException("Failed to allocate tensor buffer: out of memory")

    assertFalse(LiteRtLmErrorFormatter.isTruncatedOrCorruptFileError(oomError))
    val formatted = LiteRtLmErrorFormatter.formatInitializationError(
      fileName = "gemma-4-E2B-it.litertlm",
      error = oomError,
    )
    assertTrue(formatted.contains("Not enough memory"))
    assertTrue(formatted.contains("CPU"))
  }

  @Test
  fun formatInferenceError_explainsOpenGlDelegateFailureWithoutNativePaths() {
    val delegateError = RuntimeException(
      "ERROR: [third_party/odml/litert/ml_drift/delegate/delegate_opengl.cc:217]\n" +
        "└ UNIMPLEMENTED: CreateSharedMemoryManager is not implemented.",
    )

    val formatted = LiteRtLmErrorFormatter.formatInferenceError(
      fileName = "gemma-4-E2B-it.litertlm",
      error = delegateError,
    )

    assertTrue(formatted.contains("GPU acceleration is not supported"))
    assertTrue(formatted.contains("CPU"))
    assertFalse(formatted.contains("third_party/odml"))
  }

  @Test
  fun formatInferenceError_explainsNpuDelegateFailureWithoutNativePaths() {
    val delegateError = RuntimeException(
      "ERROR: [third_party/odml/litert/runtime/dispatch/dispatch_delegate.cc:94]\n" +
        "└ UNAVAILABLE: Failed to load LiteRtDispatch runtime for NPU_BACKEND.",
    )

    val formatted = LiteRtLmErrorFormatter.formatInferenceError(
      fileName = "gemma-4-E2B-it.litertlm",
      error = delegateError,
    )

    assertTrue(formatted.contains("NPU acceleration is not supported"))
    assertTrue(formatted.contains("GPU or CPU"))
    assertFalse(formatted.contains("third_party/odml"))
  }
}
