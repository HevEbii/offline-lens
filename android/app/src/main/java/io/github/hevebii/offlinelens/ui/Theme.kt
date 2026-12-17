package io.github.hevebii.offlinelens.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Lens = Color(0xFF2B4CFF)
val Violet = Color(0xFF8A5CFF)
val Amber = Color(0xFFFFB020)
val Green = Color(0xFF22C55E)
val LensGradient = Brush.linearGradient(listOf(Lens, Violet))

@Immutable
data class LensColors(
  val bg: Color,
  val surface: Color,
  val ink: Color,
  val muted: Color,
  val line: Color,
  val lensInk: Color,
  val error: Color,
  val dark: Boolean,
)

private val DarkLens =
  LensColors(
    bg = Color(0xFF0B1020),
    surface = Color(0xFF141B31),
    ink = Color(0xFFEEF1FB),
    muted = Color(0xFF9AA5C4),
    line = Color(0xFF232C48),
    lensInk = Color(0xFF8EA2FF),
    error = Color(0xFFFF8A8A),
    dark = true,
  )

private val LightLens =
  LensColors(
    bg = Color(0xFFEEF1F8),
    surface = Color(0xFFFFFFFF),
    ink = Color(0xFF121A2F),
    muted = Color(0xFF5B6580),
    line = Color(0xFFD9DEEC),
    lensInk = Lens,
    error = Color(0xFFC62828),
    dark = false,
  )

val LocalLens = staticCompositionLocalOf { DarkLens }

object LensTheme {
  val colors: LensColors
    @Composable get() = LocalLens.current
}

val Headline = TextStyle(fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
val Body = TextStyle(fontSize = 17.sp, lineHeight = 25.sp)
val Small = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)

@Composable
fun OfflineLensTheme(content: @Composable () -> Unit) {
  val dark = isSystemInDarkTheme()
  val c = if (dark) DarkLens else LightLens
  val scheme =
    if (dark) darkColorScheme(primary = Lens, background = c.bg, surface = c.surface, onBackground = c.ink, onSurface = c.ink)
    else lightColorScheme(primary = Lens, background = c.bg, surface = c.surface, onBackground = c.ink, onSurface = c.ink)
  CompositionLocalProvider(LocalLens provides c) { MaterialTheme(colorScheme = scheme, content = content) }
}
