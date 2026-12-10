package com.scenelens.app.data.mirage

import android.graphics.Bitmap

data class RgbFrame(
  val bytes: ByteArray,
  val width: Int,
  val height: Int,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is RgbFrame) return false
    return width == other.width && height == other.height && bytes.contentEquals(other.bytes)
  }

  override fun hashCode(): Int {
    var result = bytes.contentHashCode()
    result = 31 * result + width
    result = 31 * result + height
    return result
  }
}

object BitmapRgbConverter {
  fun fromBitmap(bitmap: Bitmap): RgbFrame {
    val width = bitmap.width
    val height = bitmap.height
    require(width > 0 && height > 0) { "Bitmap must have positive dimensions." }

    val source = if (bitmap.config == Bitmap.Config.ARGB_8888) {
      bitmap
    } else {
      bitmap.copy(Bitmap.Config.ARGB_8888, false)
        ?: error("Could not convert bitmap to ARGB_8888 for Mirage.")
    }

    val pixels = IntArray(width * height)
    try {
      source.getPixels(pixels, 0, width, 0, 0, width, height)
    } finally {
      if (source !== bitmap) {
        source.recycle()
      }
    }

    val rgb = ByteArray(width * height * 3)
    var outIndex = 0
    for (pixel in pixels) {
      rgb[outIndex++] = ((pixel ushr 16) and 0xFF).toByte()
      rgb[outIndex++] = ((pixel ushr 8) and 0xFF).toByte()
      rgb[outIndex++] = (pixel and 0xFF).toByte()
    }
    return RgbFrame(bytes = rgb, width = width, height = height)
  }

  /**
   * Strips alpha from a packed RGBA_8888 buffer (such as CameraX ImageAnalysis
   * OUTPUT_IMAGE_FORMAT_RGBA_8888) to produce packed RGB888 bytes for Cactus Mirage.
   */
  fun fromRgba8888(rgba: ByteArray, width: Int, height: Int, rowStride: Int = width * 4): RgbFrame {
    require(width > 0 && height > 0) { "Frame dimensions must be positive." }
    require(rowStride >= width * 4) { "rowStride must be at least width * 4." }
    require(rgba.size >= rowStride * height) { "RGBA buffer is smaller than rowStride * height." }

    val rgb = ByteArray(width * height * 3)
    var dst = 0
    for (y in 0 until height) {
      var src = y * rowStride
      for (x in 0 until width) {
        rgb[dst++] = rgba[src]
        rgb[dst++] = rgba[src + 1]
        rgb[dst++] = rgba[src + 2]
        src += 4
      }
    }
    return RgbFrame(bytes = rgb, width = width, height = height)
  }
}
