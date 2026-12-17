package io.github.hevebii.offlinelens.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.hevebii.offlinelens.Photo
import kotlinx.coroutines.launch

/** The whole photo on a black screen. Pinch or double-tap to zoom, drag to look around. */
@Composable
fun PhotoViewer(photo: Photo, onClose: () -> Unit) {
  Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val img = remember(photo) { photo.display.asImageBitmap() }
    val scale = remember { Animatable(1f) }
    val pan = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val scope = rememberCoroutineScope()
    var box = IntSize.Zero

    fun clamp(o: Offset, s: Float): Offset {
      val maxX = box.width * (s - 1) / 2f
      val maxY = box.height * (s - 1) / 2f
      return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
      Image(
        img,
        "Your full photo",
        contentScale = ContentScale.Fit,
        modifier =
          Modifier.fillMaxSize()
            .pointerInput(Unit) {
              box = size
              detectTapGestures(
                onDoubleTap = { tap ->
                  scope.launch {
                    if (scale.value > 1.05f) {
                      launch { scale.animateTo(1f, spring(0.8f, 400f)) }
                      pan.animateTo(Offset.Zero, spring(0.8f, 400f))
                    } else {
                      val target = 2.5f
                      val center = Offset(size.width / 2f, size.height / 2f)
                      launch { scale.animateTo(target, spring(0.8f, 400f)) }
                      pan.animateTo(clamp((center - tap) * (target - 1), target), spring(0.8f, 400f))
                    }
                  }
                }
              )
            }
            .pointerInput(Unit) {
              box = size
              awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                  val event = awaitPointerEvent()
                  val zoom = event.calculateZoom()
                  val move = event.calculatePan()
                  val fingers = event.changes.count { it.pressed }
                  // One finger only moves a zoomed-in photo; two fingers zoom.
                  if (fingers >= 2 || scale.value > 1.01f) {
                    val centroid = event.calculateCentroid(useCurrent = false)
                    val newScale = (scale.value * zoom).coerceIn(1f, 6f)
                    val mid = Offset(size.width / 2f, size.height / 2f)
                    val fromCenter = centroid - mid
                    val newPan = (pan.value + fromCenter) * (newScale / scale.value) - fromCenter + move
                    scope.launch {
                      scale.snapTo(newScale)
                      pan.snapTo(clamp(newPan, newScale))
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                  }
                } while (event.changes.any { it.pressed })
              }
            }
            .graphicsLayer {
              scaleX = scale.value
              scaleY = scale.value
              translationX = pan.value.x
              translationY = pan.value.y
            },
      )
      Box(
        Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(14.dp).size(46.dp).pressable(onClick = onClose).clip(CircleShape).background(Color(0x66000000)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(LensIcons.Close, "Close", tint = Color.White, modifier = Modifier.size(24.dp))
      }
      Text(
        "Pinch or double-tap to zoom",
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 13.sp,
        modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(18.dp),
      )
    }
  }
}
