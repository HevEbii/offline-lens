package io.github.hevebii.offlinelens.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text

/**
 * A camera lens whose iris blades open as the AI downloads. [open] goes from 0 (closed) to 1.
 * While [spinning], the blades turn slowly to show work is happening.
 */
@Composable
fun Iris(open: Float, spinning: Boolean, label: String?, modifier: Modifier = Modifier) {
  val c = LensTheme.colors
  val openAnim by animateFloatAsState(open.coerceIn(0f, 1f), spring(dampingRatio = 0.6f, stiffness = 120f), label = "open")
  val t = rememberInfiniteTransition(label = "iris")
  val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "spin")
  val glow by t.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "glow")
  val bladeFill = Color(0xFF1F2947)
  val bladeEdge = Color(0x559FB4FF)

  Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      val r = size.minDimension / 2f
      val center = Offset(size.width / 2f, size.height / 2f)
      val u = r / 100f // the drawing is laid out on a 200 x 200 grid
      // Soft glow behind the lens.
      drawCircle(
        Brush.radialGradient(listOf(Lens.copy(alpha = glow * 0.45f), Color.Transparent), center, r * 1.15f),
        r * 1.15f,
        center,
      )
      drawCircle(if (c.dark) Color(0xFF1B2442) else Color(0xFF121A2F), 96 * u, center)
      drawCircle(
        Brush.radialGradient(
          listOf(Color(0xFF9FB4FF), Color(0xFF2B4CFF), Color(0xFF0B1440)),
          center = Offset(center.x - 30 * u, center.y - 34 * u),
          radius = 150 * u,
        ),
        86 * u,
        center,
      )
      val lens = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, 86 * u)) }
      clipPath(lens) {
        translate(center.x, center.y) {
          rotate(if (spinning) spin else 0f, pivot = Offset.Zero) {
            val blades = 7
            val reach = 4 + openAnim * 62
            for (i in 0 until blades) {
              val a = 360f / blades * i
              rotate(a, pivot = Offset.Zero) {
                translate(reach * u, -reach * 0.55f * u) {
                  rotate(-18 + openAnim * 10, pivot = Offset.Zero) {
                    val blade =
                      Path().apply {
                        moveTo(-12 * u, 0f)
                        lineTo(120 * u, -30 * u)
                        lineTo(120 * u, 90 * u)
                        lineTo(-12 * u, 70 * u)
                        close()
                      }
                    drawPath(blade, bladeFill)
                    drawPath(blade, bladeEdge, style = Stroke(1.2f))
                  }
                }
              }
            }
          }
        }
      }
      drawCircle(Color(0x30FFFFFF), 86 * u, center, style = Stroke(3 * u))
    }
    if (label != null) {
      Text(label, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
    }
  }
}
