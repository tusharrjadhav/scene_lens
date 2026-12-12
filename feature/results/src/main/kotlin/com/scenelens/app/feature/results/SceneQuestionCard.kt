package com.scenelens.app.feature.results

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scenelens.app.core.ui.R
import com.scenelens.app.core.ui.SceneLensUiTokens
import com.scenelens.app.domain.model.SceneQuestionAnswer

@Composable
internal fun SceneQuestionCard(
  isLiteRtLmReady: Boolean,
  isNativeVisionLlm: Boolean,
  questionAnswer: SceneQuestionAnswer?,
  canSpeak: Boolean,
  onAskQuestion: (String) -> Unit,
  onCancelQuestion: () -> Unit,
  onSpeak: (String) -> Unit,
  onOpenModelSwitcher: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var promptText by rememberSaveable { mutableStateOf("") }
  val suggestions = listOf(
    stringResource(R.string.ask_suggestion_main),
    stringResource(R.string.ask_suggestion_text),
    stringResource(R.string.ask_suggestion_layout),
  )

  ElevatedCard(modifier = modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.padding(SceneLensUiTokens.CardPadding),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = Icons.Rounded.Psychology,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column {
          Text(
            text = stringResource(R.string.ask_scene_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
          )
          Text(
            text = stringResource(
              if (isNativeVisionLlm) {
                R.string.ask_scene_subtitle_vision
              } else {
                R.string.ask_scene_subtitle
              },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (!isLiteRtLmReady) {
        Text(
          text = stringResource(R.string.ask_scene_setup_prompt),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(
          onClick = onOpenModelSwitcher,
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SceneLensUiTokens.MinimumTouchTarget),
        ) {
          Icon(Icons.Rounded.Tune, contentDescription = null)
          Text(
            text = stringResource(R.string.models_action),
            modifier = Modifier.padding(start = 8.dp),
          )
        }
      } else {
        LazyRow(
          contentPadding = PaddingValues(end = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(suggestions) { suggestion ->
            AssistChip(
              onClick = {
                promptText = suggestion
                onAskQuestion(suggestion)
              },
              enabled = questionAnswer?.isStreaming != true,
              label = { Text(suggestion) },
              modifier = Modifier.heightIn(min = SceneLensUiTokens.MinimumTouchTarget),
            )
          }
        }

        OutlinedTextField(
          value = promptText,
          onValueChange = { promptText = it },
          placeholder = {
            Text(
              stringResource(
                if (isNativeVisionLlm) {
                  R.string.ask_scene_placeholder_vision
                } else {
                  R.string.ask_scene_placeholder
                },
              ),
            )
          },
          singleLine = false,
          maxLines = 3,
          enabled = questionAnswer?.isStreaming != true,
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          if (questionAnswer?.isStreaming == true) {
            OutlinedButton(
              onClick = onCancelQuestion,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SceneLensUiTokens.MinimumTouchTarget),
            ) {
              Icon(Icons.Rounded.Stop, contentDescription = null)
              Text(
                text = stringResource(R.string.ask_scene_stop),
                modifier = Modifier.padding(start = 8.dp),
              )
            }
          } else {
            Button(
              onClick = {
                val trimmed = promptText.trim()
                if (trimmed.isNotEmpty()) {
                  onAskQuestion(trimmed)
                }
              },
              enabled = promptText.isNotBlank(),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SceneLensUiTokens.MinimumTouchTarget),
            ) {
              Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
              Text(
                text = stringResource(R.string.ask_scene_send),
                modifier = Modifier.padding(start = 8.dp),
              )
            }
          }
        }

        questionAnswer?.let { qa ->
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = qa.question,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
              )
              if (qa.isStreaming) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (qa.answer.isBlank()) {
                  Text(
                    text = stringResource(R.string.ask_scene_thinking),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              if (qa.answer.isNotBlank()) {
                Text(
                  text = qa.answer,
                  style = MaterialTheme.typography.bodyLarge,
                )
                if (!qa.isStreaming && canSpeak) {
                  TextButton(onClick = { onSpeak(qa.answer) }) {
                    Icon(
                      imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                      contentDescription = null,
                      modifier = Modifier.size(18.dp),
                    )
                    Text(
                      text = stringResource(R.string.ask_scene_read_answer),
                      modifier = Modifier.padding(start = 8.dp),
                    )
                  }
                }
              }
              qa.errorMessage?.let { error ->
                Card(
                  colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                  ),
                ) {
                  Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = error,
                      style = MaterialTheme.typography.bodySmall,
                    )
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
                        modifier = Modifier.padding(start = 6.dp),
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
