package com.scenelens.app.data.litertlm

import org.junit.Assert.assertFalse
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

  @Test
  fun visionPrompts_prioritizeDirectImageObservationOverMirageHints() {
    assertTrue(ScenePromptFormatter.VISION_SYSTEM_INSTRUCTION.contains("directly viewing the user's image"))
    assertTrue(ScenePromptFormatter.VISION_SYSTEM_INSTRUCTION.contains("trust the image"))

    val summaryPrompt = ScenePromptFormatter.buildVisionSummaryPrompt("{\"objects\":[]}")
    assertTrue(summaryPrompt.contains("Look directly at the attached image"))

    val questionPrompt = ScenePromptFormatter.buildVisionInitialQuestionPrompt(
      sceneJson = "{\"objects\":[]}",
      question = "How many apples are in this image?",
    )
    assertTrue(questionPrompt.contains("Question: How many apples are in this image?"))
    assertTrue(questionPrompt.contains("trust the image"))
  }

  @Test
  fun visionPrompts_omitMirageHintsWhenRunningLiteRtLmOnly() {
    val summaryPrompt = ScenePromptFormatter.buildVisionSummaryPrompt(sceneJson = null)
    val questionPrompt = ScenePromptFormatter.buildVisionInitialQuestionPrompt(
      sceneJson = null,
      question = "How many apples are visible?",
    )

    assertTrue(summaryPrompt.contains("Look directly at the attached image"))
    assertFalse(summaryPrompt.contains("Mirage"))
    assertTrue(questionPrompt.contains("Question: How many apples are visible?"))
    assertFalse(questionPrompt.contains("Mirage"))
  }
}
