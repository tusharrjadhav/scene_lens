package com.scenelens.app.feature.models

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.scenelens.app.core.ui.R
import com.scenelens.app.core.ui.SceneLensUiTokens
import com.scenelens.app.core.ui.badgeResource
import com.scenelens.app.core.ui.labelResource
import com.scenelens.app.core.ui.nameResource
import com.scenelens.app.core.ui.statusLabelResource
import com.scenelens.app.core.ui.summaryResource
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.AcceleratorOptionState
import com.scenelens.app.domain.model.AcceleratorUnavailableReason
import com.scenelens.app.domain.model.EngineReadiness
import com.scenelens.app.domain.model.LocalModelAsset
import com.scenelens.app.domain.model.ModelProvisioningState
import com.scenelens.app.domain.model.ModelSlot
import com.scenelens.app.domain.model.SceneAnalysisEngine
import com.scenelens.app.ui.theme.SceneLensTheme
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelSwitcherSheet(
  selectedEngine: SceneAnalysisEngine,
  selectedBackend: AcceleratorBackend,
  provisioning: ModelProvisioningState,
  importingSlot: ModelSlot?,
  onSelectEngine: (SceneAnalysisEngine) -> Unit,
  onSelectBackend: (AcceleratorBackend) -> Unit,
  onImportModel: (ModelSlot) -> Unit,
  onRemoveModel: (ModelSlot) -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    ModelSwitcherContent(
      selectedEngine = selectedEngine,
      selectedBackend = selectedBackend,
      provisioning = provisioning,
      importingSlot = importingSlot,
      onSelectEngine = onSelectEngine,
      onSelectBackend = onSelectBackend,
      onImportModel = onImportModel,
      onRemoveModel = onRemoveModel,
      modifier = Modifier.navigationBarsPadding(),
    )
  }
}

@Composable
internal fun ModelSwitcherContent(
  selectedEngine: SceneAnalysisEngine,
  selectedBackend: AcceleratorBackend,
  provisioning: ModelProvisioningState,
  importingSlot: ModelSlot?,
  onSelectEngine: (SceneAnalysisEngine) -> Unit,
  onSelectBackend: (AcceleratorBackend) -> Unit,
  onImportModel: (ModelSlot) -> Unit,
  onRemoveModel: (ModelSlot) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = SceneLensUiTokens.ScreenPadding)
      .padding(bottom = 28.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        text = stringResource(R.string.model_sheet_title),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.semantics { heading() },
      )
      Text(
        text = stringResource(R.string.model_sheet_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      SceneAnalysisEngine.entries.forEach { engine ->
        EngineOptionCard(
          engine = engine,
          selected = engine == selectedEngine,
          provisioning = provisioning,
          onSelect = { onSelectEngine(engine) },
        )
      }
    }

    if (selectedEngine.usesLiteRtLm) {
      BackendSelectorSection(
        selectedBackend = provisioning.resolveBackend(selectedBackend),
        options = provisioning.acceleratorOptions(),
        hasImportedModel = provisioning.liteRtLmModel != null,
        onSelectBackend = onSelectBackend,
      )
    }

    HorizontalDivider()

    LocalModelFilesSection(
      provisioning = provisioning,
      importingSlot = importingSlot,
      onImportModel = onImportModel,
      onRemoveModel = onRemoveModel,
    )

    MemoryAndAccuracyNote()
  }
}

@Composable
private fun EngineOptionCard(
  engine: SceneAnalysisEngine,
  selected: Boolean,
  provisioning: ModelProvisioningState,
  onSelect: () -> Unit,
) {
  val readiness = provisioning.readiness(engine)
  val isReady = readiness == EngineReadiness.READY
  val statusLabel = stringResource(readiness.statusLabelResource())

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = if (selected) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
    } else {
      MaterialTheme.colorScheme.surfaceContainerLow
    },
    border = BorderStroke(
      width = if (selected) 2.dp else 1.dp,
      color = if (selected) {
        MaterialTheme.colorScheme.primary
      } else {
        MaterialTheme.colorScheme.outlineVariant
      },
    ),
    modifier = Modifier
      .fillMaxWidth()
      .selectable(
        selected = selected,
        onClick = onSelect,
        role = Role.RadioButton,
      )
      .semantics {
        stateDescription = statusLabel
      },
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(SceneLensUiTokens.CardPadding),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      RadioButton(
        selected = selected,
        onClick = null,
        modifier = Modifier.padding(top = 2.dp),
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = engine.icon(),
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
            Text(
              text = stringResource(engine.nameResource()),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
          StatusPill(
            text = statusLabel,
            isReady = isReady,
          )
        }
        Text(
          text = stringResource(engine.summaryResource()),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = stringResource(engine.badgeResource()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun StatusPill(
  text: String,
  isReady: Boolean,
) {
  Surface(
    shape = CircleShape,
    color = if (isReady) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.errorContainer
    },
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = if (isReady) {
        MaterialTheme.colorScheme.onPrimaryContainer
      } else {
        MaterialTheme.colorScheme.onErrorContainer
      },
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
private fun BackendSelectorSection(
  selectedBackend: AcceleratorBackend,
  options: List<AcceleratorOptionState>,
  hasImportedModel: Boolean,
  onSelectBackend: (AcceleratorBackend) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = stringResource(R.string.accelerator_section_title),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.semantics { heading() },
    )
    Text(
      text = stringResource(
        if (hasImportedModel) {
          R.string.accelerator_section_subtitle
        } else {
          R.string.accelerator_no_model_hint
        },
      ),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      options.forEach { option ->
        val isSelected = option.backend == selectedBackend && option.isAvailable
        val availabilityLabel = acceleratorStatusDescription(option)
        FilterChip(
          selected = isSelected,
          onClick = { onSelectBackend(option.backend) },
          enabled = option.isAvailable,
          leadingIcon = if (isSelected) {
            {
              Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            }
          } else {
            null
          },
          label = { Text(stringResource(option.backend.labelResource())) },
          modifier = Modifier
            .weight(1f)
            .heightIn(min = SceneLensUiTokens.MinimumTouchTarget)
            .semantics {
              stateDescription = availabilityLabel
            },
        )
      }
    }

    val unavailableOptions = options.filterNot { it.isAvailable }
    if (unavailableOptions.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        unavailableOptions.forEach { option ->
          Text(
            text = acceleratorStatusDescription(option),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun acceleratorStatusDescription(option: AcceleratorOptionState): String {
  val backendName = stringResource(option.backend.labelResource())
  return when (option.unavailableReason) {
    null -> stringResource(R.string.backend_state_available)
    AcceleratorUnavailableReason.DEVICE_UNSUPPORTED -> {
      val detail = option.detail?.takeIf { it.isNotBlank() }
      if (detail != null) {
        stringResource(R.string.backend_unavailable_device, backendName, detail)
      } else {
        stringResource(R.string.backend_unavailable_device_generic, backendName)
      }
    }
    AcceleratorUnavailableReason.MODEL_UNSUPPORTED -> stringResource(
      R.string.backend_unavailable_model,
      backendName,
      option.detail ?: "this model",
    )
    AcceleratorUnavailableReason.SOC_MISMATCH -> stringResource(
      R.string.backend_unavailable_soc,
      backendName,
      option.detail ?: "matching",
    )
  }
}

@Composable
private fun LocalModelFilesSection(
  provisioning: ModelProvisioningState,
  importingSlot: ModelSlot?,
  onImportModel: (ModelSlot) -> Unit,
  onRemoveModel: (ModelSlot) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(
      text = stringResource(R.string.local_model_files_title),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.semantics { heading() },
    )
    Text(
      text = stringResource(R.string.local_model_files_subtitle),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    AbiStatusBanner(provisioning)

    ModelSlotCard(
      title = stringResource(R.string.mirage_weights_title),
      hint = stringResource(R.string.mirage_weights_hint),
      asset = provisioning.mirageWeights,
      isImporting = importingSlot == ModelSlot.MIRAGE_WEIGHTS,
      anyImportRunning = importingSlot != null,
      onImport = { onImportModel(ModelSlot.MIRAGE_WEIGHTS) },
      onRemove = { onRemoveModel(ModelSlot.MIRAGE_WEIGHTS) },
    )

    ModelSlotCard(
      title = stringResource(R.string.litertlm_weights_title),
      hint = stringResource(R.string.litertlm_weights_hint),
      asset = provisioning.liteRtLmModel,
      isImporting = importingSlot == ModelSlot.LITERT_LM_MODEL,
      anyImportRunning = importingSlot != null,
      onImport = { onImportModel(ModelSlot.LITERT_LM_MODEL) },
      onRemove = { onRemoveModel(ModelSlot.LITERT_LM_MODEL) },
    )

    Text(
      text = stringResource(R.string.adb_hint),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun AbiStatusBanner(provisioning: ModelProvisioningState) {
  val isAvailable = provisioning.isMirageNativeAvailable
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (isAvailable) {
      MaterialTheme.colorScheme.primaryContainer
    } else {
      MaterialTheme.colorScheme.errorContainer
    },
    contentColor = if (isAvailable) {
      MaterialTheme.colorScheme.onPrimaryContainer
    } else {
      MaterialTheme.colorScheme.onErrorContainer
    },
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = if (isAvailable) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = if (isAvailable) {
          stringResource(R.string.cactus_abi_ready)
        } else {
          stringResource(R.string.cactus_abi_missing, provisioning.supportedAbiHint)
        },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
      )
    }
  }
}

@Composable
private fun ModelSlotCard(
  title: String,
  hint: String,
  asset: LocalModelAsset?,
  isImporting: Boolean,
  anyImportRunning: Boolean,
  onImport: () -> Unit,
  onRemove: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(SceneLensUiTokens.CardPadding),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Rounded.Memory,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = if (asset != null) {
              "${asset.fileName} · ${formatFileSize(asset.sizeBytes)}"
            } else {
              "${stringResource(R.string.model_not_imported)} · $hint"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (asset != null && asset.slot == ModelSlot.LITERT_LM_MODEL) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(top = 6.dp),
            ) {
              Surface(
                shape = CircleShape,
                color = if (asset.supportsNativeVision) {
                  MaterialTheme.colorScheme.primaryContainer
                } else {
                  MaterialTheme.colorScheme.secondaryContainer
                },
              ) {
                Text(
                  text = stringResource(
                    if (asset.supportsNativeVision) {
                      R.string.litertlm_capability_vision
                    } else {
                      R.string.litertlm_capability_text_only
                    },
                  ),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = if (asset.supportsNativeVision) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                  } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                  },
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
              }
              if (asset.supportedBackends.isNotEmpty()) {
                val labels = AcceleratorBackend.entries
                  .filter { it in asset.supportedBackends }
                  .map { stringResource(it.labelResource()) }
                  .joinToString(" · ")
                Text(
                  text = stringResource(R.string.litertlm_supported_backends, labels),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
        if (asset != null && !anyImportRunning) {
          IconButton(onClick = onRemove) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = stringResource(R.string.remove_model),
            )
          }
        }
      }

      if (isImporting) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Text(
          text = stringResource(R.string.importing_model),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      OutlinedButton(
        onClick = onImport,
        enabled = !anyImportRunning,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = SceneLensUiTokens.MinimumTouchTarget),
      ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null)
        Text(
          text = stringResource(if (asset != null) R.string.replace_model else R.string.import_model),
          modifier = Modifier.padding(start = 8.dp),
        )
      }
    }
  }
}

@Composable
private fun MemoryAndAccuracyNote() {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Icon(
        imageVector = Icons.Rounded.Info,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = stringResource(R.string.memory_boundary_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun formatFileSize(bytes: Long): String {
  val mb = bytes / (1024.0 * 1024.0)
  return if (mb >= 1024.0) {
    String.format(Locale.US, "%.2f GB", mb / 1024.0)
  } else {
    String.format(Locale.US, "%.1f MB", mb)
  }
}

@Preview(showBackground = true)
@Composable
private fun ModelSwitcherContentPreview() {
  SceneLensTheme {
    ModelSwitcherContent(
      selectedEngine = SceneAnalysisEngine.MIRAGE_LITERT_LM,
      selectedBackend = AcceleratorBackend.GPU,
      provisioning = ModelProvisioningState(
        isMirageNativeAvailable = true,
        mirageWeights = LocalModelAsset(
          slot = ModelSlot.MIRAGE_WEIGHTS,
          fileName = "mirage.cact",
          absolutePath = "/files/models/mirage/mirage.cact",
          sizeBytes = 21_611_043L,
        ),
      ),
      importingSlot = null,
      onSelectEngine = {},
      onSelectBackend = {},
      onImportModel = {},
      onRemoveModel = {},
    )
  }
}
