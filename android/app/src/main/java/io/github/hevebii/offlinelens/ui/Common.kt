package io.github.hevebii.offlinelens.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shrinks a little while pressed, like the web app's buttons. */
@Composable
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  val s by animateFloatAsState(if (pressed) 0.95f else 1f, label = "press")
  return this.scale(s).clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
  val shape = RoundedCornerShape(18.dp)
  Box(
    modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .pressable(enabled, onClick)
      .clip(shape)
      .background(if (enabled) LensGradient else androidx.compose.ui.graphics.SolidColor(Color(0xFF6B7591)))
      .padding(horizontal = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
  }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  val c = LensTheme.colors
  val shape = RoundedCornerShape(18.dp)
  Box(
    modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .pressable(onClick = onClick)
      .clip(shape)
      .background(c.surface)
      .border(1.dp, c.line, shape)
      .padding(horizontal = 20.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(text, color = c.ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
  }
}
