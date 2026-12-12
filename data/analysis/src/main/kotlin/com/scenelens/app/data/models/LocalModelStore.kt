package com.scenelens.app.data.models

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.scenelens.app.domain.ModelRepository
import com.scenelens.app.domain.model.DeviceAcceleratorCapabilities
import com.scenelens.app.domain.model.LiteRtLmModelMetadata
import com.scenelens.app.domain.model.LocalModelAsset
import com.scenelens.app.domain.model.ModelProvisioningState
import com.scenelens.app.domain.model.ModelSlot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class LocalModelStore(
  context: Context,
  private val isMirageNativeAvailable: () -> Boolean,
  private val inspectLiteRtLmModel: (String) -> LiteRtLmModelMetadata = { LiteRtLmModelMetadata() },
  private val detectDeviceAccelerators: () -> DeviceAcceleratorCapabilities = {
    DeviceAcceleratorCapabilities()
  },
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ModelRepository {
  private val appContext = context.applicationContext
  private val modelsDir: File = File(appContext.filesDir, MODELS_DIRECTORY)

  private val _provisioningState = MutableStateFlow(readCurrentState())
  override val provisioningState: StateFlow<ModelProvisioningState> = _provisioningState.asStateFlow()

  override suspend fun importModel(
    slot: ModelSlot,
    sourceUri: Uri,
  ): LocalModelAsset = withContext(dispatcher) {
    val sourceMetadataBefore = querySourceMetadata(sourceUri)
    val displayName = sourceMetadataBefore.displayName ?: defaultFileNameFor(slot)
    val sanitizedName = sanitizeFileName(displayName, slot)
    val expectedExt = expectedExtensionFor(slot)
    require(sanitizedName.lowercase().endsWith(expectedExt)) {
      "Select a $expectedExt model file for ${slotLabel(slot)}."
    }

    val slotDir = slotDirectory(slot).apply { mkdirs() }
    val expectedSizeBefore = sourceMetadataBefore.sizeBytes
    if (expectedSizeBefore != null && expectedSizeBefore > 0L && slotDir.usableSpace < expectedSizeBefore) {
      error("Not enough free storage on this device to import $sanitizedName.")
    }

    val tempFile = File(slotDir, "$sanitizedName.tmp")
    val destination = File(slotDir, sanitizedName)

    try {
      val input = appContext.contentResolver.openInputStream(sourceUri)
        ?: error("Could not read the selected model file.")
      val copiedBytes = input.use { source ->
        tempFile.outputStream().use { out ->
          val total = source.copyTo(out, bufferSize = COPY_BUFFER_BYTES)
          out.flush()
          runCatching { out.fd.sync() }
          total
        }
      }

      val expectedSizeAfter = querySourceMetadata(sourceUri).sizeBytes
      ModelFileValidator.validateCopyIntegrity(
        slot = slot,
        file = tempFile,
        copiedBytes = copiedBytes,
        expectedSizeBefore = expectedSizeBefore,
        expectedSizeAfter = expectedSizeAfter,
      )

      // Keep one active file per slot so large LLM weights do not accumulate on disk.
      slotDir.listFiles()
        ?.filter { it.isFile && it != tempFile }
        ?.forEach { it.delete() }

      if (!tempFile.renameTo(destination)) {
        tempFile.copyTo(destination, overwrite = true)
        tempFile.delete()
      }

      val metadata = if (slot == ModelSlot.LITERT_LM_MODEL) {
        inspectLiteRtLmModel(destination.absolutePath)
      } else {
        null
      }
      val asset = LocalModelAsset(
        slot = slot,
        fileName = destination.name,
        absolutePath = destination.absolutePath,
        sizeBytes = destination.length(),
        supportsNativeVision = metadata?.supportsNativeVision == true,
        supportedBackends = metadata?.supportedBackends ?: emptySet(),
        npuVendor = metadata?.npuVendor,
        npuSocName = metadata?.npuSocName,
      )
      _provisioningState.value = readCurrentState()
      asset
    } catch (error: Exception) {
      tempFile.delete()
      throw error
    }
  }

  override suspend fun removeModel(slot: ModelSlot) = withContext(dispatcher) {
    slotDirectory(slot).listFiles()?.forEach { it.delete() }
    // Also remove legacy/adb-pushed root files matching this slot's extension if present.
    val ext = expectedExtensionFor(slot)
    modelsDir.listFiles()
      ?.filter { it.isFile && it.name.lowercase().endsWith(ext) }
      ?.forEach { it.delete() }
    _provisioningState.value = readCurrentState()
  }

  override fun refresh() {
    _provisioningState.value = readCurrentState()
  }

  private fun readCurrentState(): ModelProvisioningState = ModelProvisioningState(
    isMirageNativeAvailable = isMirageNativeAvailable(),
    supportedAbiHint = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" },
    mirageWeights = findAssetForSlot(ModelSlot.MIRAGE_WEIGHTS),
    liteRtLmModel = findAssetForSlot(ModelSlot.LITERT_LM_MODEL),
    deviceAccelerators = detectDeviceAccelerators(),
  )

  private fun findAssetForSlot(slot: ModelSlot): LocalModelAsset? {
    val ext = expectedExtensionFor(slot)
    val candidates = buildList {
      slotDirectory(slot).listFiles()?.let(::addAll)
      modelsDir.listFiles()?.let(::addAll)
      appContext.filesDir.listFiles()?.let(::addAll)
    }
    val match = candidates
      .filter { it.isFile && it.length() > 0L && it.name.lowercase().endsWith(ext) }
      .maxByOrNull { it.lastModified() }
      ?: return null

    val metadata = if (slot == ModelSlot.LITERT_LM_MODEL) {
      inspectLiteRtLmModel(match.absolutePath)
    } else {
      null
    }
    return LocalModelAsset(
      slot = slot,
      fileName = match.name,
      absolutePath = match.absolutePath,
      sizeBytes = match.length(),
      supportsNativeVision = metadata?.supportsNativeVision == true,
      supportedBackends = metadata?.supportedBackends ?: emptySet(),
      npuVendor = metadata?.npuVendor,
      npuSocName = metadata?.npuSocName,
    )
  }

  private fun slotDirectory(slot: ModelSlot): File = when (slot) {
    ModelSlot.MIRAGE_WEIGHTS -> File(modelsDir, "mirage")
    ModelSlot.LITERT_LM_MODEL -> File(modelsDir, "litertlm")
  }

  private fun querySourceMetadata(uri: Uri): SourceMetadata {
    appContext.contentResolver.query(
      uri,
      arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
      null,
      null,
      null,
    )?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        val displayName = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
          cursor.getString(nameIndex)
        } else {
          null
        }
        val sizeBytes = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
          cursor.getLong(sizeIndex).takeIf { it > 0L }
        } else {
          null
        }
        return SourceMetadata(
          displayName = displayName ?: uri.lastPathSegment?.substringAfterLast('/'),
          sizeBytes = sizeBytes,
        )
      }
    }
    return SourceMetadata(
      displayName = uri.lastPathSegment?.substringAfterLast('/'),
      sizeBytes = null,
    )
  }

  private data class SourceMetadata(
    val displayName: String?,
    val sizeBytes: Long?,
  )

  private fun sanitizeFileName(rawName: String, slot: ModelSlot): String {
    val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
    val safe = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
    return safe.ifBlank { defaultFileNameFor(slot) }
  }

  private fun expectedExtensionFor(slot: ModelSlot): String = when (slot) {
    ModelSlot.MIRAGE_WEIGHTS -> ".cact"
    ModelSlot.LITERT_LM_MODEL -> ".litertlm"
  }

  private fun defaultFileNameFor(slot: ModelSlot): String = when (slot) {
    ModelSlot.MIRAGE_WEIGHTS -> "mirage.cact"
    ModelSlot.LITERT_LM_MODEL -> "model.litertlm"
  }

  private fun slotLabel(slot: ModelSlot): String = when (slot) {
    ModelSlot.MIRAGE_WEIGHTS -> "Mirage"
    ModelSlot.LITERT_LM_MODEL -> "LiteRT-LM"
  }

  private companion object {
    const val MODELS_DIRECTORY = "models"
    const val COPY_BUFFER_BYTES = 256 * 1024
  }
}
