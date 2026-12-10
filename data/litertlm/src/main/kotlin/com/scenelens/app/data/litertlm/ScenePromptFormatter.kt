package com.scenelens.app.data.litertlm

internal object ScenePromptFormatter {
  const val SYSTEM_INSTRUCTION =
    "You are SceneLens, an offline on-device visual assistant. " +
      "You do not see raw image pixels; you only receive structured JSON observations from the Mirage vision model. " +
      "Answer strictly from the provided JSON. Be concise, plain-spoken, and honest about uncertainty. " +
      "When asked how many of an object are present, use the pre-computed `object_counts` field as the authoritative count—" +
      "do not sum across `objects`, `regions`, and `relations`. " +
      "If any counted detections have moderate confidence (below 0.65), briefly mention that the count may be approximate. " +
      "If a detail is not present in the JSON, clearly say it is not visible in the scene record rather than guessing."

  fun buildSummaryPrompt(sceneJson: String): String =
    "Structured scene JSON from Mirage:\n" +
      "${sceneJson.trim()}\n\n" +
      "Write a concise 1 to 2 sentence plain-language description of this scene for a user listening via text-to-speech. " +
      "Mention the main objects, layout or spatial relations, and whether readable text is present. " +
      "Do not invent details absent from the JSON."

  fun buildInitialQuestionPrompt(sceneJson: String, question: String): String =
    "Structured scene JSON from Mirage:\n" +
      "${sceneJson.trim()}\n\n" +
      "Question: ${question.trim()}"

  fun buildFollowUpQuestionPrompt(question: String): String =
    "Follow-up question about the same scene JSON: ${question.trim()}"
}
