package com.scenelens.app.data.litertlm

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

internal object LiteRtLmImageEncoder {
  private const val MAX_VISION_LONG_SIDE = 768

  fun encodePng(bitmap: Bitmap): ByteArray {
    val longestSide = max(bitmap.width, bitmap.height)
    val scaled = if (longestSide > MAX_VISION_LONG_SIDE) {
      val scale = MAX_VISION_LONG_SIDE.toFloat() / longestSide.toFloat()
      val targetWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
      val targetHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
      Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    } else {
      bitmap
    }

    return try {
      ByteArrayOutputStream().use { out ->
        check(scaled.compress(Bitmap.CompressFormat.PNG, 100, out)) {
          "Could not encode image for LiteRT-LM vision input."
        }
        out.toByteArray()
      }
    } finally {
      if (scaled !== bitmap) {
        scaled.recycle()
      }
    }
  }
}
