package com.scenelens.app.data.mirage

import com.scenelens.app.domain.model.ConfidenceBand
import com.scenelens.app.domain.model.DetectionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MirageJsonParserTest {
  private val parser = MirageJsonParser()

  @Test
  fun parseStructured_mapsObjectsRegionsTextRelationsAndStripsReasoning() {
    val rawJson = """
      {
        "reasoning": "Internal scratchpad that should be omitted before LLM forwarding",
        "scene": {
          "setting": "kitchen counter",
          "lighting": "warm daylight"
        },
        "objects": [
          {
            "id": 1,
            "name": "ceramic mug",
            "score": 0.91,
            "bbox": [100, 200, 400, 600],
            "position": "left of laptop",
            "description": { "color": "blue", "state": "full" }
          },
          {
            "id": 2,
            "name": "laptop",
            "score": 0.52,
            "bbox": [450, 150, 950, 700]
          }
        ],
        "regions": [
          {
            "id": 10,
            "name": "wooden table",
            "bbox": [0, 500, 1000, 1000]
          }
        ],
        "text": [
          {
            "string": "ESPRESSO",
            "bbox": [150, 300, 350, 380]
          }
        ],
        "relations": [
          { "subject": 1, "predicate": "next_to", "object": 2 }
        ],
        "events": ["coffee break"]
      }
    """.trimIndent()

    val result = parser.parseStructured(rawJson)

    assertTrue(result.summary.contains("ceramic mug"))
    assertTrue(result.summary.contains("laptop"))
    assertTrue(result.summary.contains("Readable text is also present."))
    assertEquals("ESPRESSO", result.recognizedText)
    assertEquals(4, result.items.size)

    val mug = result.items[0]
    assertEquals(DetectionSource.OBJECT, mug.source)
    assertEquals(ConfidenceBand.HIGH, mug.confidenceBand)
    assertEquals(0.1f, mug.bounds.left, 0.001f)
    assertEquals(0.2f, mug.bounds.top, 0.001f)
    assertEquals(0.4f, mug.bounds.right, 0.001f)
    assertEquals(0.6f, mug.bounds.bottom, 0.001f)

    val laptop = result.items[1]
    assertEquals(ConfidenceBand.MEDIUM, laptop.confidenceBand)

    assertTrue(result.details.any { it.contains("ceramic mug next to laptop") })
    assertTrue(result.details.any { it.contains("coffee break") })
    assertFalse(result.promptSafeJson.contains("reasoning"))
    assertTrue(result.promptSafeJson.contains("ceramic mug"))
  }

  @Test
  fun parseStructured_ranksHigherConfidenceObjectsFirstWithDuplicateEntityIds() {
    val rawJson = """
      {
        "scene": { "surface": "white bowl", "lighting": "bright" },
        "objects": [
          { "id": 1, "name": "parsley", "bbox": [150, 161, 291, 259], "score": 0.323 },
          { "id": 1, "name": "parsley", "bbox": [262, 356, 447, 465], "score": 0.307 },
          { "id": 2, "name": "noodles", "bbox": [30, 110, 860, 890], "score": 0.95 },
          { "id": 3, "name": "spoon", "bbox": [610, 480, 770, 990], "score": 0.52 }
        ]
      }
    """.trimIndent()

    val result = parser.parseStructured(rawJson)

    assertEquals(listOf("noodles", "spoon", "parsley", "parsley"), result.items.map { it.label })
    assertEquals(4, result.items.map { it.id }.distinct().size)
    assertTrue(result.summary.startsWith("Mirage sees noodles, spoon, and parsley"))
  }

  @Test
  fun parseStructured_handlesEmptySceneWithoutObjectsOrText() {
    val result = parser.parseStructured("{}")

    assertNotNull(result.summary)
    assertNull(result.recognizedText)
    assertTrue(result.items.isEmpty())
    assertTrue(result.details.isNotEmpty())
  }
}
