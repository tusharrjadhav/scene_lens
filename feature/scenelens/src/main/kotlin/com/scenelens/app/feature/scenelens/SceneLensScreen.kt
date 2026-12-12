package com.scenelens.app.feature.scenelens

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scenelens.app.core.clipboard.rememberTextClipboard
import com.scenelens.app.core.speech.rememberSceneSpeaker
import com.scenelens.app.core.ui.R
import com.scenelens.app.core.ui.SceneLensUiTokens
import com.scenelens.app.domain.model.AcceleratorBackend
import com.scenelens.app.domain.model.ModelSlot
import com.scenelens.app.domain.model.SceneAnalysisEngine
import com.scenelens.app.feature.home.HomeScreen
import com.scenelens.app.feature.models.ActiveEngineCard
import com.scenelens.app.feature.models.ModelSwitcherSheet
import com.scenelens.app.feature.results.AnalysisResultScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SceneLensScreen(
  uiState: SceneLensUiState,
  onTakePhoto: () -> Unit = {},
  onChoosePhoto: () -> Unit = {},
  onReset: () -> Unit = {},
  onSelectItem: (String) -> Unit = {},
  onClearError: () -> Unit = {},
  onOpenModelSwitcher: () -> Unit = {},
  onDismissModelSwitcher: () -> Unit = {},
  onSelectEngine: (SceneAnalysisEngine) -> Unit = {},
  onSelectBackend: (AcceleratorBackend) -> Unit = {},
  onImportModel: (ModelSlot) -> Unit = {},
  onRemoveModel: (ModelSlot) -> Unit = {},
  onAskQuestion: (String) -> Unit = {},
  onCancelQuestion: () -> Unit = {},
) {
  val snackbarHostState = remember { SnackbarHostState() }
  val speaker = rememberSceneSpeaker()
  val clipboard = rememberTextClipboard()

  LaunchedEffect(uiState.errorMessage) {
    uiState.errorMessage?.let { message ->
      snackbarHostState.showSnackbar(
        message = message,
        withDismissAction = true,
        duration = SnackbarDuration.Long,
      )
      onClearError()
    }
  }

  Scaffold(
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = stringResource(R.string.app_name),
            fontWeight = FontWeight.Bold,
          )
        },
        actions = {
          TextButton(
            onClick = onOpenModelSwitcher,
            modifier = Modifier.heightIn(min = SceneLensUiTokens.MinimumTouchTarget),
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = stringResource(R.string.models_action),
              modifier = Modifier.padding(start = 4.dp),
            )
          }
          if (uiState.analysis != null) {
            IconButton(onClick = onReset) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.new_image),
              )
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.surface,
        ),
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { padding ->
    val contentModifier = Modifier
      .padding(padding)
      .navigationBarsPadding()
    when {
      uiState.isAnalyzing -> AnalysisProgress(
        selectedEngine = uiState.selectedEngine,
        modifier = contentModifier,
      )
      uiState.analysis != null -> AnalysisResultScreen(
        analysis = uiState.analysis,
        selectedItemId = uiState.selectedItemId,
        canSpeak = speaker.isReady,
        onSpeak = speaker.speak,
        onStop = speaker.stop,
        onCopy = clipboard::copy,
        onSelectItem = onSelectItem,
        onNewImage = onChoosePhoto,
        modifier = contentModifier,
        isLiteRtLmReady = uiState.provisioning.liteRtLmModel != null,
        isNativeVisionLlm = uiState.provisioning.liteRtLmModel?.supportsNativeVision == true,
        questionAnswer = uiState.questionAnswer,
        onAskQuestion = onAskQuestion,
        onCancelQuestion = onCancelQuestion,
        onOpenModelSwitcher = onOpenModelSwitcher,
      )
      else -> HomeScreen(
        onTakePhoto = onTakePhoto,
        onChoosePhoto = onChoosePhoto,
        modifier = contentModifier,
        engineSelector = {
          ActiveEngineCard(
            selectedEngine = uiState.selectedEngine,
            provisioning = uiState.provisioning,
            onOpenSwitcher = onOpenModelSwitcher,
          )
        },
      )
    }
  }

  if (uiState.isModelSheetOpen) {
    ModelSwitcherSheet(
      selectedEngine = uiState.selectedEngine,
      selectedBackend = uiState.selectedBackend,
      provisioning = uiState.provisioning,
      importingSlot = uiState.importingSlot,
      onSelectEngine = onSelectEngine,
      onSelectBackend = onSelectBackend,
      onImportModel = onImportModel,
      onRemoveModel = onRemoveModel,
      onDismiss = onDismissModelSwitcher,
    )
  }
}

