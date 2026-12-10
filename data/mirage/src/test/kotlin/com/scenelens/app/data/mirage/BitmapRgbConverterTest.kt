package com.scenelens.app.data.mirage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class BitmapRgbConverterTest {
  @Test
  fun fromRgba8888_stripsAlphaAndRespectsRowStridePadding() {
    // 2x2 image with 2 bytes of row padding (rowStride = 10 instead of 8).
    val rgba = byteArrayOf(
      // Row 0: pixel(0,0) = (10,20,30,255), pixel(1,0) = (40,50,60,128), padding(99, 99)
      10, 20, 30, -1, 40, 50, 60, -128, 99, 99,
      // Row 1: pixel(0,1) = (70,80,90,0), pixel(1,1) = (100,110,120,64), padding(88, 88)
      70, 80, 90, 0, 100, 110, 120, 64, 88, 88,
    )

    val frame = BitmapRgbConverter.fromRgba8888(rgba, width = 2, height = 2, rowStride = 10)

    assertEquals(2, frame.width)
    assertEquals(2, frame.height)
    assertArrayEquals(
      byteArrayOf(
        10, 20, 30, 40, 50, 60,
        70, 80, 90, 100, 110, 120,
      ),
      frame.bytes,
    )
  }

  @Test(expected = IllegalArgumentException::class)
  fun fromRgba8888_rejectsUndersizedBuffer() {
    BitmapRgbConverter.fromRgba8888(ByteArray(4), width = 2, height = 2)
  }
}
