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

  const val VISION_SYSTEM_INSTRUCTION =
    "You are SceneLens, an offline on-device visual assistant directly viewing the user's image. " +
      "Rely primarily on what you directly see in the image—especially for counting objects, identifying colors, " +
      "reading visible text, and recognizing food or fine details. " +
      "Optional hints from a lightweight bounding-box detector (Mirage) may also be provided; " +
      "if those hints disagree with the image, trust the image. " +
      "Be concise, plain-spoken, and honest whenever something is partially obscured or uncertain."

  fun buildSummaryPrompt(sceneJson: String): String =
    "Structured scene JSON from Mirage:\n" +
      "${sceneJson.trim()}\n\n" +
      "Write a concise 1 to 2 sentence plain-language description of this scene for a user listening via text-to-speech. " +
      "Mention the main objects, layout or spatial relations, and whether readable text is present. " +
      "Do not invent details absent from the JSON."

  fun buildVisionSummaryPrompt(sceneJson: String?): String {
    val trimmedJson = sceneJson?.trim().orEmpty()
    val base =
      "Look directly at the attached image and write a concise 1 to 2 sentence plain-language description for a user listening via text-to-speech. " +
        "Mention the main subjects, accurate counts when clear, colors or key details, layout, and any readable text."
    return if (trimmedJson.isEmpty()) {
      base
    } else {
      "$base Trust what you see in the image over the optional detector hints below.\n\n" +
        "Optional Mirage detector hints:\n$trimmedJson"
    }
  }

  fun buildInitialQuestionPrompt(sceneJson: String, question: String): String =
    "Structured scene JSON from Mirage:\n" +
      "${sceneJson.trim()}\n\n" +
      "Question: ${question.trim()}"

  fun buildVisionInitialQuestionPrompt(sceneJson: String?, question: String): String {
    val trimmedJson = sceneJson?.trim().orEmpty()
    return if (trimmedJson.isEmpty()) {
      "Look directly at the attached image to answer the user's question accurately.\n\n" +
        "Question: ${question.trim()}"
    } else {
      "Look directly at the attached image to answer the user's question accurately. " +
        "If the optional Mirage detector hints disagree with the image, trust the image.\n\n" +
        "Optional Mirage detector hints:\n$trimmedJson\n\n" +
        "Question: ${question.trim()}"
    }
  }

  fun buildFollowUpQuestionPrompt(question: String): String =
    "Follow-up question about the same scene JSON: ${question.trim()}"

  fun buildVisionFollowUpQuestionPrompt(question: String): String =
    "Follow-up question about the same image: ${question.trim()}"
}
