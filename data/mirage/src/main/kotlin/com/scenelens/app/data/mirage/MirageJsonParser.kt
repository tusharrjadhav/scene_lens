package com.scenelens.app.data.mirage

import android.graphics.Bitmap
import com.scenelens.app.domain.model.ConfidenceBand
import com.scenelens.app.domain.model.DetectedItem
import com.scenelens.app.domain.model.DetectionSource
import com.scenelens.app.domain.model.NormalizedRect
import com.scenelens.app.domain.model.SceneAnalysis
import com.scenelens.app.domain.model.SceneAnalysisEngine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class MirageJsonParser {
  fun parse(
    image: Bitmap,
    rawJson: String,
    engineUsed: SceneAnalysisEngine = SceneAnalysisEngine.MIRAGE_CACTUS,
  ): SceneAnalysis {
    val parsed = parseStructured(rawJson)
    return SceneAnalysis(
      image = image,
      summary = parsed.summary,
      details = parsed.details,
      recognizedText = parsed.recognizedText,
      items = parsed.items,
      engineUsed = engineUsed,
      rawSceneJson = parsed.promptSafeJson,
    )
  }

  internal fun parseStructured(rawJson: String): ParsedMirageScene {
    val root = JSONObject(rawJson)
    val sceneObj = root.optJSONObject("scene")
    val objectsArray = root.optJSONArray("objects") ?: JSONArray()
    val regionsArray = root.optJSONArray("regions") ?: JSONArray()
    val textArray = root.optJSONArray("text") ?: JSONArray()
    val relationsArray = root.optJSONArray("relations") ?: JSONArray()
    val eventsArray = root.optJSONArray("events") ?: JSONArray()

    val entityNamesById = mutableMapOf<Int, String>()
    val parsedObjects = mutableListOf<Pair<DetectedItem, String>>()

    for (i in 0 until objectsArray.length()) {
      val obj = objectsArray.optJSONObject(i) ?: continue
      val rawName = obj.optString("name").trim()
      if (rawName.isEmpty()) continue

      val entityId = obj.optInt("id", i + 1)
      entityNamesById.putIfAbsent(entityId, rawName)

      val score = if (obj.has("score") && !obj.isNull("score")) {
        obj.optDouble("score", Double.NaN).takeIf { !it.isNaN() }?.toFloat()?.coerceIn(0f, 1f)
      } else {
        null
      }
      val bbox = parseNormalizedBbox(obj.optJSONArray("bbox"))
      val attributes = extractAttributePhrase(obj.optJSONObject("description"))
      val position = obj.optString("position").trim().takeIf { it.isNotEmpty() }

      val displayLabel = if (attributes != null) "$rawName ($attributes)" else rawName
      val item = DetectedItem(
        id = "mirage-obj-$entityId-$i",
        label = displayLabel,
        confidence = score,
        confidenceBand = score?.toConfidenceBand(),
        source = DetectionSource.OBJECT,
        bounds = bbox,
      )

      val descriptor = buildString {
        append(rawName)
        if (attributes != null) append(" ($attributes)")
        if (position != null) append(" — $position")
        if (score != null) append(" (${(score * 100).roundToInt()}%)")
      }
      parsedObjects += item to descriptor
    }

    val rankedObjects = parsedObjects.sortedByDescending { it.first.confidence ?: -1f }
    val objectItems = rankedObjects.map { it.first }
    val objectDescriptions = rankedObjects.map { it.second }

    val regionItems = mutableListOf<DetectedItem>()
    for (i in 0 until regionsArray.length()) {
      val region = regionsArray.optJSONObject(i) ?: continue
      val rawName = region.optString("name").trim()
      if (rawName.isEmpty()) continue

      val entityId = region.optInt("id", 1000 + i)
      entityNamesById.putIfAbsent(entityId, rawName)

      val attributes = extractAttributePhrase(region.optJSONObject("description"))
      val displayLabel = if (attributes != null) "$rawName ($attributes)" else rawName
      val bbox = parseNormalizedBbox(region.optJSONArray("bbox"))
      regionItems += DetectedItem(
        id = "mirage-region-$entityId-$i",
        label = displayLabel,
        confidence = null,
        confidenceBand = ConfidenceBand.MEDIUM,
        source = DetectionSource.IMAGE_LABEL,
        bounds = bbox,
      )
    }

    val textLines = mutableListOf<String>()
    val textItems = mutableListOf<DetectedItem>()
    for (i in 0 until textArray.length()) {
      val entry = textArray.optJSONObject(i) ?: continue
      val value = entry.optString("string").ifBlank { entry.optString("text") }.trim()
      if (value.isEmpty()) continue
      textLines += value
      val bbox = parseNormalizedBbox(entry.optJSONArray("bbox"))
      textItems += DetectedItem(
        id = "mirage-text-$i",
        label = value,
        confidence = null,
        confidenceBand = null,
        source = DetectionSource.TEXT,
        bounds = bbox,
      )
    }

    val relationPhrases = mutableListOf<String>()
    for (i in 0 until relationsArray.length()) {
      val rel = relationsArray.optJSONObject(i) ?: continue
      val subjectId = rel.optInt("subject", -1)
      val objectId = rel.optInt("object", -1)
      val predicate = rel.optString("predicate").trim().replace('_', ' ')
      val subjectName = entityNamesById[subjectId] ?: continue
      val objectName = entityNamesById[objectId] ?: continue
      if (predicate.isNotEmpty()) {
        relationPhrases += "$subjectName $predicate $objectName"
      }
    }

    val eventPhrases = mutableListOf<String>()
    for (i in 0 until eventsArray.length()) {
      val item = eventsArray.opt(i)
      when (item) {
        is String -> if (item.isNotBlank()) eventPhrases += item.trim()
        is JSONObject -> {
          val text = item.optString("description")
            .ifBlank { item.optString("name") }
            .ifBlank { item.optString("action") }
            .trim()
          if (text.isNotEmpty()) eventPhrases += text
        }
      }
    }

    val recognizedText = textLines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    val scenePhrase = formatSceneContext(sceneObj)
    val summary = buildSummary(
      scenePhrase = scenePhrase,
      objectNames = objectItems.map { it.label.substringBefore(" (") }.distinct(),
      hasText = recognizedText != null,
    )
    val details = buildList {
      scenePhrase?.let { add("Scene: $it.") }
      if (objectDescriptions.isNotEmpty()) {
        add("Objects: ${objectDescriptions.take(8).joinToString("; ")}.")
      } else {
        add("Mirage did not detect clear objects. Try brighter lighting or a closer frame.")
      }
      if (relationPhrases.isNotEmpty()) {
        add("Spatial relations: ${relationPhrases.distinct().take(6).joinToString("; ")}.")
      }
      if (eventPhrases.isNotEmpty()) {
        add("Activity: ${eventPhrases.distinct().take(4).joinToString("; ")}.")
      }
      if (textLines.isNotEmpty()) {
        add("Text reader found ${textLines.size} region(s).")
      }
    }

    // Strip the optional reasoning trace before forwarding to a text LLM (per Cactus VQA findings).
    val promptSafeRoot = JSONObject(root.toString()).apply {
      remove("reasoning")
    }

    return ParsedMirageScene(
      summary = summary,
      details = details,
      recognizedText = recognizedText,
      items = objectItems + regionItems + textItems,
      promptSafeJson = promptSafeRoot.toString(2),
    )
  }

  private fun parseNormalizedBbox(array: JSONArray?): NormalizedRect {
    if (array == null || array.length() < 4) {
      return NormalizedRect(0.08f, 0.08f, 0.92f, 0.92f)
    }
    // Mirage uses a 0..1000 coordinate scale relative to the original image axes.
    val x1 = (array.optDouble(0, 0.0).toFloat() / MIRAGE_COORD_SCALE).coerceIn(0f, 1f)
    val y1 = (array.optDouble(1, 0.0).toFloat() / MIRAGE_COORD_SCALE).coerceIn(0f, 1f)
    val x2 = (array.optDouble(2, MIRAGE_COORD_SCALE.toDouble()).toFloat() / MIRAGE_COORD_SCALE)
      .coerceIn(0f, 1f)
    val y2 = (array.optDouble(3, MIRAGE_COORD_SCALE.toDouble()).toFloat() / MIRAGE_COORD_SCALE)
      .coerceIn(0f, 1f)
    return NormalizedRect(
      left = minOf(x1, x2),
      top = minOf(y1, y2),
      right = maxOf(x1, x2),
      bottom = maxOf(y1, y2),
    )
  }

  private fun extractAttributePhrase(description: JSONObject?): String? {
    if (description == null) return null
    val parts = mutableListOf<String>()
    val keys = description.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      val value = description.optString(key).trim()
      if (value.isNotEmpty() && key != "text") {
        parts += value
      }
    }
    return parts.take(3).takeIf { it.isNotEmpty() }?.joinToString(", ")
  }

  private fun formatSceneContext(scene: JSONObject?): String? {
    if (scene == null) return null
    val parts = mutableListOf<String>()
    val preferredOrder = listOf("setting", "surface", "lighting", "background", "atmosphere")
    preferredOrder.forEach { key ->
      val value = scene.optString(key).trim()
      if (value.isNotEmpty()) {
        parts += "${key.replace('_', ' ')}: $value"
      }
    }
    val keys = scene.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      if (key !in preferredOrder) {
        val value = scene.optString(key).trim()
        if (value.isNotEmpty()) {
          parts += "${key.replace('_', ' ')}: $value"
        }
      }
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
  }

  private fun buildSummary(
    scenePhrase: String?,
    objectNames: List<String>,
    hasText: Boolean,
  ): String {
    val leadObjects = objectNames.take(3)
    val objectsPart = when (leadObjects.size) {
      0 -> scenePhrase?.let { "Mirage describes this scene ($it)" }
        ?: "Mirage could not identify a clear visual subject"
      1 -> "Mirage sees ${leadObjects.single()}"
      2 -> "Mirage sees ${leadObjects[0]} and ${leadObjects[1]}"
      else -> "Mirage sees ${leadObjects.dropLast(1).joinToString(", ")}, and ${leadObjects.last()}"
    }
    return buildString {
      append(objectsPart)
      if (leadObjects.isNotEmpty() && scenePhrase != null) {
        append(" (")
        append(scenePhrase)
        append(')')
      }
      append('.')
      if (hasText) {
        append(" Readable text is also present.")
      }
    }
  }

  private fun Float.toConfidenceBand(): ConfidenceBand = when {
    this >= 0.65f -> ConfidenceBand.HIGH
    this >= 0.40f -> ConfidenceBand.MEDIUM
    else -> ConfidenceBand.LOW
  }

  private companion object {
    const val MIRAGE_COORD_SCALE = 1000f
  }
}

internal data class ParsedMirageScene(
  val summary: String,
  val details: List<String>,
  val recognizedText: String?,
  val items: List<DetectedItem>,
  val promptSafeJson: String,
)
