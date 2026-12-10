package com.scenelens.app.data.mirage

import com.scenelens.app.domain.model.ConfidenceBand
import com.scenelens.app.domain.model.DetectionSource
import org.json.JSONObject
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
  fun parseStructured_deduplicatesOverlappingBoxesAndGhostRegionsIntoExactObjectCounts() {
    val rawJson = """
      {
        "scene": { "background": "white", "surface": "white", "lighting": "soft" },
        "objects": [
          { "id": 1, "name": "stem", "bbox": [595, 292, 622, 377], "score": 0.377 },
          { "id": 1, "name": "stem", "bbox": [168, 385, 196, 470], "score": 0.434 },
          { "id": 2, "name": "apple", "bbox": [389, 314, 788, 581], "score": 0.704 },
          { "id": 2, "name": "apple", "bbox": [5, 409, 349, 733], "score": 0.525 },
          { "id": 2, "name": "apple", "bbox": [572, 475, 821, 824], "score": 0.45 },
          { "id": 2, "name": "apple", "bbox": [588, 487, 970, 836], "score": 0.711 },
          { "id": 2, "name": "apple", "bbox": [789, 497, 986, 828], "score": 0.42 },
          { "id": 2, "name": "apple", "bbox": [145, 539, 539, 849], "score": 0.715 }
        ],
        "regions": [
          { "id": 3, "name": "apple" },
          { "id": 4, "name": "apple" }
        ],
        "relations": [
          { "subject": 3, "predicate": "next_to", "object": 2 },
          { "subject": 4, "predicate": "next_to", "object": 2 },
          { "subject": 1, "predicate": "attached_to", "object": 2 }
        ]
      }
    """.trimIndent()

    val result = parser.parseStructured(rawJson)

    // 4 distinct apples + 1 stem (>= 0.40); two >90% contained sub-boxes and two unboxed ghost apple regions removed.
    assertEquals(listOf("apple", "apple", "apple", "apple", "stem"), result.items.map { it.label })
    assertEquals(5, result.items.map { it.id }.distinct().size)
    assertTrue(result.details.any { it.contains("Object counts: apple (4); stem (1).") })
    assertTrue(result.details.any { it.contains("stem attached to apple") })

    val promptJson = JSONObject(result.promptSafeJson)
    assertEquals(4, promptJson.getJSONObject("object_counts").getInt("apple"))
    assertEquals(1, promptJson.getJSONObject("object_counts").getInt("stem"))
    assertEquals(5, promptJson.getJSONArray("objects").length())
    assertEquals(0, promptJson.getJSONArray("regions").length())
    assertEquals(2, promptJson.getJSONArray("relations").length())
  }

  @Test
  fun parseStructured_keepsTopLowConfidenceObjectsWhenNoneMeetThreshold() {
    val rawJson = """
      {
        "scene": { "surface": "white bowl", "lighting": "dim" },
        "objects": [
          { "id": 1, "name": "parsley", "bbox": [150, 161, 291, 259], "score": 0.323 },
          { "id": 1, "name": "parsley", "bbox": [262, 356, 447, 465], "score": 0.307 }
        ]
      }
    """.trimIndent()

    val result = parser.parseStructured(rawJson)

    assertEquals(listOf("parsley", "parsley"), result.items.map { it.label })
    assertEquals(2, JSONObject(result.promptSafeJson).getJSONObject("object_counts").getInt("parsley"))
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
