package io.github.hevebii.offlinelens.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Simple line icons, drawn from SVG paths on a 24 by 24 grid. */
object LensIcons {
  private fun icon(name: String, vararg paths: String, filled: Set<Int> = emptySet()): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
      .apply {
        paths.forEachIndexed { i, d ->
          if (i in filled) {
            addPath(pathData = addPathNodes(d), fill = SolidColor(Color.Black))
          } else {
            addPath(
              pathData = addPathNodes(d),
              stroke = SolidColor(Color.Black),
              strokeLineWidth = 1.9f,
              strokeLineCap = StrokeCap.Round,
              strokeLineJoin = StrokeJoin.Round,
            )
          }
        }
      }
      .build()

  private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

  val Mark = icon("mark", circle(12f, 12f, 10f), circle(12f, 12f, 5.5f), circle(13.6f, 9.6f, 1.5f), filled = setOf(2))
  val Gallery =
    icon("gallery", "M6.5 4.5h11a3 3 0 0 1 3 3v9a3 3 0 0 1-3 3h-11a3 3 0 0 1-3-3v-9a3 3 0 0 1 3-3z", circle(9f, 10f, 1.8f), "M4 17l5-4.5 3.5 3 3-2.5 4.5 4")
  val Camera =
    icon(
      "camera",
      "M4 8.5A2.5 2.5 0 0 1 6.5 6h1.6l1.3-1.8a1.5 1.5 0 0 1 1.2-.6h2.8a1.5 1.5 0 0 1 1.2.6L15.9 6h1.6A2.5 2.5 0 0 1 20 8.5v8a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 4 16.5z",
      circle(12f, 12.4f, 3.4f),
    )
  val Clear = icon("clear", "M4.5 12a7.5 7.5 0 1 0 2.2-5.3", "M4.5 4.5v3.8h3.8")
  val Send = icon("send", "M12 19V5", "M5.5 11.5L12 5l6.5 6.5")
  val Stop = icon("stop", "M9 7h6a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z", filled = setOf(0))
  val Close = icon("close", "M6 6l12 12", "M18 6L6 18")
}
