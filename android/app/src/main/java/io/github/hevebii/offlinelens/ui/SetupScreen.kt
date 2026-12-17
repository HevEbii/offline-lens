package io.github.hevebii.offlinelens.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.hevebii.offlinelens.Phase
import io.github.hevebii.offlinelens.UiState

@Composable
fun SetupScreen(
  s: UiState,
  modelSizeText: String,
  canDownloadAgain: Boolean,
  onDownload: () -> Unit,
  onCancel: () -> Unit,
  onRetry: () -> Unit,
  onDownloadAgain: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = LensTheme.colors
  val pct = if (s.total > 0) (s.loaded.toFloat() / s.total).coerceIn(0f, 1f) else 0f
  val open =
    when (s.phase) {
      Phase.SETUP -> 0.25f
      Phase.DOWNLOADING -> 0.1f + pct * 0.9f
      else -> 1f
    }
  Column(
    modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Iris(
      open = open,
      spinning = s.phase == Phase.DOWNLOADING || s.phase == Phase.PREPARING,
      label = if (s.phase == Phase.DOWNLOADING) "${(pct * 100).toInt()}%" else null,
      modifier = Modifier.padding(top = 6.dp, bottom = 18.dp).size(230.dp),
    )
    Text(
      "An AI that sees your photos, right on your phone",
      style = Headline,
      color = c.ink,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 520.dp),
    )
    Spacer(Modifier.height(12.dp))
    Text(
      "Point, shoot and ask. Nothing leaves your phone, and after setup it works with no signal at all.",
      style = Body,
      color = c.muted,
      textAlign = TextAlign.Center,
      modifier = Modifier.widthIn(max = 480.dp),
    )
    Spacer(Modifier.height(22.dp))

    when (s.phase) {
      Phase.SETUP -> {
        Step(1, "Download the AI once", " on Wi‑Fi, about $modelSizeText.")
        Spacer(Modifier.height(10.dp))
        Step(2, "Go offline.", " It keeps working in airplane mode.")
        if (s.lowMemory) {
          Spacer(Modifier.height(10.dp))
          Notice(
            "Your phone has less memory than this AI likes. It may still work, but it could be slow or close other apps.",
            warn = true,
          )
        }
        Spacer(Modifier.height(22.dp))
        if (s.setupError != null) {
          Notice(s.setupError)
          Spacer(Modifier.height(14.dp))
          if (canDownloadAgain) {
            PrimaryButton("Try again", onClick = onRetry)
            Spacer(Modifier.height(10.dp))
            GhostButton("Download again", onClick = onDownloadAgain)
          } else {
            PrimaryButton("Try again", onClick = onDownload)
          }
        } else {
          PrimaryButton("Download the AI", onClick = onDownload)
        }
      }
      Phase.DOWNLOADING -> {
        ProgressBar(pct)
        Spacer(Modifier.height(10.dp))
        val mb = { b: Long -> b / 1_048_576 }
        Text(
          if (s.waitingForNetwork) "Waiting for internet… ${mb(s.loaded)} MB of ${mb(s.total)} MB so far"
          else "Downloading the AI: ${mb(s.loaded)} MB of ${mb(s.total)} MB",
          style = Small,
          color = c.ink,
        )
        Spacer(Modifier.height(4.dp))
        Text(
          "You can leave the app. The download keeps going and shows in your notifications.",
          style = Small,
          color = c.muted,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(18.dp))
        GhostButton("Cancel download", onClick = onCancel)
      }
      Phase.PREPARING, Phase.READY -> {
        ProgressBar(null)
        Spacer(Modifier.height(10.dp))
        Text(s.statusText, style = Small, color = c.ink)
        Spacer(Modifier.height(4.dp))
        Text("The first start can take up to a minute.", style = Small, color = c.muted)
      }
    }
    Spacer(Modifier.height(24.dp))
  }
}

@Composable
private fun Step(n: Int, bold: String, rest: String) {
  val c = LensTheme.colors
  val shape = RoundedCornerShape(18.dp)
  Row(
    Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape).padding(14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(Modifier.size(34.dp).clip(CircleShape).background(Lens.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
      Text("$n", color = c.lensInk, fontWeight = FontWeight.ExtraBold)
    }
    Text(
      buildAnnotatedString {
        withStyle(SpanStyle(color = c.ink, fontWeight = FontWeight.Bold)) { append(bold) }
        append(rest)
      },
      style = Body.copy(fontSize = Body.fontSize * 0.95f),
      color = c.muted,
    )
  }
}

@Composable
fun Notice(text: String, warn: Boolean = false) {
  val c = LensTheme.colors
  val tint = if (warn) Amber else c.error
  val shape = RoundedCornerShape(16.dp)
  Text(
      text,
      style = Body.copy(fontSize = Body.fontSize * 0.92f),
      color = c.ink,
      modifier =
        Modifier.fillMaxWidth().clip(shape).background(tint.copy(alpha = 0.12f)).border(1.dp, tint.copy(alpha = 0.4f), shape).padding(14.dp),
    )
}

/** A progress bar; pass null for one that sweeps back and forth while waiting. */
@Composable
fun ProgressBar(fraction: Float?) {
  val c = LensTheme.colors
  val shape = RoundedCornerShape(99.dp)
  val f by animateFloatAsState(fraction ?: 0f, label = "bar")
  Box(Modifier.fillMaxWidth().height(10.dp).clip(shape).background(c.line)) {
    if (fraction != null) {
      Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(shape).background(LensGradient))
    } else {
      SweepBar()
    }
  }
}
