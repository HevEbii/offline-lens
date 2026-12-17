package io.github.hevebii.offlinelens

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns a picture into an uncompressed TGA image, a simple format the AI runtime reads directly
 * without any quality loss.
 */
object Tga {
  fun encode(src: Bitmap): ByteArray {
    val bitmap =
      if (src.config == Bitmap.Config.ARGB_8888) src
      else src.copy(Bitmap.Config.ARGB_8888, false)
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    if (bitmap !== src) bitmap.recycle()

    val out = ByteArray(18 + w * h * 4)
    out[2] = 2 // uncompressed true-color
    out[12] = (w and 0xFF).toByte()
    out[13] = (w shr 8 and 0xFF).toByte()
    out[14] = (h and 0xFF).toByte()
    out[15] = (h shr 8 and 0xFF).toByte()
    out[16] = 32 // bits per pixel
    out[17] = 0x28 // rows stored top to bottom, 8 bits of alpha
    // TGA stores pixels as B, G, R, A, which is an ARGB int written in little-endian order.
    ByteBuffer.wrap(out, 18, w * h * 4).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(pixels)
    return out
  }
}
