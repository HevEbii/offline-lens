package io.github.hevebii.offlinelens.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hevebii.offlinelens.Photo
import io.github.hevebii.offlinelens.Turn
import io.github.hevebii.offlinelens.UiState
import kotlinx.coroutines.delay

private val SUGGESTIONS = listOf("What is in this photo?", "Read any text in it", "Describe it in detail", "What colors do you see?")

@Composable
fun TopBar(pillText: String, ok: Boolean, busy: Boolean) {
  val c = LensTheme.colors
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
      Icon(LensIcons.Mark, null, tint = c.lensInk, modifier = Modifier.size(26.dp))
      Text("Offline Lens", color = c.ink, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
    }
    val shape = RoundedCornerShape(99.dp)
    Row(
      Modifier.clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(horizontal = 11.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      val t = rememberInfiniteTransition(label = "pill")
      val blink by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "blink")
      val dot = if (ok) Green else if (busy) Amber else c.muted
      Box(Modifier.size(8.dp).graphicsLayer { alpha = if (busy) blink else 1f }.clip(CircleShape).background(dot))
      Text(pillText, color = if (ok) c.ink else c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
  }
}

@Composable
fun UpdateBanner(version: String, onUpdate: () -> Unit, onLater: () -> Unit) {
  val shape = RoundedCornerShape(18.dp)
  Row(
    Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
      .fillMaxWidth()
      .shadow(14.dp, shape, ambientColor = Lens, spotColor = Lens)
      .clip(shape)
      .background(LensGradient)
      .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Column(Modifier.weight(1f)) {
      Text("New version ready", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
      Text("Version $version", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
    }
    Text(
      "Later",
      color = Color.White,
      fontWeight = FontWeight.SemiBold,
      fontSize = 15.sp,
      modifier = Modifier.pressable(onClick = onLater).padding(horizontal = 10.dp, vertical = 10.dp),
    )
    Box(
      Modifier.pressable(onClick = onUpdate).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
      Text("Update", color = Lens, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
    }
  }
}

@Composable
fun LensScreen(
  s: UiState,
  onCamera: () -> Unit,
  onGallery: () -> Unit,
  onClear: () -> Unit,
  onAsk: (String) -> Unit,
  onStop: () -> Unit,
  onOpenPhoto: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val list = rememberLazyListState()
  // Keep the newest answer in view.
  LaunchedEffect(s.turns.size, s.turns.lastOrNull()?.answer) {
    if (s.turns.isNotEmpty()) list.animateScrollToItem(list.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
  }
  Column(modifier.fillMaxSize()) {
    LazyColumn(
      state = list,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      item("photo") { PhotoCard(s.photo, scanning = s.busy, onTap = { if (s.photo != null) onOpenPhoto() else onCamera() }) }
      item("deck") { Deck(onCamera, onGallery, onClear) }
      if (s.photo != null && !s.busy) {
        item("chips") { Chips(onAsk) }
      }
      items(s.turns, key = { it.id }) { TurnView(it) }
    }
    AskBar(busy = s.busy, onAsk = onAsk, onStop = onStop)
  }
}

@Composable
private fun PhotoCard(photo: Photo?, scanning: Boolean, onTap: () -> Unit) {
  val c = LensTheme.colors
  val shape = RoundedCornerShape(26.dp)
  val ratio = photo?.let { (it.display.width.toFloat() / it.display.height).coerceIn(0.5f, 2f) } ?: 1.25f
  Box(
    Modifier.widthIn(max = 600.dp)
      .fillMaxWidth()
      .heightIn(max = 440.dp)
      .aspectRatio(ratio, matchHeightConstraintsFirst = false)
      .clip(shape)
      .background(if (c.dark) Color(0xFF0E1428) else Color(0xFFE2E7F3))
      .border(1.dp, c.line, shape)
      .pressable(onClick = onTap),
    contentAlignment = Alignment.Center,
  ) {
    if (photo != null) {
      val img = remember(photo) { photo.display.asImageBitmap() }
      Image(img, "Your photo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    } else {
      Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(LensIcons.Camera, null, tint = c.muted, modifier = Modifier.size(46.dp))
        Text("Take a photo or pick one to start", color = c.muted, fontSize = 15.sp)
      }
    }
    Corners()
    if (scanning) ScanSweep()
  }
}

/** Viewfinder corner marks. */
@Composable
private fun Corners() {
  val col = Color.White.copy(alpha = 0.85f)
  Canvas(Modifier.fillMaxSize().padding(12.dp)) {
    val l = 22.dp.toPx()
    val w = 3.dp.toPx()
    fun corner(x: Float, y: Float, dx: Float, dy: Float) {
      drawLine(col, Offset(x, y), Offset(x + dx * l, y), w, StrokeCap.Round)
      drawLine(col, Offset(x, y), Offset(x, y + dy * l), w, StrokeCap.Round)
    }
    corner(0f, 0f, 1f, 1f)
    corner(size.width, 0f, -1f, 1f)
    corner(0f, size.height, 1f, -1f)
    corner(size.width, size.height, -1f, -1f)
  }
}

/** A glowing line that sweeps over the photo while the AI looks at it. */
@Composable
private fun ScanSweep() {
  val t = rememberInfiniteTransition(label = "scan")
  val y by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
  Canvas(Modifier.fillMaxSize()) {
    val py = y * size.height
    drawRect(
      Brush.verticalGradient(listOf(Color.Transparent, Lens.copy(alpha = 0.35f)), startY = py - 90.dp.toPx(), endY = py),
      topLeft = Offset(0f, py - 90.dp.toPx()),
      size = androidx.compose.ui.geometry.Size(size.width, 90.dp.toPx()),
    )
    drawLine(Color(0xFFB9C6FF), Offset(0f, py), Offset(size.width, py), 2.dp.toPx())
  }
}

/** A thin bar that sweeps back and forth, for waits of unknown length. */
@Composable
fun SweepBar() {
  val t = rememberInfiniteTransition(label = "sweep")
  val x by t.animateFloat(-0.4f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "x")
  BoxWithConstraints(Modifier.fillMaxSize()) {
    Box(
      Modifier.offset(x = maxWidth * x).width(maxWidth * 0.4f).fillMaxHeight().clip(RoundedCornerShape(99.dp)).background(LensGradient)
    )
  }
}

@Composable
private fun Deck(onCamera: () -> Unit, onGallery: () -> Unit, onClear: () -> Unit) {
  Row(
    Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceEvenly,
  ) {
    SideButton(LensIcons.Gallery, "Gallery", onGallery)
    Shutter(onCamera)
    SideButton(LensIcons.Clear, "Clear", onClear)
  }
}

@Composable
private fun SideButton(icon: ImageVector, label: String, onClick: () -> Unit) {
  val c = LensTheme.colors
  Column(
    Modifier.pressable(onClick = onClick).padding(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(Modifier.size(54.dp).clip(CircleShape).background(c.surface).border(1.dp, c.line, CircleShape), contentAlignment = Alignment.Center) {
      Icon(icon, label, tint = c.ink, modifier = Modifier.size(24.dp))
    }
    Text(label, color = c.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
private fun Shutter(onClick: () -> Unit) {
  val c = LensTheme.colors
  Box(
    Modifier.size(82.dp).pressable(onClick = onClick).clip(CircleShape).border(4.dp, c.ink.copy(alpha = 0.85f), CircleShape).padding(7.dp),
    contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.fillMaxSize().clip(CircleShape).background(LensGradient), contentAlignment = Alignment.Center) {
      Icon(LensIcons.Camera, "Take photo", tint = Color.White, modifier = Modifier.size(28.dp))
    }
  }
}

@Composable
private fun Chips(onAsk: (String) -> Unit) {
  val c = LensTheme.colors
  LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
    items(SUGGESTIONS) { q ->
      val shape = RoundedCornerShape(99.dp)
      Text(
        q,
        color = c.ink,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier =
          Modifier.pressable { onAsk(q) }.clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(horizontal = 14.dp, vertical = 9.dp),
      )
    }
  }
}

@Composable
private fun TurnView(turn: Turn) {
  val c = LensTheme.colors
  Column(Modifier.widthIn(max = 600.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    // The question, on the right.
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
      Text(
        turn.question,
        color = Color.White,
        style = Body,
        modifier =
          Modifier.widthIn(max = 320.dp)
            .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
            .background(LensGradient)
            .padding(horizontal = 15.dp, vertical = 10.dp),
      )
    }
    // The answer, on the left: a thinking animation first, then the whole answer at once.
    val shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
    val bubble =
      Modifier.widthIn(max = 520.dp).clip(shape).background(c.surface).border(1.dp, if (turn.isError) c.error.copy(alpha = 0.5f) else c.line, shape)
    if (turn.answer == null) {
      Thinking(turn.startedAt, bubble)
    } else {
      val pop = remember { Animatable(if (turn.answer.isNotEmpty()) 0.9f else 1f) }
      LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 400f)) }
      Text(
        turn.answer,
        color = if (turn.isError) c.error else c.ink,
        style = Body,
        modifier = bubble.graphicsLayer { scaleX = pop.value; scaleY = pop.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f) }
          .padding(horizontal = 15.dp, vertical = 11.dp),
      )
    }
  }
}

@Composable
private fun Thinking(startedAt: Long, modifier: Modifier) {
  val c = LensTheme.colors
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(250)
      now = System.currentTimeMillis()
    }
  }
  val t = rememberInfiniteTransition(label = "dots")
  Row(modifier.padding(horizontal = 15.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
    repeat(3) { i ->
      val y by t.animateFloat(
        0f,
        1f,
        infiniteRepeatable(androidx.compose.animation.core.keyframes {
          durationMillis = 1100
          0f at 0
          1f at 220 + i * 120
          0f at 520 + i * 120
          0f at 1100
        }),
        label = "dot$i",
      )
      Box(
        Modifier.padding(end = 5.dp).size(8.dp).graphicsLayer { translationY = -y * 6.dp.toPx(); alpha = 0.45f + 0.55f * y }.clip(CircleShape).background(c.lensInk)
      )
    }
    val secs = ((now - startedAt) / 1000).coerceAtLeast(0)
    Text("  Thinking… ${secs}s", color = c.muted, fontSize = 15.sp)
  }
}

@Composable
private fun AskBar(busy: Boolean, onAsk: (String) -> Unit, onStop: () -> Unit) {
  val c = LensTheme.colors
  var text by rememberSaveable { mutableStateOf("") }
  val keyboard = LocalSoftwareKeyboardController.current
  val send = {
    if (text.isNotBlank() && !busy) {
      onAsk(text)
      text = ""
      keyboard?.hide()
    }
  }
  Row(
    Modifier.fillMaxWidth().background(c.bg).padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    val shape = RoundedCornerShape(26.dp)
    Box(
      Modifier.weight(1f).heightIn(min = 52.dp).clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(horizontal = 18.dp, vertical = 14.dp),
      contentAlignment = Alignment.CenterStart,
    ) {
      if (text.isEmpty()) Text("Ask about the photo", color = c.muted, style = Body)
      BasicTextField(
        value = text,
        onValueChange = { text = it },
        textStyle = Body.copy(color = c.ink),
        cursorBrush = SolidColor(Lens),
        maxLines = 4,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        modifier = Modifier.fillMaxWidth(),
      )
    }
    Box(
      Modifier.size(52.dp)
        .pressable(onClick = { if (busy) onStop() else send() })
        .clip(CircleShape)
        .background(if (busy) SolidColor(c.ink) else LensGradient),
      contentAlignment = Alignment.Center,
    ) {
      Icon(if (busy) LensIcons.Stop else LensIcons.Send, if (busy) "Stop" else "Ask", tint = if (busy) c.bg else Color.White, modifier = Modifier.size(24.dp))
    }
  }
}

@Composable
fun NoticeToast(text: String?, onGone: () -> Unit, modifier: Modifier = Modifier) {
  val c = LensTheme.colors
  LaunchedEffect(text) {
    if (text != null) {
      delay(3500)
      onGone()
    }
  }
  AnimatedVisibility(text != null, modifier, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
    Text(
      text ?: "",
      color = c.bg,
      style = Small.copy(fontWeight = FontWeight.SemiBold),
      modifier = Modifier.padding(16.dp).clip(RoundedCornerShape(14.dp)).background(c.ink).padding(horizontal = 16.dp, vertical = 12.dp),
    )
  }
}

