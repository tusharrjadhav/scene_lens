package com.scenelens.app.feature.models

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.scenelens.app.core.ui.R
import com.scenelens.app.core.ui.SceneLensUiTokens
import com.scenelens.app.core.ui.badgeResource
import com.scenelens.app.core.ui.nameResource
import com.scenelens.app.core.ui.statusLabelResource
import com.scenelens.app.domain.model.EngineReadiness
import com.scenelens.app.domain.model.ModelProvisioningState
import com.scenelens.app.domain.model.SceneAnalysisEngine
import com.scenelens.app.ui.theme.SceneLensTheme

@Composable
fun ActiveEngineCard(
  selectedEngine: SceneAnalysisEngine,
  provisioning: ModelProvisioningState,
  onOpenSwitcher: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val readiness = provisioning.readiness(selectedEngine)
  val isReady = readiness == EngineReadiness.READY
  val statusText = stringResource(readiness.statusLabelResource())

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(
      width = 1.dp,
      color = if (isReady) {
        MaterialTheme.colorScheme.outlineVariant
      } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
      },
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(SceneLensUiTokens.CardPadding),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
      ) {
        Icon(
          imageVector = selectedEngine.icon(),
          contentDescription = null,
          modifier = Modifier
            .padding(10.dp)
            .size(22.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = stringResource(R.string.active_model_label),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = stringResource(selectedEngine.nameResource()),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (isReady) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.error
            },
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "$statusText · ${stringResource(selectedEngine.badgeResource())}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      FilledTonalButton(
        onClick = onOpenSwitcher,
        modifier = Modifier
          .heightIn(min = SceneLensUiTokens.MinimumTouchTarget)
          .semantics {
            stateDescription = statusText
          },
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = stringResource(R.string.switch_model),
          modifier = Modifier.padding(start = 6.dp),
        )
      }
    }
  }
}

internal fun SceneAnalysisEngine.icon(): ImageVector = when (this) {
  SceneAnalysisEngine.ML_KIT -> Icons.Rounded.AutoAwesome
  SceneAnalysisEngine.MIRAGE_CACTUS -> Icons.Rounded.Memory
  SceneAnalysisEngine.MIRAGE_LITERT_LM -> Icons.Rounded.Psychology
  SceneAnalysisEngine.LITERT_LM -> Icons.Rounded.Visibility
}

@Preview(showBackground = true)
@Composable
private fun ActiveEngineCardPreview() {
  SceneLensTheme {
    ActiveEngineCard(
      selectedEngine = SceneAnalysisEngine.MIRAGE_LITERT_LM,
      provisioning = ModelProvisioningState(isMirageNativeAvailable = true),
      onOpenSwitcher = {},
      modifier = Modifier.padding(16.dp),
    )
  }
}
