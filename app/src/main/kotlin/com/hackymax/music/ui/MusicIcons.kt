package com.hackymax.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
fun MusicNoteGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height
    val sw = w * 0.11f
    drawCircle(color, radius = w * 0.17f, center = Offset(w * 0.34f, h * 0.75f))
    drawLine(color, Offset(w * 0.46f, h * 0.74f), Offset(w * 0.46f, h * 0.2f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.46f, h * 0.2f), Offset(w * 0.80f, h * 0.31f), sw * 1.1f, StrokeCap.Round)
  }
}

@Composable
fun PlayGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height
    val p = Path().apply {
      moveTo(w * 0.25f, h * 0.14f)
      lineTo(w * 0.86f, h * 0.5f)
      lineTo(w * 0.25f, h * 0.86f)
      close()
    }
    drawPath(p, color)
  }
}

@Composable
fun PauseGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height
    val bw = w * 0.23f
    drawRoundRect(color, Offset(w * 0.20f, h * 0.16f), Size(bw, h * 0.68f), CornerRadius(bw * 0.35f))
    drawRoundRect(color, Offset(w * 0.57f, h * 0.16f), Size(bw, h * 0.68f), CornerRadius(bw * 0.35f))
  }
}

@Composable
fun PrevGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height
    drawRoundRect(color, Offset(w * 0.14f, h * 0.18f), Size(w * 0.13f, h * 0.64f), CornerRadius(2f))
    val p = Path().apply {
      moveTo(w * 0.86f, h * 0.18f)
      lineTo(w * 0.32f, h * 0.5f)
      lineTo(w * 0.86f, h * 0.82f)
      close()
    }
    drawPath(p, color)
  }
}

@Composable
fun NextGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height
    val p = Path().apply {
      moveTo(w * 0.14f, h * 0.18f)
      lineTo(w * 0.68f, h * 0.5f)
      lineTo(w * 0.14f, h * 0.82f)
      close()
    }
    drawPath(p, color)
    drawRoundRect(color, Offset(w * 0.73f, h * 0.18f), Size(w * 0.13f, h * 0.64f), CornerRadius(2f))
  }
}

@Composable
fun HeartGlyph(filled: Boolean, color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height
    val p = Path().apply {
      moveTo(w * 0.5f, h * 0.84f)
      cubicTo(w * 0.14f, h * 0.60f, w * 0.10f, h * 0.30f, w * 0.28f, h * 0.20f)
      cubicTo(w * 0.40f, h * 0.14f, w * 0.48f, h * 0.24f, w * 0.50f, h * 0.32f)
      cubicTo(w * 0.52f, h * 0.24f, w * 0.60f, h * 0.14f, w * 0.72f, h * 0.20f)
      cubicTo(w * 0.90f, h * 0.30f, w * 0.86f, h * 0.60f, w * 0.50f, h * 0.84f)
      close()
    }
    if (filled) drawPath(p, color) else drawPath(p, color, style = Stroke(width = w * 0.09f, join = StrokeJoin.Round))
  }
}

@Composable
fun ShuffleGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.09f
    drawLine(color, Offset(w * 0.14f, h * 0.28f), Offset(w * 0.40f, h * 0.28f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.40f, h * 0.28f), Offset(w * 0.64f, h * 0.72f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.64f, h * 0.72f), Offset(w * 0.86f, h * 0.72f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.14f, h * 0.72f), Offset(w * 0.40f, h * 0.72f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.40f, h * 0.72f), Offset(w * 0.64f, h * 0.28f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.64f, h * 0.28f), Offset(w * 0.86f, h * 0.28f), sw, StrokeCap.Round)
  }
}

@Composable
fun RepeatGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.09f
    drawRoundRect(
      color = color,
      topLeft = Offset(w * 0.16f, h * 0.24f),
      size = Size(w * 0.68f, h * 0.52f),
      cornerRadius = CornerRadius(h * 0.22f),
      style = Stroke(width = sw)
    )
  }
}

@Composable
fun HomeGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.09f
    val p = Path().apply {
      moveTo(w * 0.14f, h * 0.48f)
      lineTo(w * 0.5f, h * 0.16f)
      lineTo(w * 0.86f, h * 0.48f)
      lineTo(w * 0.86f, h * 0.84f)
      lineTo(w * 0.14f, h * 0.84f)
      close()
    }
    drawPath(p, color, style = Stroke(width = sw, join = StrokeJoin.Round))
  }
}

@Composable
fun SearchGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    val r = w * 0.28f
    drawCircle(color, radius = r, center = Offset(w * 0.44f, h * 0.44f), style = Stroke(width = sw))
    drawLine(color, Offset(w * 0.64f, h * 0.64f), Offset(w * 0.86f, h * 0.86f), sw, StrokeCap.Round)
  }
}

@Composable
fun LibraryGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    drawLine(color, Offset(w * 0.20f, h * 0.20f), Offset(w * 0.20f, h * 0.82f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.46f, h * 0.20f), Offset(w * 0.46f, h * 0.82f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.72f, h * 0.24f), Offset(w * 0.84f, h * 0.82f), sw, StrokeCap.Round)
  }
}

@Composable
fun StatsGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val bw = w * 0.18f
    drawRoundRect(color, Offset(w * 0.14f, h * 0.54f), Size(bw, h * 0.30f), CornerRadius(3f))
    drawRoundRect(color, Offset(w * 0.41f, h * 0.24f), Size(bw, h * 0.60f), CornerRadius(3f))
    drawRoundRect(color, Offset(w * 0.68f, h * 0.38f), Size(bw, h * 0.46f), CornerRadius(3f))
  }
}

@Composable
fun ChevronDownGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    val p = Path().apply {
      moveTo(w * 0.20f, h * 0.36f)
      lineTo(w * 0.50f, h * 0.68f)
      lineTo(w * 0.80f, h * 0.36f)
    }
    drawPath(p, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}

@Composable
fun DownloadGlyph(done: Boolean, color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    if (done) {
      val p = Path().apply {
        moveTo(w * 0.20f, h * 0.52f)
        lineTo(w * 0.42f, h * 0.74f)
        lineTo(w * 0.82f, h * 0.28f)
      }
      drawPath(p, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else {
      drawLine(color, Offset(w * 0.5f, h * 0.18f), Offset(w * 0.5f, h * 0.64f), sw, StrokeCap.Round)
      drawLine(color, Offset(w * 0.30f, h * 0.46f), Offset(w * 0.5f, h * 0.66f), sw, StrokeCap.Round)
      drawLine(color, Offset(w * 0.70f, h * 0.46f), Offset(w * 0.5f, h * 0.66f), sw, StrokeCap.Round)
      drawLine(color, Offset(w * 0.22f, h * 0.82f), Offset(w * 0.78f, h * 0.82f), sw, StrokeCap.Round)
    }
  }
}

@Composable
fun EqGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.1f
    drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.50f, h * 0.36f), Offset(w * 0.50f, h * 0.78f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.78f, h * 0.16f), Offset(w * 0.78f, h * 0.78f), sw, StrokeCap.Round)
  }
}

@Composable
fun CloseGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.11f
    drawLine(color, Offset(w * 0.22f, h * 0.22f), Offset(w * 0.78f, h * 0.78f), sw, StrokeCap.Round)
    drawLine(color, Offset(w * 0.78f, h * 0.22f), Offset(w * 0.22f, h * 0.78f), sw, StrokeCap.Round)
  }
}

@Composable
fun PaletteGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.09f
    drawCircle(color, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = sw))
    drawCircle(color, radius = w * 0.075f, center = Offset(w * 0.36f, h * 0.42f))
    drawCircle(color, radius = w * 0.075f, center = Offset(w * 0.52f, h * 0.31f))
    drawCircle(color, radius = w * 0.075f, center = Offset(w * 0.66f, h * 0.45f))
    drawCircle(color, radius = w * 0.075f, center = Offset(w * 0.50f, h * 0.64f))
  }
}

@Composable
fun ShareGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.09f
    val c1 = Offset(w * 0.72f, h * 0.24f)
    val c2 = Offset(w * 0.26f, h * 0.50f)
    val c3 = Offset(w * 0.72f, h * 0.76f)
    drawLine(color, c2, c1, sw, StrokeCap.Round)
    drawLine(color, c2, c3, sw, StrokeCap.Round)
    drawCircle(color, radius = w * 0.11f, center = c1)
    drawCircle(color, radius = w * 0.11f, center = c2)
    drawCircle(color, radius = w * 0.11f, center = c3)
  }
}

@Composable
fun DiscGlyph(color: Color, modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val w = size.width; val h = size.height; val sw = w * 0.09f
    val c = Offset(w * 0.5f, h * 0.5f)
    drawCircle(color, radius = w * 0.38f, center = c, style = Stroke(width = sw))
    drawCircle(color, radius = w * 0.12f, center = c, style = Stroke(width = sw * 0.9f))
  }
}
