package io.github.hevebii.offlinelens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import kotlin.math.max
import kotlin.math.roundToInt

/** A photo, kept at two sizes: one sharp enough to zoom into, and a smaller one for the AI. */
class Photo(val display: Bitmap, val forAi: Bitmap)

object Photos {
  private const val DISPLAY_SIDE = 2560
  private const val AI_SIDE = 1024

  /** Reads a photo from the camera or gallery, turned the right way up. */
  fun load(context: Context, uri: Uri): Photo {
    val source = ImageDecoder.createSource(context.contentResolver, uri)
    val display =
      ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = false
        val w = info.size.width
        val h = info.size.height
        val scale = DISPLAY_SIDE.toFloat() / max(w, h)
        if (scale < 1f) decoder.setTargetSize((w * scale).roundToInt(), (h * scale).roundToInt())
      }
    return Photo(display, shrink(display, AI_SIDE))
  }

  private fun shrink(src: Bitmap, side: Int): Bitmap {
    val scale = side.toFloat() / max(src.width, src.height)
    if (scale >= 1f) return src
    return Bitmap.createScaledBitmap(
      src,
      (src.width * scale).roundToInt().coerceAtLeast(1),
      (src.height * scale).roundToInt().coerceAtLeast(1),
      true,
    )
  }
}
