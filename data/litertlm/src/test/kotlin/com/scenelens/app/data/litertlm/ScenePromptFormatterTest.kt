package com.scenelens.app.data.litertlm

import org.junit.Assert.assertTrue
import org.junit.Test

class ScenePromptFormatterTest {
  @Test
  fun systemInstruction_clarifiesJsonOnlyGroundingAndObjectCounts() {
    assertTrue(ScenePromptFormatter.SYSTEM_INSTRUCTION.contains("do not see raw image pixels"))
    assertTrue(ScenePromptFormatter.SYSTEM_INSTRUCTION.contains("strictly from the provided JSON"))
    assertTrue(ScenePromptFormatter.SYSTEM_INSTRUCTION.contains("object_counts"))
  }

  @Test
  fun buildInitialQuestionPrompt_embedsTrimmedJsonAndQuestion() {
    val prompt = ScenePromptFormatter.buildInitialQuestionPrompt(
      sceneJson = "  {\"objects\":[{\"name\":\"cup\"}]}  ",
      question = "  What is on the table?  ",
    )

    assertTrue(prompt.contains("{\"objects\":[{\"name\":\"cup\"}]}"))
    assertTrue(prompt.contains("Question: What is on the table?"))
  }

  @Test
  fun buildSummaryPrompt_requestsTtsFriendlyPlainLanguageSummary() {
    val prompt = ScenePromptFormatter.buildSummaryPrompt("{\"scene\":{\"setting\":\"desk\"}}")

    assertTrue(prompt.contains("text-to-speech"))
    assertTrue(prompt.contains("{\"scene\":{\"setting\":\"desk\"}}"))
  }
}
